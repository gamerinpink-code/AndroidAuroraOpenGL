package com.aom.auroravisualiser.gl

import android.opengl.GLES30
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/**
 * Multi-pass baked 3D Neon City renderer (v29):
 *  - Static architecture & textured wet asphalt bake once per viewport size into RGBA8 FBOs
 *    (cityDataTex: albedo / cool emit / warm emit / roadVis; cityMetaTex: fog / zone / height / wetMask).
 *  - Dynamic per-frame passes composite palette-aware night lighting + wet sheen + atmospheric haze,
 *    render left-hand-drive queued vehicles with twin glowing headlight/taillight streaks clipped
 *    smoothly by roadVis behind buildings & foliage, and render glowing streetlights, intersection
 *    traffic signals, and blinking rooftop aviation beacons with pixel-exact building depth occlusion.
 *
 * All GL uniform locations are cached once in init() — zero glGetUniformLocation calls per frame.
 */
internal class NeonCityRenderer {

    companion object {
        private const val CAM_EYE_X = 34f
        private const val CAM_EYE_Y = 48f
        private const val CAM_EYE_Z = 68f
        private const val CAM_TGT_X = 0f
        private const val CAM_TGT_Y = 7f
        private const val CAM_TGT_Z = -14f
        private const val CAM_FOV_DEG = 34f
        private const val CAM_NEAR = 2.0f
        private const val CAM_FAR = 380f

        private const val CAR_COUNT = 88
        private const val VERTS_PER_CAR = 18
        private const val FLOATS_PER_CAR_VERT = 7
        private const val FLOATS_PER_POINT = 7

        private val FULLSCREEN_QUAD = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)

        private const val BAKE_VS = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec2 aUv;
            layout(location = 2) in vec4 aShade;
            layout(location = 3) in float aZone;
            uniform mat4 uViewProj;
            uniform vec3 uCamPos;
            out vec2 vUv;
            out vec4 vShade;
            out float vDist;
            out float vHeight;
            out float vZone;
            void main() {
                vUv = aUv;
                vShade = aShade;
                vDist = length(aPos - uCamPos);
                vHeight = clamp(aPos.y / 45.0, 0.0, 1.0);
                vZone = aZone;
                gl_Position = uViewProj * vec4(aPos, 1.0);
            }
        """

        private const val BAKE_FS = """#version 300 es
            precision highp float;
            uniform sampler2D uTex;
            uniform int uUseTex;
            uniform int uPassMode;
            in vec2 vUv;
            in vec4 vShade;
            in float vDist;
            in float vHeight;
            in float vZone;
            out vec4 fragColor;
            void main() {
                vec4 t = (uUseTex == 1) ? texture(uTex, vUv) : vec4(1.0, 1.0, 1.0, 0.0);
                if (uPassMode == 0) {
                    vec3 rgb = (uUseTex == 1) ? (t.rgb * vShade.rgb) : vShade.rgb;
                    fragColor = vec4(rgb, vShade.a);
                } else {
                    float fog = smoothstep(95.0, 290.0, vDist);
                    float wet = (uUseTex == 1) ? t.a : 0.0;
                    fragColor = vec4(fog, vZone, vHeight, wet);
                }
            }
        """

        private const val DEPTH_VS = """#version 300 es
            layout(location = 0) in vec3 aPos;
            uniform mat4 uViewProj;
            void main() {
                gl_Position = uViewProj * vec4(aPos, 1.0);
            }
        """

        private const val DEPTH_FS = """#version 300 es
            precision highp float;
            void main() {
            }
        """

        private const val FULLSCREEN_VS = """#version 300 es
            layout(location = 0) in vec2 aPos;
            out vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """

        private const val COMPOSITE_FS = """#version 300 es
            precision highp float;
            uniform sampler2D uCityData;
            uniform sampler2D uCityMeta;
            uniform vec3 uPalette[4];
            uniform float uTime;
            uniform float uBass;
            uniform float uMid;
            uniform float uHigh;
            uniform float uBeat;
            in vec2 vUv;
            out vec4 fragColor;

