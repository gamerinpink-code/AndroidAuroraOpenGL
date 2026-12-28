package com.aom.auroravisualiser.gl

import android.opengl.GLES30
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.min
import kotlin.math.tan
import kotlin.random.Random

/**
 * Multi-pass baked 3D Neon City renderer (v30):
 *  - Static architecture & textured wet asphalt bake once per viewport size into RGBA8 FBOs
 *    (cityDataTex: albedo / cool emit / warm emit / roadVis; cityMetaTex: fog / zone / height / wetMask).
 *  - Shared single building-only depth pre-pass provides exact 3D depth occlusion (GL_LEQUAL)
 *    for car shadows, solid 3D cars, headlight/taillight passes, streetlights, signals, and
 *    rooftop aviation beacons — zero roadVis hatch-marking clipping or duplicate depth passes.
 *  - Two-pass realistic traffic rendering matched to aerial night traffic proportions:
 *      Pass 3A: Soft alpha-blended contact shadows (depthMask false).
 *      Pass 3B: Solid alpha-blended 3D car chassis + sloped cabin/roof with distance fog matching
 *               COMPOSITE_FS tone-mapping and per-car wrap boundary fade (depthMask true).
 *      Pass 3C: Additive seamless wet-asphalt low-beam wash, crisp separated twin headlight cores,
 *               razor-thin tapered crimson-orange-red taillight streaks, brake-lamp glow, and
 *               subtle wet-road rear sheen (depthMask false).
 *  - Extended horizon/offscreen traffic wraps (main: [-255, +56], cross: [-142, +142]) with
 *    queue-safe spawn clearance so cars melt smoothly into fog long before wrapping.
 *  - Movement-only audio reactivity on traffic: smoothed energy drives traffic speed while keeping
 *    headlights, taillights, streetlights, and beacons steady and strobe-free.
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
        // Tightened near plane improves 16-bit depth precision ~5.8x across the visible corridor
        private const val CAM_NEAR = 12.0f
        private const val CAM_FAR = 450.0f

        private const val MAIN_WRAP_LO = -255f
        private const val MAIN_WRAP_HI = 56f
        private const val MAIN_FADE_SPAN = 26f
        private const val CROSS_WRAP_LO = -142f
        private const val CROSS_WRAP_HI = 142f
        private const val CROSS_FADE_SPAN = 22f

        private const val CAR_COUNT = 124
        // Vertex layout for both traffic VBO ranges:
        // (x, y, z, u, v, r, g, b, alpha, mode, fade) = 11 floats
        private const val FLOATS_PER_TRAF_VERT = 11
        private const val SHADOW_VERTS_PER_CAR = 6
        private const val BODY_VERTS_PER_CAR = 60     // 5-face chassis (30) + 5-face sloped cabin (30)
        private const val LIGHT_VERTS_PER_CAR = 24    // cone wash (6) + head cores (6) + tail streaks (6) + rear wet wash (6)
        private const val FLOATS_PER_POINT = 7

        private val FULLSCREEN_QUAD = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)

        // Subtle dark metallic urban paint palette (obsidian, slate, navy, graphite, silver-gray, plum-black)
        private val BODY_COLORS = arrayOf(
            floatArrayOf(0.08f, 0.09f, 0.12f),
            floatArrayOf(0.14f, 0.16f, 0.20f),
            floatArrayOf(0.07f, 0.10f, 0.16f),
            floatArrayOf(0.22f, 0.24f, 0.28f),
            floatArrayOf(0.16f, 0.11f, 0.13f),
            floatArrayOf(0.10f, 0.14f, 0.15f),
            floatArrayOf(0.28f, 0.30f, 0.34f),
            floatArrayOf(0.12f, 0.09f, 0.14f)
        )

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
                vec3 skyCol = skyBg + horizonTint * hBand * (0.65 + uBass * 0.08);

                // Calm city shimmer — keeps windows and atmosphere realistic without harsh strobing
                float waveCool = 0.93 + 0.09 * sin(uTime * 0.75 + zone * 18.0 + uHigh * 0.25);
                float waveWarm = 0.94 + 0.08 * sin(uTime * 0.58 + zone * 14.0 + 1.7 + uMid * 0.20);
                float cityGain = 1.0 + uBass * 0.04 + uBeat * 0.02;

                float streetBounce = exp(-heightN * 7.2) * (1.0 - roadVis);
                vec3 litAlbedo = mix(skyBg * 1.25, vec3(0.20, 0.24, 0.34), albedo) * (0.78 + 0.16 * heightN);
                litAlbedo += warmCol * streetBounce * albedo * 0.15;

                vec3 emit = coolCol * coolEmit * (1.28 * waveCool * cityGain)
                          + warmCol * warmEmit * (1.36 * waveWarm * cityGain);

                float shimmer = 0.5 + 0.5 * sin(vUv.x * 160.0 + vUv.y * 110.0 + uTime * 1.2);
                vec3 wetRefl = mix(coolCol, warmCol, 0.45 + 0.25 * sin(vUv.x * 6.0))
                             * wet * roadVis * (0.048 + 0.036 * shimmer) * (1.0 + uBass * 0.14);

                vec3 col = litAlbedo + emit + wetRefl;

                vec3 fogCol = skyBg * 1.35 + horizonTint * (0.38 + uBass * 0.06);
                col = mix(col, fogCol, fog * 0.88);
                col = mix(col, skyCol, skyMask);

                col = col / (1.0 + col * 0.26);
                col = pow(max(col, vec3(1e-4)), vec3(0.95));

                fragColor = vec4(col, 1.0);
            }
        """

        private const val TRAFFIC_VS = """#version 300 es
            layout(location = 0) in vec3 aPos;
            layout(location = 1) in vec2 aUv;
            layout(location = 2) in vec3 aCol;
            layout(location = 3) in float aAlpha;
            layout(location = 4) in float aMode;
            layout(location = 5) in float aFade;
            uniform mat4 uViewProj;
            uniform vec3 uCamPos;
            out vec2 vUv;
            out vec3 vCol;
            out float vAlpha;
            out float vMode;
            out float vFade;
            out float vFog;
            void main() {
                vUv = aUv;
                vCol = aCol;
                vAlpha = aAlpha;
                vMode = aMode;
                vFade = aFade;
                // Compute distance fog directly from world position so raised roofs never sample background tower fog
                vFog = smoothstep(95.0, 290.0, length(aPos - uCamPos));
                gl_Position = uViewProj * vec4(aPos, 1.0);
            }
        """

        private const val TRAFFIC_BODY_FS = """#version 300 es
            precision highp float;
            uniform vec3 uPalette[4];
            uniform float uBass;
            in vec2 vUv;
            in vec3 vCol;
            in float vAlpha;
            in float vMode;
            in float vFade;
            in float vFog;
            out vec4 fragColor;

            void main() {
                float hazeFade = 1.0 - smoothstep(0.18, 0.90, vFog);
                float vis = vFade * hazeFade;
                if (vis < 0.015) discard;

                vec3 skyBg = mix(uPalette[0] * 0.90, vec3(0.008, 0.012, 0.028), 0.55);
                vec3 horizonTint = mix(uPalette[0] * 2.2, uPalette[2] * 0.22 + uPalette[1] * 0.14, 0.48);
                vec3 fogCol = skyBg * 1.35 + horizonTint * (0.38 + uBass * 0.06);

                if (vMode < 0.5) {
                    // Mode 0: Soft rounded contact shadow directly beneath chassis
                    float dx = max(0.0, abs(vUv.x) - 0.62) / 0.38;
                    float dy = max(0.0, abs(vUv.y * 2.0 - 1.0) - 0.66) / 0.34;
                    float dist2 = dx * dx + dy * dy;
                    float sh = exp(-dist2 * 2.8) * smoothstep(1.0, 0.15, max(abs(vUv.x), abs(vUv.y * 2.0 - 1.0)));
                    float a = sh * vAlpha * vis;
                    if (a < 0.01) discard;
                    fragColor = vec4(vec3(0.004, 0.006, 0.012), a);
                    return;
                }

                // Mode 1: Lower painted metallic chassis | Mode 2: Sloped cabin / tinted glass / roof
                vec3 base = vCol;
                if (vMode < 1.5) {
                    // Subtle overhead urban sky/streetlamp sheen along metallic hood/body panels
                    float rim = smoothstep(0.68, 1.0, abs(vUv.x)) * 0.10;
                    float hd = vUv.y - 0.72;
                    float hoodSpec = exp(-hd * hd * 16.0) * 0.18;
                    base += vec3(0.18, 0.22, 0.30) * (hoodSpec + rim);
                } else {
                    float glassRim = smoothstep(0.76, 1.0, max(abs(vUv.x), abs(vUv.y * 2.0 - 1.0))) * 0.08;
                    base += vec3(0.16, 0.22, 0.32) * glassRim;
                }

                // Blend solid car color smoothly into exact COMPOSITE_FS fog color before fading alpha at far limit
                vec3 col = mix(base, fogCol, vFog * 0.88);
                col = col / (1.0 + col * 0.26);
                col = pow(max(col, vec3(1e-4)), vec3(0.95));

                float bodyAlpha = vAlpha * vFade * (1.0 - smoothstep(0.76, 0.98, vFog));
                if (bodyAlpha < 0.015) discard;
                fragColor = vec4(col, bodyAlpha);
            }
        """

        private const val TRAFFIC_LIGHT_FS = """#version 300 es
            precision highp float;
            uniform sampler2D uCityMeta;
            uniform vec2 uRes;
            uniform vec3 uPalette[4];
            in vec2 vUv;
            in vec3 vCol;
            in float vAlpha;
            in float vMode;
            in float vFade;
            in float vFog;
            out vec4 fragColor;

            void main() {
                float hazeFade = 1.0 - smoothstep(0.18, 0.90, vFog);
                float vis = vFade * hazeFade;
                if (vis < 0.01) discard;

                vec3 col = vCol;
                float intensity = 0.0;

                if (vMode < 3.5) {
                    // Mode 3: Seamless flared low-beam wash on wet asphalt (no diagonal triangulation seam)
                    float coneHalfW = mix(0.54, 1.0, vUv.y);
                    float x = vUv.x / coneHalfW;
                    float radial = exp(-x * x * 2.2) * smoothstep(1.02, 0.45, abs(x));
                    float tb = (abs(x) - 0.56) * 3.8;
                    float twinBias = 0.72 + 0.28 * exp(-tb * tb);
                    float forward = smoothstep(0.0, 0.08, vUv.y) * pow(max(1e-4, 1.0 - vUv.y), 1.95);
                    float wet = texture(uCityMeta, gl_FragCoord.xy / uRes).a;
                    float wetGain = 0.85 + 0.55 * wet;
                    col = mix(vCol, mix(uPalette[1], vec3(1.0), 0.78), 0.14);
                    intensity = radial * twinBias * forward * wetGain * vAlpha * 0.42;
                } else if (vMode < 4.5) {
                    // Mode 4: Crisp separated twin headlight lens cores & micro-streaks (never fuse into a bar)
                    float x = abs(vUv.x);
                    float spread = 7.8 + vUv.y * 3.0;
                    float hx = x - 0.72;
                    float twinCore = exp(-(hx * spread) * (hx * spread));
                    float bulbHot = exp(-(hx * 11.0) * (hx * 11.0)) * exp(-vUv.y * vUv.y * 38.0);
                    float tail = pow(max(1e-4, 1.0 - vUv.y), 2.35);
                    vec3 coolMix = mix(uPalette[1], vec3(1.0), 0.82);
                    col = mix(vCol, coolMix, 0.12) + vec3(0.25, 0.25, 0.28) * bulbHot;
                    intensity = (twinCore * tail * 0.92 + bulbHot * 1.15) * vAlpha;
                } else if (vMode < 5.5) {
                    // Mode 5: Razor-thin tapered crimson-orange-red taillight streaks + brake lamps
                    float x = abs(vUv.x);
                    float brakeFactor = clamp((vAlpha - 0.75) / 0.95, 0.0, 1.0);
                    float spread = 8.4 + vUv.y * 4.8;
                    float tx = x - 0.72;
                    float twinStreak = exp(-(tx * spread) * (tx * spread));
                    float lensCore = exp(-(tx * 10.5) * (tx * 10.5)) * exp(-vUv.y * vUv.y * 34.0);
                    float centerStop = exp(-x * x * 18.0) * exp(-vUv.y * vUv.y * 55.0) * brakeFactor * 0.55;
                    float trailFall = pow(max(1e-4, 1.0 - vUv.y), 1.85);
                    float softHalo = exp(-x * x * 2.8) * trailFall * 0.18;
                    // Rich scarlet/orange-red core fading to deep crimson tail, lightly palette-harmonized
                    vec3 tailBase = mix(vec3(1.00, 0.15, 0.09), uPalette[3], 0.14);
                    vec3 hotCore = vec3(1.00, 0.44, 0.30);
                    col = mix(tailBase, hotCore, clamp(lensCore * 0.85 + brakeFactor * 0.18, 0.0, 1.0));
                    intensity = (twinStreak * trailFall * 1.12 + lensCore * (0.95 + brakeFactor * 0.55) + centerStop + softHalo) * vAlpha;
                } else {
                    // Mode 6: Subtle wet-asphalt crimson/amber reflection wash behind taillights
                    float x = abs(vUv.x);
                    float wash = exp(-x * x * 2.6) * smoothstep(0.0, 0.10, vUv.y) * pow(max(1e-4, 1.0 - vUv.y), 2.1);
                    float wet = texture(uCityMeta, gl_FragCoord.xy / uRes).a;
                    float wetGain = 0.45 + 0.95 * wet;
                    col = mix(vec3(0.95, 0.14, 0.08), uPalette[3], 0.14);
                    intensity = wash * wetGain * vAlpha * 0.24;
                }

                fragColor = vec4(col * intensity * vis, 1.0);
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
                float halo = pow(max(1e-4, 1.0 - d * 2.0), 2.4) * 0.55;
                fragColor = vec4(vCol * (core + halo), 1.0);
            }
        """

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }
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
        val warmLamp: Boolean,
        val bodyR: Float,
        val bodyG: Float,
        val bodyB: Float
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

    private var trafficBodyProg = 0
    private var trafBodyViewProjLoc = -1
    private var trafBodyCamPosLoc = -1
    private var trafBodyPaletteLoc = -1
    private var trafBodyBassLoc = -1

    private var trafficLightProg = 0
    private var trafLightViewProjLoc = -1
    private var trafLightCamPosLoc = -1
    private var trafLightMetaLoc = -1
    private var trafLightResLoc = -1
    private var trafLightPaletteLoc = -1

    private var pointProg = 0
    private var ptViewProjLoc = -1
    private var ptScaleLoc = -1

    private var quadVbo = 0
    private var shadowVbo = 0
    private var bodyVbo = 0
    private var lightVbo = 0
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
    private val shadowArray = FloatArray(CAR_COUNT * SHADOW_VERTS_PER_CAR * FLOATS_PER_TRAF_VERT)
    private val bodyArray = FloatArray(CAR_COUNT * BODY_VERTS_PER_CAR * FLOATS_PER_TRAF_VERT)
    private val lightArray = FloatArray(CAR_COUNT * LIGHT_VERTS_PER_CAR * FLOATS_PER_TRAF_VERT)

    private val shadowBuf: FloatBuffer = ByteBuffer.allocateDirect(shadowArray.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val bodyBuf: FloatBuffer = ByteBuffer.allocateDirect(bodyArray.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val lightBuf: FloatBuffer = ByteBuffer.allocateDirect(lightArray.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private var pointArray = FloatArray(0)
    private var pointBuf: FloatBuffer = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private var signalTimer = 0f
    private var smoothedEnergy = 0f

    fun init() {
        baked = false
        bakeW = 0
        bakeH = 0
        fboData = 0
        fboMeta = 0
        cityDataTex = 0
        cityMetaTex = 0
        depthRbo = 0
        smoothedEnergy = 0f

        textures = CityAtlas.createAll()
        mesh.init()

        val bufs = IntArray(5)
        GLES30.glGenBuffers(5, bufs, 0)
        quadVbo = bufs[0]
        shadowVbo = bufs[1]
        bodyVbo = bufs[2]
        lightVbo = bufs[3]
        pointVbo = bufs[4]

        val qBuf = ByteBuffer.allocateDirect(FULLSCREEN_QUAD.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        qBuf.put(FULLSCREEN_QUAD).position(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, FULLSCREEN_QUAD.size * 4, qBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, shadowVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, shadowArray.size * 4, null, GLES30.GL_DYNAMIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bodyVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, bodyArray.size * 4, null, GLES30.GL_DYNAMIC_DRAW)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, lightVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, lightArray.size * 4, null, GLES30.GL_DYNAMIC_DRAW)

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

        trafficBodyProg = ShaderCompiler.buildProgram(TRAFFIC_VS, TRAFFIC_BODY_FS)
        if (trafficBodyProg != 0) {
            trafBodyViewProjLoc = GLES30.glGetUniformLocation(trafficBodyProg, "uViewProj")
            trafBodyCamPosLoc = GLES30.glGetUniformLocation(trafficBodyProg, "uCamPos")
            trafBodyPaletteLoc = GLES30.glGetUniformLocation(trafficBodyProg, "uPalette")
            trafBodyBassLoc = GLES30.glGetUniformLocation(trafficBodyProg, "uBass")
        }

        trafficLightProg = ShaderCompiler.buildProgram(TRAFFIC_VS, TRAFFIC_LIGHT_FS)
        if (trafficLightProg != 0) {
            trafLightViewProjLoc = GLES30.glGetUniformLocation(trafficLightProg, "uViewProj")
            trafLightCamPosLoc = GLES30.glGetUniformLocation(trafficLightProg, "uCamPos")
            trafLightMetaLoc = GLES30.glGetUniformLocation(trafficLightProg, "uCityMeta")
            trafLightResLoc = GLES30.glGetUniformLocation(trafficLightProg, "uRes")
            trafLightPaletteLoc = GLES30.glGetUniformLocation(trafficLightProg, "uPalette")
        }

        pointProg = ShaderCompiler.buildProgram(POINT_VS, POINT_FS)
        if (pointProg != 0) {
            ptViewProjLoc = GLES30.glGetUniformLocation(pointProg, "uViewProj")
            ptScaleLoc = GLES30.glGetUniformLocation(pointProg, "uScale")
        }

        spawnCars()
        initialized = (
            bakeProg != 0 &&
                depthProg != 0 &&
                compositeProg != 0 &&
                trafficBodyProg != 0 &&
                trafficLightProg != 0 &&
                pointProg != 0
            )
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
            val perLane = if (isMain) 14 else 10
            val lo = if (isMain) MAIN_WRAP_LO else CROSS_WRAP_LO
            val hi = if (isMain) MAIN_WRAP_HI else CROSS_WRAP_HI
            val span = hi - lo
            for (lane in lanes) {
                for (j in 0 until perLane) {
                    if (idx >= CAR_COUNT) return
                    val pos = lo + (j + 0.15f + rng.nextFloat() * 0.45f) * (span / perLane)
                    val maxSpd = if (isMain) (13.5f + rng.nextFloat() * 5.5f) else (10.5f + rng.nextFloat() * 4.5f)
                    val paint = BODY_COLORS[rng.nextInt(BODY_COLORS.size)]
                    cars.add(
                        Car(
                            isMainRoad = isMain,
                            laneCoord = lane,
                            dir = dir,
                            pos = pos.coerceIn(lo + 1f, hi - 1f),
                            speed = maxSpd * 0.70f,
                            maxSpeed = maxSpd,
                            length = 3.55f + rng.nextFloat() * 0.65f,
                            width = 1.62f + rng.nextFloat() * 0.16f,
                            warmLamp = rng.nextFloat() < 0.46f,
                            bodyR = paint[0],
                            bodyG = paint[1],
                            bodyB = paint[2]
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

        val aspect = (viewW.toFloat() / viewH.toFloat().coerceAtLeast(1f)).coerceAtLeast(0.35f)
        val fovYDeg = if (aspect < 1.0f) {
            // Portrait FOV guard: preserve urban corridor width without excessive vertical distortion
            val tanHalfV = tan(Math.toRadians((CAM_FOV_DEG * 0.5).toDouble())) * (1.0f / aspect).coerceAtMost(1.85f)
            Math.toDegrees(2.0 * atan(tanHalfV)).toFloat().coerceIn(CAM_FOV_DEG, 64f)
        } else {
            CAM_FOV_DEG
        }
        Matrix.setLookAtM(viewMat, 0, CAM_EYE_X, CAM_EYE_Y, CAM_EYE_Z, CAM_TGT_X, CAM_TGT_Y, CAM_TGT_Z, 0f, 1f, 0f)
        Matrix.perspectiveM(projMat, 0, fovYDeg, aspect, CAM_NEAR, CAM_FAR)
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
                if (r.count <= 0) continue
                val texId = when (r.mat) {
                    CityMesh.MAT_GROUND -> tex.roadTex
                    CityMesh.MAT_SLAB -> tex.slabTex
                    CityMesh.MAT_TOWER -> tex.towerTex
                    CityMesh.MAT_DARK -> tex.darkTex
                    CityMesh.MAT_LANDMARK -> tex.landmarkTex
                    CityMesh.MAT_OFFICE_BAND -> tex.officeBandTex
                    CityMesh.MAT_RESI_WARM -> tex.resiWarmTex
                    CityMesh.MAT_BRUTALIST -> tex.brutalistTex
                    CityMesh.MAT_GLASS_DIAG -> tex.glassDiagTex
                    CityMesh.MAT_RETAIL_LOW -> tex.retailLowTex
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

    private fun updateCarsAndPack(
        simDt: Float,
        mainGreen: Boolean,
        crossGreen: Boolean
    ): Triple<Int, Int, Int> {
        var so = 0
        var bo = 0
        var lo = 0
        val count = cars.size

        for (i in 0 until count) {
            val c = cars[i]
            val wrapLo = if (c.isMainRoad) MAIN_WRAP_LO else CROSS_WRAP_LO
            val wrapHi = if (c.isMainRoad) MAIN_WRAP_HI else CROSS_WRAP_HI
            val fadeSpan = if (c.isMainRoad) MAIN_FADE_SPAN else CROSS_FADE_SPAN

            val stopLine = if (c.isMainRoad) {
                if (c.dir < 0f) 11.8f else -11.8f
            } else {
                if (c.dir > 0f) -13.8f else 13.8f
            }
            val green = if (c.isMainRoad) mainGreen else crossGreen
            var targetSpeed = c.maxSpeed

            val distToStop = (stopLine - c.pos) * c.dir
            if (!green && distToStop in -0.5f..28f) {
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
                val followSpeed = ((nearestGap - 2.6f) * 1.45f).coerceAtLeast(0f)
                targetSpeed = min(targetSpeed, followSpeed)
            }

            val accel = if (targetSpeed < c.speed) 24f else 9.5f
            val dv = (targetSpeed - c.speed).coerceIn(-accel * simDt, accel * simDt)
            c.speed = (c.speed + dv).coerceAtLeast(0f)
            c.pos += c.dir * c.speed * simDt

            // Queue-safe offscreen/fogged wrap: only re-enter at the spawn edge when slot is clear
            val pastEnd = (c.dir > 0f && c.pos > wrapHi) || (c.dir < 0f && c.pos < wrapLo)
            if (pastEnd) {
                val spawnPos = if (c.dir > 0f) wrapLo else wrapHi
                var entryClear = true
                var entryLeadSpeed = c.maxSpeed
                for (j in 0 until count) {
                    if (i == j) continue
                    val other = cars[j]
                    if (other.isMainRoad != c.isMainRoad || other.dir != c.dir || abs(other.laneCoord - c.laneCoord) > 0.5f) continue
                    val deltaFromSpawn = (other.pos - spawnPos) * c.dir
                    val minClear = (other.length + c.length) * 0.5f + 5.0f
                    if (deltaFromSpawn > -minClear && deltaFromSpawn < minClear) {
                        entryClear = false
                        break
                    } else if (deltaFromSpawn >= minClear && deltaFromSpawn < minClear + 8f) {
                        entryLeadSpeed = min(entryLeadSpeed, other.speed)
                    }
                }
                if (entryClear) {
                    c.pos = spawnPos
                    c.speed = min(c.maxSpeed * 0.78f, entryLeadSpeed)
                } else {
                    // Hold invisibly just outside the wrap boundary until the entry slot clears
                    c.pos = if (c.dir > 0f) wrapHi + 0.5f else wrapLo - 0.5f
                    c.speed = 0f
                    continue
                }
            }

            val edgeDist = min(c.pos - wrapLo, wrapHi - c.pos).coerceAtLeast(0f)
            val boundaryFade = smoothstep(0f, fadeSpan, edgeDist)
            if (boundaryFade < 0.005f) continue

            val cx = if (c.isMainRoad) c.laneCoord else c.pos
            val cz = if (c.isMainRoad) c.pos else c.laneCoord
            val fx = if (c.isMainRoad) 0f else c.dir
            val fz = if (c.isMainRoad) c.dir else 0f
            val rx = -fz
            val rz = fx

            val halfL = c.length * 0.5f
            val halfW = c.width * 0.5f
            val speedRatio = (c.speed / c.maxSpeed).coerceIn(0f, 1f)
            val brakeAmt = (1f - speedRatio * 1.9f).coerceIn(0f, 1f)

            // 1) Ground contact shadow (Pass 3A)
            so = emitFlatQuad(
                shadowArray, so,
                cx - fx * (halfL + 0.25f), cz - fz * (halfL + 0.25f),
                cx + fx * (halfL + 0.25f), cz + fz * (halfL + 0.25f),
                rx, rz, halfW + 0.22f, 0.07f,
                0f, 0f, 0f, 0.72f, 0f, boundaryFade
            )

            // 2) Lower painted chassis box (Pass 3B) — 5 faces (top + 4 sides)
            bo = emitTaperedBox(
                bodyArray, bo,
                cx, cz, fx, fz, rx, rz,
                bRear = -halfL, bFront = halfL, bHalfW = halfW, y0 = 0.12f,
                tRear = -halfL * 0.98f, tFront = halfL * 0.97f, tHalfW = halfW * 0.96f, y1 = 0.62f,
                topR = c.bodyR, topG = c.bodyG, topB = c.bodyB,
                frontR = c.bodyR * 0.78f, frontG = c.bodyG * 0.78f, frontB = c.bodyB * 0.80f,
                rearR = c.bodyR * 0.72f, rearG = c.bodyG * 0.72f, rearB = c.bodyB * 0.74f,
                sideR = c.bodyR * 0.88f, sideG = c.bodyG * 0.88f, sideB = c.bodyB * 0.90f,
                alpha = 0.98f, mode = 1f, fade = boundaryFade
            )

            // 3) Sloped greenhouse cabin + tinted glass + painted roof (Pass 3B)
            val glassR = 0.03f; val glassG = 0.05f; val glassB = 0.09f
            bo = emitTaperedBox(
                bodyArray, bo,
                cx, cz, fx, fz, rx, rz,
                bRear = -halfL * 0.68f, bFront = halfL * 0.34f, bHalfW = halfW * 0.83f, y0 = 0.62f,
                tRear = -halfL * 0.50f, tFront = halfL * 0.14f, tHalfW = halfW * 0.72f, y1 = 1.08f,
                topR = c.bodyR * 1.12f, topG = c.bodyG * 1.12f, topB = c.bodyB * 1.15f,
                frontR = glassR, frontG = glassG, frontB = glassB,
                rearR = glassR * 0.85f, rearG = glassG * 0.85f, rearB = glassB * 0.90f,
                sideR = glassR * 0.95f, sideG = glassG * 0.95f, sideB = glassB * 1.05f,
                alpha = 0.99f, mode = 2f, fade = boundaryFade
            )

            // 4) Emissive lights (Pass 3C) — compact proportions matching aerial night footage
            val hlR = if (c.warmLamp) 1.00f else 0.76f
            val hlG = if (c.warmLamp) 0.86f else 0.94f
            val hlB = if (c.warmLamp) 0.68f else 1.00f

            val coneLen = (2.8f + speedRatio * 2.1f).coerceIn(2.6f, 5.1f)
            val headStreakLen = (0.52f + c.speed * 0.078f).coerceAtMost(1.85f)
            val tailLen = if (brakeAmt > 0.45f) {
                (0.90f + c.speed * 0.10f).coerceIn(0.85f, 1.55f)
            } else {
                (1.40f + c.speed * 0.14f).coerceIn(1.40f, 3.85f)
            }

            // Mode 3: Seamless flared low-beam wash on wet asphalt
            lo = emitFlatQuad(
                lightArray, lo,
                cx + fx * (halfL + 0.04f), cz + fz * (halfL + 0.04f),
                cx + fx * (halfL + 0.04f + coneLen), cz + fz * (halfL + 0.04f + coneLen),
                rx, rz, halfW * 1.58f, 0.11f,
                hlR, hlG, hlB, 0.85f, 3f, boundaryFade
            )

            // Mode 4: Crisp separated twin headlight lens cores & micro-streaks
            lo = emitFlatQuad(
                lightArray, lo,
                cx + fx * (halfL + 0.08f), cz + fz * (halfL + 0.08f),
                cx + fx * (halfL + 0.08f + headStreakLen), cz + fz * (halfL + 0.08f + headStreakLen),
                rx, rz, halfW * 0.96f, 0.40f,
                hlR, hlG, hlB, 0.98f, 4f, boundaryFade
            )

            // Mode 5: Razor-thin tapered crimson-orange-red taillight streaks + brake lamps
            val tailAlpha = 0.78f + brakeAmt * 0.92f
            lo = emitFlatQuad(
                lightArray, lo,
                cx - fx * (halfL + 0.08f), cz - fz * (halfL + 0.08f),
                cx - fx * (halfL + 0.08f + tailLen), cz - fz * (halfL + 0.08f + tailLen),
                rx, rz, halfW * 0.98f, 0.34f,
                1.00f, 0.16f, 0.10f, tailAlpha, 5f, boundaryFade
            )

            // Mode 6: Subtle wet-asphalt rear crimson glow wash
            lo = emitFlatQuad(
                lightArray, lo,
                cx - fx * (halfL + 0.04f), cz - fz * (halfL + 0.04f),
                cx - fx * (halfL + 0.04f + tailLen * 0.78f), cz - fz * (halfL + 0.04f + tailLen * 0.78f),
                rx, rz, halfW * 1.28f, 0.11f,
                0.95f, 0.14f, 0.08f, 0.72f + brakeAmt * 0.45f, 6f, boundaryFade
            )
        }

        return Triple(
            so / FLOATS_PER_TRAF_VERT,
            bo / FLOATS_PER_TRAF_VERT,
            lo / FLOATS_PER_TRAF_VERT
        )
    }

    private fun pushVert(
        dst: FloatArray,
        offset: Int,
        x: Float, y: Float, z: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float,
        a: Float, mode: Float, fade: Float
    ): Int {
        var o = offset
        dst[o++] = x; dst[o++] = y; dst[o++] = z
        dst[o++] = u; dst[o++] = v
        dst[o++] = r; dst[o++] = g; dst[o++] = b
        dst[o++] = a; dst[o++] = mode; dst[o++] = fade
        return o
    }

    private fun emitQuadRaw(
        dst: FloatArray,
        offset: Int,
        x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
        r: Float, g: Float, b: Float,
        a: Float, mode: Float, fade: Float
    ): Int {
        var o = offset
        o = pushVert(dst, o, x0, y0, z0, u0, v0, r, g, b, a, mode, fade)
        o = pushVert(dst, o, x1, y1, z1, u1, v1, r, g, b, a, mode, fade)
        o = pushVert(dst, o, x2, y2, z2, u2, v2, r, g, b, a, mode, fade)
        o = pushVert(dst, o, x0, y0, z0, u0, v0, r, g, b, a, mode, fade)
        o = pushVert(dst, o, x2, y2, z2, u2, v2, r, g, b, a, mode, fade)
        o = pushVert(dst, o, x3, y3, z3, u3, v3, r, g, b, a, mode, fade)
        return o
    }

    private fun emitFlatQuad(
        dst: FloatArray,
        offset: Int,
        x0: Float, z0: Float,
        x1: Float, z1: Float,
        rx: Float, rz: Float,
        halfW: Float,
        y: Float,
        r: Float, g: Float, b: Float,
        alpha: Float,
        mode: Float,
        fade: Float
    ): Int = emitQuadRaw(
        dst, offset,
        x0 - rx * halfW, y, z0 - rz * halfW, -1f, 0f,
        x0 + rx * halfW, y, z0 + rz * halfW,  1f, 0f,
        x1 + rx * halfW, y, z1 + rz * halfW,  1f, 1f,
        x1 - rx * halfW, y, z1 - rz * halfW, -1f, 1f,
        r, g, b, alpha, mode, fade
    )

    private fun emitTaperedBox(
        dst: FloatArray,
        offset: Int,
        cx: Float, cz: Float,
        fx: Float, fz: Float,
        rx: Float, rz: Float,
        bRear: Float, bFront: Float, bHalfW: Float, y0: Float,
        tRear: Float, tFront: Float, tHalfW: Float, y1: Float,
        topR: Float, topG: Float, topB: Float,
        frontR: Float, frontG: Float, frontB: Float,
        rearR: Float, rearG: Float, rearB: Float,
        sideR: Float, sideG: Float, sideB: Float,
        alpha: Float, mode: Float, fade: Float
    ): Int {
        // Bottom 4 corners (RL, RR, FR, FL)
        val brlx = cx + fx * bRear  - rx * bHalfW; val brlz = cz + fz * bRear  - rz * bHalfW
        val brrx = cx + fx * bRear  + rx * bHalfW; val brrz = cz + fz * bRear  + rz * bHalfW
        val bfrx = cx + fx * bFront + rx * bHalfW; val bfrz = cz + fz * bFront + rz * bHalfW
        val bflx = cx + fx * bFront - rx * bHalfW; val bflz = cz + fz * bFront - rz * bHalfW
        // Top 4 corners (RL, RR, FR, FL)
        val trlx = cx + fx * tRear  - rx * tHalfW; val trlz = cz + fz * tRear  - rz * tHalfW
        val trrx = cx + fx * tRear  + rx * tHalfW; val trrz = cz + fz * tRear  + rz * tHalfW
        val tfrx = cx + fx * tFront + rx * tHalfW; val tfrz = cz + fz * tFront + rz * tHalfW
        val tflx = cx + fx * tFront - rx * tHalfW; val tflz = cz + fz * tFront - rz * tHalfW

        var o = offset
        // Top face
        o = emitQuadRaw(dst, o, trlx, y1, trlz, -1f, 0f, trrx, y1, trrz, 1f, 0f, tfrx, y1, tfrz, 1f, 1f, tflx, y1, tflz, -1f, 1f, topR, topG, topB, alpha, mode, fade)
        // Front face (bonnet / windshield)
        o = emitQuadRaw(dst, o, bflx, y0, bflz, -1f, 0f, bfrx, y0, bfrz, 1f, 0f, tfrx, y1, tfrz, 1f, 1f, tflx, y1, tflz, -1f, 1f, frontR, frontG, frontB, alpha, mode, fade)
        // Rear face (boot / rear window)
        o = emitQuadRaw(dst, o, brrx, y0, brrz, -1f, 0f, brlx, y0, brlz, 1f, 0f, trlx, y1, trlz, 1f, 1f, trrx, y1, trrz, -1f, 1f, rearR, rearG, rearB, alpha, mode, fade)
        // Right side
        o = emitQuadRaw(dst, o, brrx, y0, brrz, -1f, 0f, bfrx, y0, bfrz, 1f, 0f, tfrx, y1, tfrz, 1f, 1f, trrx, y1, trrz, -1f, 1f, sideR, sideG, sideB, alpha, mode, fade)
        // Left side
        o = emitQuadRaw(dst, o, bflx, y0, bflz, -1f, 0f, brlx, y0, brlz, 1f, 0f, trlx, y1, trlz, 1f, 1f, tflx, y1, tflz, -1f, 1f, sideR * 0.90f, sideG * 0.90f, sideB * 0.90f, alpha, mode, fade)
        return o
    }

    private fun bindTrafficAttribs() {
        val stride = FLOATS_PER_TRAF_VERT * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, stride, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 20)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, stride, 32)
        GLES30.glEnableVertexAttribArray(4)
        GLES30.glVertexAttribPointer(4, 1, GLES30.GL_FLOAT, false, stride, 36)
        GLES30.glEnableVertexAttribArray(5)
        GLES30.glVertexAttribPointer(5, 1, GLES30.GL_FLOAT, false, stride, 40)
    }

    private fun unbindTrafficAttribs() {
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDisableVertexAttribArray(3)
        GLES30.glDisableVertexAttribArray(4)
        GLES30.glDisableVertexAttribArray(5)
    }

    private fun packPoints(
        timeSec: Float,
        mainGreen: Boolean,
        crossGreen: Boolean,
        palette: FloatArray
    ) {
        val coolR = palette[3]; val coolG = palette[4]; val coolB = palette[5]
        val warmR = palette[6]; val warmG = palette[7]; val warmB = palette[8]
        val redR = palette[9]; val redG = palette[10]; val redB = palette[11]

        var o = 0
        for (sp in mesh.pointSprites) {
            pointArray[o++] = sp.x
            pointArray[o++] = sp.y
            pointArray[o++] = sp.z
            when {
                sp.kind < 0.5f -> {
                    pointArray[o++] = sp.size
                    pointArray[o++] = (1.0f * 0.58f + warmR * 0.42f) * 0.84f
                    pointArray[o++] = (0.70f * 0.58f + warmG * 0.42f) * 0.84f
                    pointArray[o++] = (0.34f * 0.58f + warmB * 0.42f) * 0.84f
                }
                sp.kind < 1.5f -> {
                    pointArray[o++] = sp.size
                    pointArray[o++] = (0.72f * 0.58f + coolR * 0.42f) * 0.78f
                    pointArray[o++] = (0.90f * 0.58f + coolG * 0.42f) * 0.78f
                    pointArray[o++] = (1.0f * 0.58f + coolB * 0.42f) * 0.78f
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
                    pointArray[o++] = (0.95f * 0.65f + redR * 0.35f) * blink * 1.12f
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

        // Smooth movement-only audio reactivity for traffic speed (no harsh brightness pulsing)
        val instantActivity = (bass * 0.50f + mid * 0.22f + beat * 0.35f).coerceIn(0f, 1.8f)
        val lerpRate = if (instantActivity > smoothedEnergy) dt * 3.5f else dt * 1.4f
        smoothedEnergy += (instantActivity - smoothedEnergy) * lerpRate.coerceIn(0f, 1f)
        val speedScale = (1.0f + smoothedEnergy * 0.65f).coerceIn(1.0f, 2.0f)
        val simDt = (dt * speedScale).coerceAtMost(0.08f)

        // 21s signal cycle with 2.5s all-red clearance windows so cross-box traffic clears cleanly
        signalTimer = (signalTimer + dt) % 21.0f
        val mainGreen = signalTimer < 9.5f
        val crossGreen = signalTimer >= 12.0f && signalTimer < 18.5f

        GLES30.glViewport(0, 0, viewW, viewH)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 1) Composite baked city layers
        GLES30.glDepthMask(false)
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

        // 2) Single shared building-only depth pre-pass for exact 3D occlusion of cars, lights & beacons
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDepthMask(true)
        GLES30.glColorMask(false, false, false, false)
        GLES30.glUseProgram(depthProg)
        GLES30.glUniformMatrix4fv(depthViewProjLoc, 1, false, viewProjMat, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, CityMesh.STRIDE_BYTES, 0)
        for (r in mesh.ranges) {
            if (r.count <= 0 || r.mat == CityMesh.MAT_GROUND) continue
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, r.offset, r.count)
        }
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glColorMask(true, true, true, true)

        // Update traffic & pack shadow / solid body / additive light buffers
        val (shadowVerts, bodyVerts, lightVerts) = updateCarsAndPack(simDt, mainGreen, crossGreen)

        if (shadowVerts > 0 && bodyVerts > 0) {
            GLES30.glUseProgram(trafficBodyProg)
            GLES30.glUniformMatrix4fv(trafBodyViewProjLoc, 1, false, viewProjMat, 0)
            GLES30.glUniform3f(trafBodyCamPosLoc, CAM_EYE_X, CAM_EYE_Y, CAM_EYE_Z)
            GLES30.glUniform3fv(trafBodyPaletteLoc, 4, palette, 0)
            GLES30.glUniform1f(trafBodyBassLoc, bass)

            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

            // 3A) Contact shadows (no depth write so chassis/light passes draw cleanly above)
            shadowBuf.position(0)
            shadowBuf.put(shadowArray, 0, shadowVerts * FLOATS_PER_TRAF_VERT)
            shadowBuf.position(0)
            GLES30.glDepthMask(false)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, shadowVbo)
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, shadowVerts * FLOATS_PER_TRAF_VERT * 4, shadowBuf)
            bindTrafficAttribs()
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, shadowVerts)
            unbindTrafficAttribs()

            // 3B) Solid 3D car chassis & sloped cabins (depth write on for crisp car-vs-car & streak occlusion)
            bodyBuf.position(0)
            bodyBuf.put(bodyArray, 0, bodyVerts * FLOATS_PER_TRAF_VERT)
            bodyBuf.position(0)
            GLES30.glDepthMask(true)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, bodyVbo)
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, bodyVerts * FLOATS_PER_TRAF_VERT * 4, bodyBuf)
            bindTrafficAttribs()
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, bodyVerts)
            unbindTrafficAttribs()
        }

        // 3C) Additive headlights, flared wet low-beams, razor-thin crimson taillight streaks & wet rear wash
        if (lightVerts > 0) {
            lightBuf.position(0)
            lightBuf.put(lightArray, 0, lightVerts * FLOATS_PER_TRAF_VERT)
            lightBuf.position(0)

            GLES30.glDepthMask(false)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            GLES30.glUseProgram(trafficLightProg)
            GLES30.glUniformMatrix4fv(trafLightViewProjLoc, 1, false, viewProjMat, 0)
            GLES30.glUniform3f(trafLightCamPosLoc, CAM_EYE_X, CAM_EYE_Y, CAM_EYE_Z)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, cityMetaTex)
            GLES30.glUniform1i(trafLightMetaLoc, 0)
            GLES30.glUniform2f(trafLightResLoc, viewW.toFloat(), viewH.toFloat())
            GLES30.glUniform3fv(trafLightPaletteLoc, 4, palette, 0)

            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, lightVbo)
            GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, lightVerts * FLOATS_PER_TRAF_VERT * 4, lightBuf)
            bindTrafficAttribs()
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, lightVerts)
            unbindTrafficAttribs()
        }

        // 4) Additive point-sprite streetlights, traffic signals & blinking aviation beacons (reuses same depth buffer)
        if (mesh.pointSprites.isNotEmpty()) {
            packPoints(timeSec, mainGreen, crossGreen, palette)
            pointBuf.position(0)
            pointBuf.put(pointArray)
            pointBuf.position(0)

            GLES30.glDepthMask(false)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)
            GLES30.glUseProgram(pointProg)
            GLES30.glUniformMatrix4fv(ptViewProjLoc, 1, false, viewProjMat, 0)
            GLES30.glUniform1f(ptScaleLoc, (min(viewW, viewH) / 1080f).coerceIn(0.65f, 2.1f))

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