            void main() {
                vec4 data = texture(uCityData, vUv);
                vec4 meta = texture(uCityMeta, vUv);

                float albedo = data.r;
                float coolEmit = data.g;
                float warmEmit = data.b;
                float roadVis = data.a;

                float fog = meta.r;
                float zone = meta.g;
                float heightN = meta.b;
                float wet = meta.a;

                vec3 skyBg = mix(uPalette[0] * 0.90, vec3(0.008, 0.012, 0.028), 0.55);
                vec3 coolCol = mix(vec3(0.68, 0.88, 1.00), uPalette[1], 0.42);
                vec3 warmCol = mix(vec3(1.00, 0.72, 0.34), uPalette[2], 0.38);
                vec3 horizonTint = mix(uPalette[0] * 2.2, uPalette[2] * 0.22 + uPalette[1] * 0.14, 0.48);

                float skyMask = smoothstep(0.95, 1.0, fog);
                float hBand = exp(-max(0.0, vUv.y - 0.52) * 5.2);
                vec3 skyCol = skyBg + horizonTint * hBand * (0.65 + uBass * 0.28 + uBeat * 0.14);

                float waveCool = 0.88 + 0.22 * sin(uTime * 1.15 + zone * 18.0) * (0.4 + uHigh * 0.75);
                float waveWarm = 0.90 + 0.20 * sin(uTime * 0.82 + zone * 14.0 + 1.7) * (0.4 + uMid * 0.75);
                float bassPulse = 1.0 + uBass * 0.18 + uBeat * 0.22;

                float streetBounce = exp(-heightN * 7.2) * (1.0 - roadVis);
                vec3 litAlbedo = mix(skyBg * 1.25, vec3(0.20, 0.24, 0.34), albedo) * (0.78 + 0.16 * heightN);
                litAlbedo += warmCol * streetBounce * albedo * (0.14 + uBass * 0.08);

                vec3 emit = coolCol * coolEmit * (1.28 * waveCool * bassPulse)
                          + warmCol * warmEmit * (1.36 * waveWarm * bassPulse);

                float shimmer = 0.5 + 0.5 * sin(vUv.x * 160.0 + vUv.y * 110.0 + uTime * 1.4);
                vec3 wetRefl = mix(coolCol, warmCol, 0.45 + 0.25 * sin(vUv.x * 6.0))
                             * wet * roadVis * (0.045 + 0.035 * shimmer) * (1.0 + uBass * 0.65 + uBeat * 0.45);

                vec3 col = litAlbedo + emit + wetRefl;

                vec3 fogCol = skyBg * 1.35 + horizonTint * (0.38 + uBass * 0.18);
                col = mix(col, fogCol, fog * 0.88);
                col = mix(col, skyCol, skyMask);

                col = col / (1.0 + col * 0.26);
                col = pow(max(col, vec3(0.0)), vec3(0.95));

                fragColor = vec4(col, 1.0);
            }
        """

        private const val TRAFFIC_VS = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec2 aUv;
            layout(location = 2) in float aAlpha;
            layout(location = 3) in float aMode;
            uniform mat4 uViewProj;
            out vec2 vUv;
            out float vAlpha;
            out float vMode;
            void main() {
                vUv = aUv;
                vAlpha = aAlpha;
                vMode = aMode;
                gl_Position = uViewProj * vec4(aPos, 1.0);
            }
        """

        private const val TRAFFIC_FS = """#version 300 es
            precision highp float;
            uniform sampler2D uCityData;
            uniform vec2 uRes;
            uniform vec3 uPalette[4];
            uniform float uBeat;
            in vec2 vUv;
            in float vAlpha;
            in float vMode;
            out vec4 fragColor;
            void main() {
                float roadVis = texture(uCityData, gl_FragCoord.xy / uRes).a;
                float mask = smoothstep(0.06, 0.52, roadVis);
                if (mask < 0.01) discard;

                vec3 col;
                float intensity;
                if (vMode < 0.5) {
                    float edge = smoothstep(1.0, 0.65, abs(vUv.x)) * smoothstep(0.0, 0.14, vUv.y) * smoothstep(1.0, 0.86, vUv.y);
                    float sheen = exp(-pow(vUv.y - 0.58, 2.0) * 18.0) * 0.45;
                    col = mix(vec3(0.10, 0.12, 0.17), vec3(0.42, 0.50, 0.66), sheen);
                    intensity = edge * vAlpha;
                } else if (vMode < 1.5) {
                    float bL = exp(-pow((vUv.x + 0.50) * 3.1, 2.0));
                    float bR = exp(-pow((vUv.x - 0.50) * 3.1, 2.0));
                    float core = max(bL, bR);
                    float halo = exp(-vUv.x * vUv.x * 1.9) * 0.28;
                    float fall = pow(max(0.0, 1.0 - vUv.y), 1.85);
                    col = mix(vec3(1.00, 0.94, 0.78), mix(uPalette[1], vec3(1.0), 0.72), 0.35);
                    intensity = (core * 1.25 + halo) * fall * vAlpha * (1.0 + uBeat * 0.28);
                } else {
                    float bL = exp(-pow((vUv.x + 0.50) * 3.4, 2.0));
                    float bR = exp(-pow((vUv.x - 0.50) * 3.4, 2.0));
                    float core = max(bL, bR);
                    float halo = exp(-vUv.x * vUv.x * 2.2) * 0.32;
                    float fall = pow(max(0.0, 1.0 - vUv.y), 1.65);
                    col = mix(vec3(1.00, 0.10, 0.14), uPalette[3], 0.32);
                    intensity = (core * 1.35 + halo) * fall * vAlpha * (1.0 + uBeat * 0.32);
                }

                fragColor = vec4(col * intensity * mask, 1.0);
            }
        """

        private const val POINT_VS = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in float aSize;
            layout(location = 2) in vec3 aCol;
            uniform mat4 uViewProj;
            uniform float uScale;
            out vec3 vCol;
            void main() {
                vCol = aCol;
                gl_Position = uViewProj * vec4(aPos, 1.0);
                gl_PointSize = clamp(aSize * uScale, 2.0, 48.0);
            }
        """

        private const val POINT_FS = """#version 300 es
            precision highp float;
            in vec3 vCol;
            out vec4 fragColor;
            void main() {
                vec2 p = gl_PointCoord - 0.5;
                float d = length(p);
                if (d > 0.5) discard;
                float core = exp(-d * d * 28.0);
                float halo = pow(max(0.0, 1.0 - d * 2.0), 2.4) * 0.55;
                fragColor = vec4(vCol * (core + halo), 1.0);
            }
        """
    }

    private class Car(
        val isMainRoad: Boolean,
        val laneCoord: Float,
        val dir: Float,
        var pos: Float,
        var speed: Float,
        val maxSpeed: Float,
        val length: Float,
        val width: Float,
        val warmLamp: Boolean
    )

    private val viewMat = FloatArray(16)
    private val projMat = FloatArray(16)
    private val viewProjMat = FloatArray(16)

    private var textures: CityAtlas.Textures? = null
    private val mesh = CityMesh()
    private var initialized = false

    private var bakeProg = 0
    private var bakeViewProjLoc = -1
    private var bakeCamPosLoc = -1
    private var bakeTexLoc = -1
    private var bakeUseTexLoc = -1
    private var bakePassModeLoc = -1

    private var depthProg = 0
    private var depthViewProjLoc = -1

    private var compositeProg = 0
    private var compDataLoc = -1
    private var compMetaLoc = -1
    private var compPaletteLoc = -1
    private var compTimeLoc = -1
    private var compBassLoc = -1
    private var compMidLoc = -1
    private var compHighLoc = -1
    private var compBeatLoc = -1

    private var trafficProg = 0
    private var trafViewProjLoc = -1
    private var trafDataLoc = -1
    private var trafResLoc = -1
    private var trafPaletteLoc = -1
    private var trafBeatLoc = -1

    private var pointProg = 0
    private var ptViewProjLoc = -1
    private var ptScaleLoc = -1

    private var quadVbo = 0
    private var carVbo = 0
    private var pointVbo = 0

    private var fboData = 0
    private var fboMeta = 0
    private var cityDataTex = 0
    private var cityMetaTex = 0
    private var depthRbo = 0
    private var bakeW = 0
    private var bakeH = 0
    private var baked = false

    private val cars = ArrayList<Car>(CAR_COUNT)
    private val carArray = FloatArray(CAR_COUNT * VERTS_PER_CAR * FLOATS_PER_CAR_VERT)
    private val carBuf: FloatBuffer = ByteBuffer.allocateDirect(carArray.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private var pointArray = FloatArray(0)
    private var pointBuf: FloatBuffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private var signalTimer = 0f

    fun init() {
        baked = false
        bakeW = 0
        bakeH = 0
        fboData = 0
        fboMeta = 0
        cityDataTex = 0
        cityMetaTex = 0
        depthRbo = 0

        textures = CityAtlas.createAll()
        mesh.init()

        val bufs = IntArray(3)
        GLES30.glGenBuffers(3, bufs, 0)
        quadVbo = bufs[0]
        carVbo = bufs[1]
        pointVbo = bufs[2]

        val qBuf = ByteBuffer.allocateDirect(FULLSCREEN_QUAD.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        qBuf.put(FULLSCREEN_QUAD).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, FULLSCREEN_QUAD.size * 4, qBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, carVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, carArray.size * 4, null, GLES30.GL_DYNAMIC_DRAW)

        pointArray = FloatArray(mesh.pointSprites.size * FLOATS_PER_POINT)
        pointBuf = ByteBuffer.allocateDirect((pointArray.size.coerceAtLeast(1)) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, pointVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, (pointArray.size.coerceAtLeast(1)) * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        bakeProg = ShaderCompiler.buildProgram(BAKE_VS, BAKE_FS)
        if (bakeProg != 0) {
            bakeViewProjLoc = GLES30.glGetUniformLocation(bakeProg, "uViewProj")
            bakeCamPosLoc = GLES30.glGetUniformLocation(bakeProg, "uCamPos")
            bakeTexLoc = GLES30.glGetUniformLocation(bakeProg, "uTex")
            bakeUseTexLoc = GLES30.glGetUniformLocation(bakeProg, "uUseTex")
            bakePassModeLoc = GLES30.glGetUniformLocation(bakeProg, "uPassMode")
        }

        depthProg = ShaderCompiler.buildProgram(DEPTH_VS, DEPTH_FS)
        if (depthProg != 0) {
            depthViewProjLoc = GLES30.glGetUniformLocation(depthProg, "uViewProj")
        }

        compositeProg = ShaderCompiler.buildProgram(FULLSCREEN_VS, COMPOSITE_FS)
        if (compositeProg != 0) {
            compDataLoc = GLES30.glGetUniformLocation(compositeProg, "uCityData")
            compMetaLoc = GLES30.glGetUniformLocation(compositeProg, "uCityMeta")
            compPaletteLoc = GLES30.glGetUniformLocation(compositeProg, "uPalette")
            compTimeLoc = GLES30.glGetUniformLocation(compositeProg, "uTime")
            compBassLoc = GLES30.glGetUniformLocation(compositeProg, "uBass")
            compMidLoc = GLES30.glGetUniformLocation(compositeProg, "uMid")
            compHighLoc = GLES30.glGetUniformLocation(compositeProg, "uHigh")
            compBeatLoc = GLES30.glGetUniformLocation(compositeProg, "uBeat")
        }

        trafficProg = ShaderCompiler.buildProgram(TRAFFIC_VS, TRAFFIC_FS)
        if (trafficProg != 0) {
            trafViewProjLoc = GLES30.glGetUniformLocation(trafficProg, "uViewProj")
            trafDataLoc = GLES30.glGetUniformLocation(trafficProg, "uCityData")
            trafResLoc = GLES30.glGetUniformLocation(trafficProg, "uRes")
            trafPaletteLoc = GLES30.glGetUniformLocation(trafficProg, "uPalette")
            trafBeatLoc = GLES30.glGetUniformLocation(trafficProg, "uBeat")
        }

        pointProg = ShaderCompiler.buildProgram(POINT_VS, POINT_FS)
        if (pointProg != 0) {
            ptViewProjLoc = GLES30.glGetUniformLocation(pointProg, "uViewProj")
            ptScaleLoc = GLES30.glGetUniformLocation(pointProg, "uScale")
        }

        spawnCars()
        initialized = (bakeProg != 0 && compositeProg != 0 && trafficProg != 0 && pointProg != 0)
    }

    private fun spawnCars() {
        cars.clear()
        val rng = Random(2911)
        val laneCounts = arrayOf(
            Triple(true, -1f, CityAtlas.MAIN_LANES_OUT),
            Triple(true, 1f, CityAtlas.MAIN_LANES_IN),
            Triple(false, 1f, CityAtlas.CROSS_LANES_E),
            Triple(false, -1f, CityAtlas.CROSS_LANES_W)
        )
        var idx = 0
        for ((isMain, dir, lanes) in laneCounts) {
            val perLane = if (isMain) 10 else 7
            val lo = if (isMain) -150f else -115f
            val hi = if (isMain) 62f else 115f
            val span = hi - lo
            for (lane in lanes) {
                for (j in 0 until perLane) {
                    if (idx >= CAR_COUNT) return
                    val pos = lo + (j + rng.nextFloat() * 0.5f) * (span / perLane)
                    val maxSpd = if (isMain) (14f + rng.nextFloat() * 6f) else (11f + rng.nextFloat() * 5f)
                    cars.add(
                        Car(
                            isMainRoad = isMain,
                            laneCoord = lane,
                            dir = dir,
                            pos = pos,
                            speed = maxSpd * 0.65f,
                            maxSpeed = maxSpd,
                            length = 4.0f + rng.nextFloat() * 0.9f,
                            width = 1.75f + rng.nextFloat() * 0.25f,
                            warmLamp = rng.nextFloat() < 0.48f
                        )
                    )
                    idx++
                }
            }
        }
    }

    private fun destroyBakeFbos() {
        if (fboData != 0) { GLES30.glDeleteFramebuffers(1, intArrayOf(fboData), 0); fboData = 0 }
        if (fboMeta != 0) { GLES30.glDeleteFramebuffers(1, intArrayOf(fboMeta), 0); fboMeta = 0 }
        if (cityDataTex != 0) { GLES30.glDeleteTextures(1, intArrayOf(cityDataTex), 0); cityDataTex = 0 }
        if (cityMetaTex != 0) { GLES30.glDeleteTextures(1, intArrayOf(cityMetaTex), 0); cityMetaTex = 0 }
        if (depthRbo != 0) { GLES30.glDeleteRenderbuffers(1, intArrayOf(depthRbo), 0); depthRbo = 0 }
    }

    private fun makeRenderTex(w: Int, h: Int): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        return tex
    }

    private fun bakeStaticCity(viewW: Int, viewH: Int) {
        val tex = textures ?: return
        if (bakeW != viewW || bakeH != viewH) {
            destroyBakeFbos()
            bakeW = viewW
            bakeH = viewH

            cityDataTex = makeRenderTex(viewW, viewH)
            cityMetaTex = makeRenderTex(viewW, viewH)

            val rbos = IntArray(1)
            GLES30.glGenRenderbuffers(1, rbos, 0)
            depthRbo = rbos[0]
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depthRbo)
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, viewW, viewH)

            val fbos = IntArray(2)
            GLES30.glGenFramebuffers(2, fbos, 0)
            fboData = fbos[0]
            fboMeta = fbos[1]

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboData)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, cityDataTex, 0)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depthRbo)

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboMeta)
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, cityMetaTex, 0)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depthRbo)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        }

        val aspect = viewW.toFloat() / viewH.toFloat().coerceAtLeast(1f)
        Matrix.setLookAtM(viewMat, 0, CAM_EYE_X, CAM_EYE_Y, CAM_EYE_Z, CAM_TGT_X, CAM_TGT_Y, CAM_TGT_Z, 0f, 1f, 0f)
        Matrix.perspectiveM(projMat, 0, CAM_FOV_DEG, aspect, CAM_NEAR, CAM_FAR)
        Matrix.multiplyMM(viewProjMat, 0, projMat, 0, viewMat, 0)

        GLES30.glViewport(0, 0, viewW, viewH)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(true)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)

        GLES30.glUseProgram(bakeProg)
        GLES30.glUniformMatrix4fv(bakeViewProjLoc, 1, false, viewProjMat, 0)
        GLES30.glUniform3f(bakeCamPosLoc, CAM_EYE_X, CAM_EYE_Y, CAM_EYE_Z)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glUniform1i(bakeTexLoc, 0)

        mesh.bindAttributes()

        for (pass in 0..1) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, if (pass == 0) fboData else fboMeta)
            if (pass == 0) GLES30.glClearColor(0.01f, 0f, 0f, 0f)
            else GLES30.glClearColor(1.0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
            GLES30.glUniform1i(bakePassModeLoc, pass)

            for (r in mesh.ranges) {
                val texId = when (r.mat) {
                    CityMesh.MAT_GROUND -> tex.roadTex
                    CityMesh.MAT_SLAB -> tex.slabTex
                    CityMesh.MAT_TOWER -> tex.towerTex
                    CityMesh.MAT_DARK -> tex.darkTex
                    CityMesh.MAT_LANDMARK -> tex.landmarkTex
                    else -> 0
                }
                if (texId != 0) {
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
                    GLES30.glUniform1i(bakeUseTexLoc, 1)
                } else {
                    GLES30.glUniform1i(bakeUseTexLoc, 0)
                }
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, r.offset, r.count)
            }
        }

        mesh.unbindAttributes()
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        baked = true
    }

    private fun updateCarsAndPack(dt: Float, mainGreen: Boolean, crossGreen: Boolean, beat: Float): Int {
        var o = 0
        val count = cars.size
        for (i in 0 until count) {
            val c = cars[i]
            val stopLine = if (c.isMainRoad) {
                if (c.dir < 0f) 11.8f else -11.8f
            } else {
                if (c.dir > 0f) -13.8f else 13.8f
            }
            val green = if (c.isMainRoad) mainGreen else crossGreen
            var targetSpeed = c.maxSpeed

            val distToStop = (stopLine - c.pos) * c.dir
            if (!green && distToStop in -0.5f..26f) {
                targetSpeed = if (distToStop <= 2.2f) 0f else (distToStop - 2.2f).coerceAtLeast(0f) * 0.72f
            }

            var nearestGap = 999f
            for (j in 0 until count) {
                if (i == j) continue
                val other = cars[j]
                if (other.isMainRoad != c.isMainRoad || other.dir != c.dir || abs(other.laneCoord - c.laneCoord) > 0.5f) continue
                val delta = (other.pos - c.pos) * c.dir
                if (delta > 0f && delta < nearestGap) {
                    nearestGap = delta - (other.length + c.length) * 0.5f
                }
            }
            if (nearestGap < 14f) {
                val followSpeed = ((nearestGap - 2.8f) * 1.4f).coerceAtLeast(0f)
                targetSpeed = min(targetSpeed, followSpeed)
            }

            val accel = if (targetSpeed < c.speed) 22f else 9.5f
            val dv = (targetSpeed - c.speed).coerceIn(-accel * dt, accel * dt)
            c.speed = (c.speed + dv).coerceAtLeast(0f)
            c.pos += c.dir * c.speed * dt

            if (c.isMainRoad) {
                if (c.dir > 0f && c.pos > 66f) c.pos = -158f
                if (c.dir < 0f && c.pos < -158f) c.pos = 66f
            } else {
                if (c.dir > 0f && c.pos > 120f) c.pos = -120f
                if (c.dir < 0f && c.pos < -120f) c.pos = 120f
            }

            val cx = if (c.isMainRoad) c.laneCoord else c.pos
            val cz = if (c.isMainRoad) c.pos else c.laneCoord
            val fx = if (c.isMainRoad) 0f else c.dir
            val fz = if (c.isMainRoad) c.dir else 0f
            val rx = -fz
            val rz = fx

            val halfL = c.length * 0.5f
            val halfW = c.width * 0.5f
            val braking = c.speed < c.maxSpeed * 0.42f
            val headLen = (4.2f + c.speed * 0.46f) * (1f + beat * 0.14f)
            val tailLen = (2.8f + c.speed * 0.24f + if (braking) 1.5f else 0f) * (1f + beat * 0.14f)

            o = emitQuad(
                o,
                cx - fx * halfL, cz - fz * halfL,
                cx + fx * halfL, cz + fz * halfL,
                rx, rz, halfW, 0.24f, 0.85f, 0f
            )
            o = emitQuad(
                o,
                cx + fx * halfL, cz + fz * halfL,
                cx + fx * (halfL + headLen), cz + fz * (halfL + headLen),
                rx, rz, halfW * 1.15f, 0.28f, if (c.warmLamp) 0.72f else 0.80f, 1f
            )
            o = emitQuad(
                o,
                cx - fx * halfL, cz - fz * halfL,
                cx - fx * (halfL + tailLen), cz - fz * (halfL + tailLen),
                rx, rz, halfW * 1.10f, 0.29f, if (braking) 1.05f else 0.58f, 2f
            )
        }
        return o / FLOATS_PER_CAR_VERT
    }

    private fun emitQuad(
        offset: Int,
        x0: Float, z0: Float,
        x1: Float, z1: Float,
        rx: Float, rz: Float,
        halfW: Float,
        y: Float,
        alpha: Float,
        mode: Float
    ): Int {
        var o = offset
        val p0lx = x0 - rx * halfW; val p0lz = z0 - rz * halfW
        val p0rx = x0 + rx * halfW; val p0rz = z0 + rz * halfW
        val p1rx = x1 + rx * halfW; val p1rz = z1 + rz * halfW
        val p1lx = x1 - rx * halfW; val p1lz = z1 - rz * halfW

        carArray[o++] = p0lx; carArray[o++] = y; carArray[o++] = p0lz; carArray[o++] = -1f; carArray[o++] = 0f; carArray[o++] = alpha; carArray[o++] = mode
        carArray[o++] = p0rx; carArray[o++] = y; carArray[o++] = p0rz; carArray[o++] = 1f;  carArray[o++] = 0f; carArray[o++] = alpha; carArray[o++] = mode
        carArray[o++] = p1rx; carArray[o++] = y; carArray[o++] = p1rz; carArray[o++] = 1f;  carArray[o++] = 1f; carArray[o++] = alpha; carArray[o++] = mode

        carArray[o++] = p0lx; carArray[o++] = y; carArray[o++] = p0lz; carArray[o++] = -1f; carArray[o++] = 0f; carArray[o++] = alpha; carArray[o++] = mode
        carArray[o++] = p1rx; carArray[o++] = y; carArray[o++] = p1rz; carArray[o++] = 1f;  carArray[o++] = 1f; carArray[o++] = alpha; carArray[o++] = mode
        carArray[o++] = p1lx; carArray[o++] = y; carArray[o++] = p1lz; carArray[o++] = -1f; carArray[o++] = 1f; carArray[o++] = alpha; carArray[o++] = mode
        return o
    }

    private fun packPoints(
        timeSec: Float,
        mainGreen: Boolean,
        crossGreen: Boolean,
        bass: Float,
        beat: Float,
        palette: FloatArray
    ) {
        val coolR = palette[3]; val coolG = palette[4]; val coolB = palette[5]
        val warmR = palette[6]; val warmG = palette[7]; val warmB = palette[8]
        val redR = palette[9]; val redG = palette[10]; val redB = palette[11]
        val pulse = 1.0f + bass * 0.22f + beat * 0.28f

        var o = 0
        for (sp in mesh.pointSprites) {
            pointArray[o++] = sp.x
            pointArray[o++] = sp.y
            pointArray[o++] = sp.z
            when {
                sp.kind < 0.5f -> {
                    pointArray[o++] = sp.size * (0.96f + bass * 0.14f)
                    pointArray[o++] = (1.0f * 0.55f + warmR * 0.45f) * 0.85f * pulse
                    pointArray[o++] = (0.70f * 0.55f + warmG * 0.45f) * 0.85f * pulse
                    pointArray[o++] = (0.34f * 0.55f + warmB * 0.45f) * 0.85f * pulse
                }
                sp.kind < 1.5f -> {
                    pointArray[o++] = sp.size * (0.96f + bass * 0.14f)
                    pointArray[o++] = (0.72f * 0.55f + coolR * 0.45f) * 0.78f * pulse
                    pointArray[o++] = (0.90f * 0.55f + coolG * 0.45f) * 0.78f * pulse
                    pointArray[o++] = (1.0f * 0.55f + coolB * 0.45f) * 0.78f * pulse
                }
                sp.kind < 2.75f -> {
                    val isCross = sp.kind > 2.25f
                    val go = if (isCross) crossGreen else mainGreen
                    pointArray[o++] = sp.size
                    if (go) {
                        pointArray[o++] = 0.16f; pointArray[o++] = 1.00f; pointArray[o++] = 0.44f
                    } else {
                        pointArray[o++] = 1.00f; pointArray[o++] = 0.14f; pointArray[o++] = 0.14f
                    }
                }
                else -> {
                    val blink = if (((timeSec * 0.65f + sp.phase) % 1.0f) < 0.24f) 1.0f else 0.12f
                    pointArray[o++] = sp.size * (0.85f + 0.35f * blink)
                    pointArray[o++] = (0.95f * 0.65f + redR * 0.35f) * blink * 1.15f
                    pointArray[o++] = (0.08f * 0.65f + redG * 0.35f) * blink * 0.65f
                    pointArray[o++] = (0.10f * 0.65f + redB * 0.35f) * blink * 0.65f
                }
            }
        }
    }

    fun draw(
        viewW: Int,
        viewH: Int,
        dt: Float,
        timeSec: Float,
        bass: Float,
        mid: Float,
        high: Float,
        beat: Float,
        palette: FloatArray
    ) {
        if (!initialized) return
        if (!baked || bakeW != viewW || bakeH != viewH) {
            bakeStaticCity(viewW, viewH)
        }

        signalTimer = (signalTimer + dt) % 21.0f
        val mainGreen = signalTimer < 10.5f
        val crossGreen = signalTimer >= 12.5f && signalTimer < 19.0f

        GLES30.glViewport(0, 0, viewW, viewH)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 1) Composite baked city layers
        GLES30.glUseProgram(compositeProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, cityDataTex)
        GLES30.glUniform1i(compDataLoc, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, cityMetaTex)
        GLES30.glUniform1i(compMetaLoc, 1)
        GLES30.glUniform3fv(compPaletteLoc, 4, palette, 0)
        GLES30.glUniform1f(compTimeLoc, timeSec)
        GLES30.glUniform1f(compBassLoc, bass)
        GLES30.glUniform1f(compMidLoc, mid)
        GLES30.glUniform1f(compHighLoc, high)
        GLES30.glUniform1f(compBeatLoc, beat)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)

        // 2) Traffic & twin headlight/taillight streaks clipped smoothly via uCityData.a (roadVis)
        val carVertCount = updateCarsAndPack(dt, mainGreen, crossGreen, beat)
        carBuf.position(0)
        carBuf.put(carArray, 0, carVertCount * FLOATS_PER_CAR_VERT)
        carBuf.position(0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
        GLES30.glUseProgram(trafficProg)
        GLES30.glUniformMatrix4fv(trafViewProjLoc, 1, false, viewProjMat, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, cityDataTex)
        GLES30.glUniform1i(trafDataLoc, 0)
        GLES30.glUniform2f(trafResLoc, viewW.toFloat(), viewH.toFloat())
        GLES30.glUniform3fv(trafPaletteLoc, 4, palette, 0)
        GLES30.glUniform1f(trafBeatLoc, beat)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, carVbo)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, carVertCount * FLOATS_PER_CAR_VERT * 4, carBuf)
        val cStride = FLOATS_PER_CAR_VERT * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, cStride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, cStride, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, cStride, 20)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, cStride, 24)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, carVertCount)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDisableVertexAttribArray(3)

        // 3) Depth-only pass of static buildings so streetlights/signals/beacons occlude behind towers
        if (depthProg != 0 && mesh.pointSprites.isNotEmpty()) {
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDepthMask(true)
            GLES30.glColorMask(false, false, false, false)
            GLES30.glUseProgram(depthProg)
            GLES30.glUniformMatrix4fv(depthViewProjLoc, 1, false, viewProjMat, 0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vboId)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, CityMesh.STRIDE_BYTES, 0)
            for (r in mesh.ranges) {
                if (r.mat == CityMesh.MAT_GROUND) continue
                GLES30.glDrawArrays(GLES30.GL_TRIANGLES, r.offset, r.count)
            }
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glColorMask(true, true, true, true)
            GLES30.glDepthMask(false)

            // 4) Additive point-sprite streetlights, traffic signals & blinking aviation beacons
            packPoints(timeSec, mainGreen, crossGreen, bass, beat, palette)
            pointBuf.position(0)
            pointBuf.put(pointArray)
            pointBuf.position(0)

            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            GLES30.glUseProgram(pointProg)
            GLES30.glUniformMatrix4fv(ptViewProjLoc, 1, false, viewProjMat, 0)
            GLES30.glUniform1f(ptScaleLoc, (viewH / 1080f).coerceIn(0.65f, 2.1f))

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, pointVbo)
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, pointArray.size * 4, pointBuf)
            val pStride = FLOATS_PER_POINT * 4
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, pStride, 0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glVertexAttribPointer(1, 1, GLES30.GL_FLOAT, false, pStride, 12)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, pStride, 16)
            GLES30.glDrawArrays(GLES30.GL_POINTS, 0, mesh.pointSprites.size)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glDisableVertexAttribArray(1)
            GLES30.glDisableVertexAttribArray(2)
        }

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
    }
}
