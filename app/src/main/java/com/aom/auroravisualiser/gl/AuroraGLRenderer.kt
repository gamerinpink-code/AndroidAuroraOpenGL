package com.aom.auroravisualiser.gl

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.aom.auroravisualiser.audio.AudioEngine
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.*
import kotlin.random.Random

class AuroraGLRenderer(private val context: Context, private val audioEngine: AudioEngine) : GLSurfaceView.Renderer {

    companion object {
        private const val FIREFLY_PRESET_INDEX = 3
        private const val STARDUST_PRESET_INDEX = 4
        private const val NEON_CITY_PRESET_INDEX = Presets.NEON_CITY_PRESET_INDEX
        private const val FIREFLY_COUNT = 165
        private const val FIREFLY_TRAIL_STEPS = 8
        private const val TOTAL_FIREFLY_POINTS = FIREFLY_COUNT * FIREFLY_TRAIL_STEPS
        // Attributes per vertex: x, y, size, alpha, colorMix
        private const val FLOATS_PER_FIREFLY_VERTEX = 5
        private const val MAX_SHOCK_RINGS = 2
        // TV GPUs were being asked to shade every physical 4K pixel for each frame.
        // Keep the scene render target to 720p and upscale once; Android HUD stays native resolution.
        private const val MAX_RENDER_WIDTH = 1280
        private const val MAX_RENDER_HEIGHT = 720
        private const val PRESENT_VERTEX_SHADER = """#version 300 es
            layout(location = 0) in vec2 aPos;
            out vec2 vUv;
            void main() {
                vUv = aPos * 0.5 + 0.5;
                gl_Position = vec4(aPos, 0.0, 1.0);
            }
        """
        private const val PRESENT_FRAGMENT_SHADER = """#version 300 es
            precision mediump float;
            in vec2 vUv;
            uniform sampler2D uScene;
            out vec4 fragColor;
            void main() { fragColor = texture(uScene, vUv); }
        """
    }

    private val quadVertices: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        .apply { position(0) }

    private val fireflyVertexArray = FloatArray(TOTAL_FIREFLY_POINTS * FLOATS_PER_FIREFLY_VERTEX)
    private val fireflyVertexBuffer: FloatBuffer = ByteBuffer
        .allocateDirect(fireflyVertexArray.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    // Reusable 3D camera & ship model matrices (zero per-frame heap allocations!)
    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val viewProjMatrix = FloatArray(16)
    private val shipModelMatrix = FloatArray(16)
    private val headRotMatrix = FloatArray(16)

    private class FireflyParticle(
        var x: Float = 0f,
        var y: Float = 0f,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var phase: Float = 0f,
        var blinkSpeed: Float = 1f,
        var baseSize: Float = 18f,
        var depth: Float = 1f,
        var colorMix: Float = 0f,
        var freqBand: Int = 0,
        val trailX: FloatArray = FloatArray(FIREFLY_TRAIL_STEPS),
        val trailY: FloatArray = FloatArray(FIREFLY_TRAIL_STEPS)
    )

    private val fireflies = Array(FIREFLY_COUNT) { idx ->
        val x = Random.nextFloat() * 1.8f - 0.9f
        val y = Random.nextFloat() * 1.8f - 0.9f
        val angle = Random.nextFloat() * PI.toFloat() * 2f
        val depth = 0.45f + Random.nextFloat() * 1.05f
        val speed = (0.10f + Random.nextFloat() * 0.16f) * depth
        FireflyParticle(
            x = x,
            y = y,
            vx = cos(angle) * speed,
            vy = sin(angle) * speed,
            phase = Random.nextFloat() * PI.toFloat() * 2f,
            blinkSpeed = 1.6f + Random.nextFloat() * 2.6f,
            baseSize = (18f + Random.nextFloat() * 26f) * depth,
            depth = depth,
            colorMix = Random.nextFloat(),
            freqBand = (idx * 240) / FIREFLY_COUNT
        ).apply {
            for (t in 0 until FIREFLY_TRAIL_STEPS) {
                trailX[t] = x
                trailY[t] = y
            }
        }
    }

    private val waveformByteBuf: ByteBuffer = ByteBuffer.allocateDirect(256)
    private val fftByteBuf: ByteBuffer = ByteBuffer.allocateDirect(256)
    private var waveformTextureId = 0
    private var fftTextureId = 0
    private class ProgramUniforms(program: Int) {
        val uWaveform = GLES30.glGetUniformLocation(program, "uWaveform")
        val uFft = GLES30.glGetUniformLocation(program, "uFft")
        val uResolution = GLES30.glGetUniformLocation(program, "uResolution")
        val uPhase = GLES30.glGetUniformLocation(program, "uPhase")
        val uFlowTime = GLES30.glGetUniformLocation(program, "uFlowTime")
        val uStarFlowPhase = GLES30.glGetUniformLocation(program, "uStarFlowPhase")
        val uBass = GLES30.glGetUniformLocation(program, "uBass")
        val uMid = GLES30.glGetUniformLocation(program, "uMid")
        val uHigh = GLES30.glGetUniformLocation(program, "uHigh")
        val uBeat = GLES30.glGetUniformLocation(program, "uBeat")
        val uPalette = GLES30.glGetUniformLocation(program, "uPalette")
        val uCamRight = GLES30.glGetUniformLocation(program, "uCamRight")
        val uCamUp = GLES30.glGetUniformLocation(program, "uCamUp")
        val uCamFwd = GLES30.glGetUniformLocation(program, "uCamFwd")
        val uWarpRight = GLES30.glGetUniformLocation(program, "uWarpRight")
        val uWarpUp = GLES30.glGetUniformLocation(program, "uWarpUp")
        val uWarpFwd = GLES30.glGetUniformLocation(program, "uWarpFwd")
        val uFovScale = GLES30.glGetUniformLocation(program, "uFovScale")
        val uShockRings = GLES30.glGetUniformLocation(program, "uShockRings")
    }

    private val programs = IntArray(Presets.ALL.size)
    private val programUniforms = arrayOfNulls<ProgramUniforms>(Presets.ALL.size)
    private var fireflyParticleProgram = 0
    private var fireflyPaletteLoc = -1
    private var fireflyBeatLoc = -1
    private var fireflyVboId = 0

    // Native 3D Starship GLES 3.0 programs & mesh (Stardust Warp preset)
    private val starshipMesh = StarshipMesh()
    private val nx01Model = Nx01Model(context)
    private val discoveryModel = DiscoveryModel(context)
    private val shipRenderMatrix = FloatArray(16)
    // Native 3D baked Neon City renderer (Neon City preset v29)
    private val neonCityRenderer = NeonCityRenderer()

    fun setStarship(index: Int) {
        starshipIndex = index.coerceIn(0, StarshipMesh.SHIP_COUNT - 1)
    }

    fun cycleStarship(): Int {
        starshipIndex = (starshipIndex + 1) % StarshipMesh.SHIP_COUNT
        return starshipIndex
    }

    fun getStarshipIndex(): Int = starshipIndex
    private var starshipProgram = 0
    @Volatile private var starshipIndex = StarshipMesh.SHIP_VOYAGER
    private val shipShuffleBag = mutableListOf<Int>()
    private var lastShuffledShip = StarshipMesh.SHIP_VOYAGER
    private var starshipDecalTex = 0
    private var shipTypeLoc = -1
    private var shipDecalAtlasLoc = -1
    private var trailShipTypeLoc = -1
    private var beaconShipTypeLoc = -1
    private var pendingShipIndex: Int? = null
    private var warpPhase = 0f // 0 = idle, >0 = warping out (0..1), <0 = warping in (-1..0)
    private var warpStreakBoost = 0f
    private var sporeTransitionActive = false

    fun requestShipChange(index: Int) {
        val target = index.coerceIn(0, StarshipMesh.SHIP_COUNT - 1)
        if (target == starshipIndex && warpPhase == 0f) return
        pendingShipIndex = target
        sporeTransitionActive = (starshipIndex == StarshipMesh.SHIP_DISCOVERY || target == StarshipMesh.SHIP_DISCOVERY)
        if (warpPhase >= 0f) {
            warpPhase = 0.001f
        }
    }

    fun cycleStarshipWithWarp(): Int {
        // Never replace a ship target while its warp/spore transition is in flight.
        // Track metadata can arrive in quick succession and used to overwrite the
        // pending target, producing apparent back-and-forth ship repeats.
        if (pendingShipIndex != null || warpPhase != 0f) {
            return pendingShipIndex ?: starshipIndex
        }

        if (shipShuffleBag.isEmpty()) {
            // Shuffle the other ships only. The current vessel cannot reappear
            // immediately at a bag boundary, even after a long random sequence.
            shipShuffleBag.addAll((0 until StarshipMesh.SHIP_COUNT).filter { it != starshipIndex })
            shipShuffleBag.shuffle()
        }
        val next = shipShuffleBag.removeAt(0)
        lastShuffledShip = next
        requestShipChange(next)
        return next
    }
    private var shipViewProjLoc = -1
    private var shipModelLoc = -1
    private var shipNacelleCSLoc = -1
    private var shipCamPosLoc = -1
    private var shipSinPhase15Loc = -1
    private var shipFlowTimeLoc = -1
    private var shipBassLoc = -1
    private var shipMidLoc = -1
    private var shipHighLoc = -1
    private var shipBeatLoc = -1
    private var shipPaletteLoc = -1

    private var warpTrailProgram = 0
    private var trailViewProjLoc = -1
    private var trailModelLoc = -1
    private var trailNacelleCSLoc = -1
    private var trailTurnCurveLoc = -1
    private var trailCamPosLoc = -1
    private var trailSinPhase15Loc = -1
    private var trailFlowTimeLoc = -1
    private var trailBassLoc = -1
    private var trailBeatLoc = -1
    private var trailPaletteLoc = -1

    private var beaconProgram = 0
    private var beaconViewProjLoc = -1
    private var beaconModelLoc = -1
    private var beaconNacelleCSLoc = -1
    private var beaconCamRightLoc = -1
    private var beaconCamUpLoc = -1
    private var beaconPhaseLoc = -1
    private var beaconSinPhase15Loc = -1
    private var beaconBassLoc = -1
    private var beaconBeatLoc = -1
    private var beaconPaletteLoc = -1

    @Volatile var activePresetIndex = 0
    @Volatile var activePaletteIndex = 0

    private var width = 1920f
    private var height = 1080f
    private var surfaceWidth = 1920
    private var surfaceHeight = 1080
    private var renderWidth = 1280
    private var renderHeight = 720
    private var offscreenFramebuffer = 0
    private var offscreenColorTexture = 0
    private var offscreenDepthBuffer = 0
    private var offscreenReady = false
    private var presentationProgram = 0
    private var presentationTextureLoc = -1
    private var firstFrameReadySent = false
    @Volatile var onFirstFrameReady: (() -> Unit)? = null
    private var lastFrameNs = System.nanoTime()
    private var phase = 0f
    private var trailSampleAccum = 0f
    private var smoothedTempoEnergy = 0.25f
    private var tempoSpeed = 1f
    private var globalFlowTime = 0f

    // Dynamic, high-speed flight state dedicated to Stardust Warp (Voyager helm + variable nacelles)
    private var shipPhase = 0f
    private var shipFlowTime = 0f
    private var starFlowPhase = 0f
    private var shipBass = 0f
    private var shipMid = 0f
    private var shipHigh = 0f
    private var shipBeat = 0f
    private var nacelleAngleRad = 0.46f // ~26 deg baseline Intrepid warp angle
    private var turnCurveX = 0f
    private var turnCurveY = 0f

    // Discrete beat-synced subspace shockwave rings for Stardust Warp (zero per-frame allocs)
    private val shockRingAge = FloatArray(MAX_SHOCK_RINGS) { 99f }
    private val shockRingAmp = FloatArray(MAX_SHOCK_RINGS) { 0f }
    private val shockRingData = FloatArray(MAX_SHOCK_RINGS * 4)
    private var nextShockRingIdx = 0
    private var prevRawBeat = 0f
    private var timeSinceLastRingSec = 10f
    private var wasStardust = false

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        offscreenFramebuffer = 0
        offscreenColorTexture = 0
        offscreenDepthBuffer = 0
        offscreenReady = false
        firstFrameReadySent = false
        presentationProgram = ShaderCompiler.buildProgram(PRESENT_VERTEX_SHADER, PRESENT_FRAGMENT_SHADER)
        presentationTextureLoc = if (presentationProgram != 0) GLES30.glGetUniformLocation(presentationProgram, "uScene") else -1

        Presets.ALL.forEachIndexed { idx, preset ->
            val prog = ShaderCompiler.buildProgram(Presets.VERTEX_SHADER, preset.fragmentShader)
            programs[idx] = prog
            programUniforms[idx] = if (prog != 0) ProgramUniforms(prog) else null
        }

        fireflyParticleProgram = ShaderCompiler.buildProgram(
            Presets.FIREFLY_VERTEX_SHADER,
            Presets.FIREFLY_FRAGMENT_SHADER
        )
        if (fireflyParticleProgram != 0) {
            fireflyPaletteLoc = GLES30.glGetUniformLocation(fireflyParticleProgram, "uPalette")
            fireflyBeatLoc = GLES30.glGetUniformLocation(fireflyParticleProgram, "uBeat")
        } else {
            fireflyPaletteLoc = -1
            fireflyBeatLoc = -1
        }

        starshipProgram = ShaderCompiler.buildProgram(
            Presets.STARSHIP_VERTEX_SHADER,
            Presets.STARSHIP_FRAGMENT_SHADER
        )
        if (starshipProgram != 0) {
            shipViewProjLoc = GLES30.glGetUniformLocation(starshipProgram, "uViewProj")
            shipModelLoc = GLES30.glGetUniformLocation(starshipProgram, "uModel")
            shipNacelleCSLoc = GLES30.glGetUniformLocation(starshipProgram, "uNacelleCS")
            shipCamPosLoc = GLES30.glGetUniformLocation(starshipProgram, "uCamPos")
            shipSinPhase15Loc = GLES30.glGetUniformLocation(starshipProgram, "uSinPhase15")
            shipFlowTimeLoc = GLES30.glGetUniformLocation(starshipProgram, "uFlowTime")
            shipBassLoc = GLES30.glGetUniformLocation(starshipProgram, "uBass")
            shipMidLoc = GLES30.glGetUniformLocation(starshipProgram, "uMid")
            shipHighLoc = GLES30.glGetUniformLocation(starshipProgram, "uHigh")
            shipBeatLoc = GLES30.glGetUniformLocation(starshipProgram, "uBeat")
            shipPaletteLoc = GLES30.glGetUniformLocation(starshipProgram, "uPalette")
            shipTypeLoc = GLES30.glGetUniformLocation(starshipProgram, "uShipType")
            shipDecalAtlasLoc = GLES30.glGetUniformLocation(starshipProgram, "uDecalAtlas")
        } else {
            shipViewProjLoc = -1; shipModelLoc = -1; shipNacelleCSLoc = -1; shipCamPosLoc = -1
            shipSinPhase15Loc = -1; shipFlowTimeLoc = -1; shipBassLoc = -1; shipMidLoc = -1
            shipHighLoc = -1; shipBeatLoc = -1; shipPaletteLoc = -1
        }

        warpTrailProgram = ShaderCompiler.buildProgram(
            Presets.WARP_TRAIL_VERTEX_SHADER,
            Presets.WARP_TRAIL_FRAGMENT_SHADER
        )
        if (warpTrailProgram != 0) {
            trailViewProjLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uViewProj")
            trailModelLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uModel")
            trailNacelleCSLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uNacelleCS")
            trailShipTypeLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uShipType")
            trailTurnCurveLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uTurnCurve")
            trailCamPosLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uCamPos")
            trailSinPhase15Loc = GLES30.glGetUniformLocation(warpTrailProgram, "uSinPhase15")
            trailFlowTimeLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uFlowTime")
            trailBassLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uBass")
            trailBeatLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uBeat")
            trailPaletteLoc = GLES30.glGetUniformLocation(warpTrailProgram, "uPalette")
        } else {
            trailViewProjLoc = -1; trailModelLoc = -1; trailNacelleCSLoc = -1; trailTurnCurveLoc = -1
            trailCamPosLoc = -1; trailSinPhase15Loc = -1; trailFlowTimeLoc = -1; trailBassLoc = -1
            trailBeatLoc = -1; trailPaletteLoc = -1
        }

        beaconProgram = ShaderCompiler.buildProgram(
            Presets.BEACON_VERTEX_SHADER,
            Presets.BEACON_FRAGMENT_SHADER
        )
        if (beaconProgram != 0) {
            beaconViewProjLoc = GLES30.glGetUniformLocation(beaconProgram, "uViewProj")
            beaconModelLoc = GLES30.glGetUniformLocation(beaconProgram, "uModel")
            beaconNacelleCSLoc = GLES30.glGetUniformLocation(beaconProgram, "uNacelleCS")
            beaconShipTypeLoc = GLES30.glGetUniformLocation(beaconProgram, "uShipType")
            beaconCamRightLoc = GLES30.glGetUniformLocation(beaconProgram, "uCamRight")
            beaconCamUpLoc = GLES30.glGetUniformLocation(beaconProgram, "uCamUp")
            beaconPhaseLoc = GLES30.glGetUniformLocation(beaconProgram, "uPhase")
            beaconSinPhase15Loc = GLES30.glGetUniformLocation(beaconProgram, "uSinPhase15")
            beaconBassLoc = GLES30.glGetUniformLocation(beaconProgram, "uBass")
            beaconBeatLoc = GLES30.glGetUniformLocation(beaconProgram, "uBeat")
            beaconPaletteLoc = GLES30.glGetUniformLocation(beaconProgram, "uPalette")
        } else {
            beaconViewProjLoc = -1; beaconModelLoc = -1; beaconNacelleCSLoc = -1
            beaconCamRightLoc = -1; beaconCamUpLoc = -1; beaconPhaseLoc = -1; beaconSinPhase15Loc = -1
            beaconBassLoc = -1; beaconBeatLoc = -1; beaconPaletteLoc = -1
        }
        starshipMesh.init()
        nx01Model.init()
        discoveryModel.init()
        starshipDecalTex = runCatching { StarshipDecalAtlas.createAtlasTexture() }.getOrElse { buildDecalAtlasTexture() }
        neonCityRenderer.init()

        val vboIds = IntArray(1)
        GLES30.glGenBuffers(1, vboIds, 0)
        fireflyVboId = vboIds[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fireflyVboId)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            fireflyVertexArray.size * 4,
            null,
            GLES30.GL_DYNAMIC_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)

        val texIds = IntArray(2)
        GLES30.glGenTextures(2, texIds, 0)
        waveformTextureId = texIds[0]
        fftTextureId = texIds[1]

        init1DTexture(waveformTextureId, waveformByteBuf)
        init1DTexture(fftTextureId, fftByteBuf)
    }

    private fun init1DTexture(texId: Int, buffer: ByteBuffer) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_R8, 256, 1, 0,
            GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, buffer
        )
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        surfaceWidth = w.coerceAtLeast(1)
        surfaceHeight = h.coerceAtLeast(1)
        configureOffscreenTarget()
    }

    private fun configureOffscreenTarget() {
        offscreenReady = false
        if (offscreenFramebuffer != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(offscreenFramebuffer), 0)
        if (offscreenColorTexture != 0) GLES30.glDeleteTextures(1, intArrayOf(offscreenColorTexture), 0)
        if (offscreenDepthBuffer != 0) GLES30.glDeleteRenderbuffers(1, intArrayOf(offscreenDepthBuffer), 0)
        offscreenFramebuffer = 0
        offscreenColorTexture = 0
        offscreenDepthBuffer = 0

        val scale = minOf(
            1f,
            MAX_RENDER_WIDTH.toFloat() / surfaceWidth.toFloat(),
            MAX_RENDER_HEIGHT.toFloat() / surfaceHeight.toFloat()
        )
        renderWidth = (surfaceWidth * scale).toInt().coerceAtLeast(1)
        renderHeight = (surfaceHeight * scale).toInt().coerceAtLeast(1)
        width = renderWidth.toFloat()
        height = renderHeight.toFloat()

        if ((renderWidth < surfaceWidth || renderHeight < surfaceHeight) && presentationProgram != 0) {
            val textures = IntArray(1)
            GLES30.glGenTextures(1, textures, 0)
            offscreenColorTexture = textures[0]
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, offscreenColorTexture)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA,
                renderWidth, renderHeight, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null
            )

            val renderbuffers = IntArray(1)
            GLES30.glGenRenderbuffers(1, renderbuffers, 0)
            offscreenDepthBuffer = renderbuffers[0]
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, offscreenDepthBuffer)
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT16, renderWidth, renderHeight)

            val framebuffers = IntArray(1)
            GLES30.glGenFramebuffers(1, framebuffers, 0)
            offscreenFramebuffer = framebuffers[0]
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, offscreenFramebuffer)
            GLES30.glFramebufferTexture2D(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_2D, offscreenColorTexture, 0
            )
            GLES30.glFramebufferRenderbuffer(
                GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
                GLES30.GL_RENDERBUFFER, offscreenDepthBuffer
            )
            offscreenReady = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

            if (!offscreenReady) {
                GLES30.glDeleteFramebuffers(1, intArrayOf(offscreenFramebuffer), 0)
                GLES30.glDeleteTextures(1, intArrayOf(offscreenColorTexture), 0)
                GLES30.glDeleteRenderbuffers(1, intArrayOf(offscreenDepthBuffer), 0)
                offscreenFramebuffer = 0
                offscreenColorTexture = 0
                offscreenDepthBuffer = 0
                renderWidth = surfaceWidth
                renderHeight = surfaceHeight
                width = renderWidth.toFloat()
                height = renderHeight.toFloat()
            }
        }

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
    }

    private fun presentFrame() {
        if (offscreenReady && presentationProgram != 0 && offscreenColorTexture != 0) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
            GLES30.glDisable(GLES30.GL_DEPTH_TEST)
            GLES30.glDisable(GLES30.GL_CULL_FACE)
            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glDepthMask(true)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            GLES30.glUseProgram(presentationProgram)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, offscreenColorTexture)
            if (presentationTextureLoc >= 0) GLES30.glUniform1i(presentationTextureLoc, 0)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quadVertices)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
            GLES30.glDisableVertexAttribArray(0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        }

        if (!firstFrameReadySent) {
            firstFrameReadySent = true
            onFirstFrameReady?.invoke()
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        if (offscreenReady) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, offscreenFramebuffer)
            GLES30.glViewport(0, 0, renderWidth, renderHeight)
        } else {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        }
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glDepthMask(true)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        audioEngine.pollIfNeeded()
        val bass = audioEngine.bass
        val mid = audioEngine.mid
        val high = audioEngine.high
        val beat = audioEngine.beat
        val flowTime = globalFlowTime

        val instantActivity = (bass * 0.45f + mid * 0.30f + high * 0.25f + beat * 0.55f).coerceIn(0f, 2.0f)
        val tempoLerp = if (instantActivity > smoothedTempoEnergy) dt * 2.8f else dt * 1.05f
        smoothedTempoEnergy += (instantActivity - smoothedTempoEnergy) * tempoLerp.coerceIn(0f, 1f)

        val targetTempoSpeed = if (audioEngine.tempoConfidence >= 0.25f) {
            (0.72f + (audioEngine.tempoBpm - 60f) / 125f).coerceIn(0.72f, 1.78f)
        } else {
            1f
        }
        val tempoSpeedLerp = if (targetTempoSpeed > tempoSpeed) dt * 1.8f else dt * 0.85f
        tempoSpeed += (targetTempoSpeed - tempoSpeed) * tempoSpeedLerp.coerceIn(0f, 1f)
        val tempoDt = dt * tempoSpeed
        globalFlowTime += tempoDt
        if (globalFlowTime > 6283.1853f) globalFlowTime -= 6283.1853f

        phase += tempoDt * (0.90f + smoothedTempoEnergy.coerceAtMost(1.45f) * 0.85f)
        if (phase > 6283.185f) {
            phase -= 6283.185f
        }

        val shipAttack = (dt * 8.5f).coerceIn(0f, 1f)
        val shipDecay = (dt * 2.2f).coerceIn(0f, 1f)
        shipBass += (bass - shipBass) * if (bass > shipBass) shipAttack else shipDecay
        shipMid += (mid - shipMid) * if (mid > shipMid) (dt * 5.2f).coerceIn(0f, 1f) else (dt * 1.9f).coerceIn(0f, 1f)
        shipHigh += (high - shipHigh) * if (high > shipHigh) (dt * 7.0f).coerceIn(0f, 1f) else (dt * 2.8f).coerceIn(0f, 1f)
        shipBeat += (beat - shipBeat) * if (beat > shipBeat) (dt * 8.0f).coerceIn(0f, 1f) else (dt * 1.65f).coerceIn(0f, 1f)

        shipPhase += tempoDt * (0.85f + (shipBass * 0.42f + shipMid * 0.24f + shipBeat * 0.30f).coerceAtMost(0.75f))
        if (shipPhase > 6283.185f) {
            shipPhase -= 6283.185f
        }
        // ~3x faster exhilarating warp speed at cruise, surging hard on bass & beat drops!
        val flowStep = tempoDt * (1.08f + (shipBass * 1.12f + shipBeat * 1.18f + shipMid * 0.48f + shipHigh * 0.16f).coerceAtMost(2.10f))
        shipFlowTime += flowStep
        if (pendingShipIndex != null || warpPhase != 0f) {
            val dtWarp = dt.coerceIn(0f, 0.05f)
            val discoveryJump = sporeTransitionActive &&
                (starshipIndex == StarshipMesh.SHIP_DISCOVERY || pendingShipIndex == StarshipMesh.SHIP_DISCOVERY)
            if (warpPhase > 0f) {
                warpPhase += dtWarp * if (discoveryJump) 0.72f else 1.15f
                warpStreakBoost = (warpStreakBoost + dtWarp * 4.5f).coerceAtMost(3.5f)
                if (warpPhase >= 1f) {
                    starshipIndex = pendingShipIndex ?: ((starshipIndex + 1) % StarshipMesh.SHIP_COUNT)
                    pendingShipIndex = null
                    warpPhase = -1f
                }
            } else if (warpPhase < 0f) {
                warpPhase += dtWarp * if (discoveryJump) 0.84f else 1.35f
                warpStreakBoost = (warpStreakBoost - dtWarp * 2.8f).coerceAtLeast(0f)
                if (warpPhase >= 0f) {
                    warpPhase = 0f
                    warpStreakBoost = 0f
                    sporeTransitionActive = false
                }
            }
        } else {
            warpStreakBoost = (warpStreakBoost - dt * 2.2f).coerceAtLeast(0f)
        }
        if (shipFlowTime > 6283.1853f) {
            shipFlowTime -= 6283.1853f
        }
        // Keep the starfield phase continuous. Wrapping at 1.0 caused the
        // exact same star catalogue to replay every few seconds, which made
        // forward travel visibly snap back to its starting pattern.
        // The shader uses fract() for its coordinates, so a monotonic phase
        // gives effectively endless travel without recycling a short loop.
        starFlowPhase += flowStep * 0.48f
        // Variable-geometry pylons smoothly sweep higher (~24 deg cruise -> ~39 deg full warp boost!)
        val targetNacAngle = (0.42f + shipBass * 0.19f + shipBeat * 0.20f + shipMid * 0.07f).coerceIn(0.40f, 0.78f)
        nacelleAngleRad += (targetNacAngle - nacelleAngleRad) * (dt * 3.2f).coerceIn(0f, 1f)

        val presetIdx = activePresetIndex.coerceIn(0, programs.lastIndex)
        if (presetIdx == NEON_CITY_PRESET_INDEX) {
            val palette = Presets.PALETTES[activePaletteIndex.coerceIn(0, Presets.PALETTES.lastIndex)].colors
            neonCityRenderer.draw(
                viewW = width.toInt().coerceAtLeast(1),
                viewH = height.toInt().coerceAtLeast(1),
                dt = tempoDt,
                timeSec = flowTime,
                bass = bass,
                mid = mid,
                high = high,
                beat = beat,
                palette = palette
            )
            presentFrame()
            return
        }
        val program = programs[presetIdx]
        if (program == 0) {
            presentFrame()
            return
        }

        // Establish the background-pass state. The color/depth buffers were cleared at frame start.
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)

        // Compute Stardust Warp hero chase camera once so background starfield & 3D mesh align 1:1
        val isStardust = (presetIdx == STARDUST_PRESET_INDEX)
        if (isStardust != wasStardust) {
            for (i in 0 until MAX_SHOCK_RINGS) {
                shockRingAge[i] = 99f
                shockRingAmp[i] = 0f
            }
            timeSinceLastRingSec = 10f
            wasStardust = isStardust
        }
        timeSinceLastRingSec += dt
        if (isStardust) {
            if (beat > 0.36f && (beat - prevRawBeat) > 0.12f && timeSinceLastRingSec >= 0.95f) {
                shockRingAge[nextShockRingIdx] = 0f
                shockRingAmp[nextShockRingIdx] = beat.coerceIn(0.35f, 0.95f)
                nextShockRingIdx = (nextShockRingIdx + 1) % MAX_SHOCK_RINGS
                timeSinceLastRingSec = 0f
            }
            val ringRate = 0.36f + shipBass.coerceAtMost(1.4f) * 0.12f
            for (i in 0 until MAX_SHOCK_RINGS) {
                val base = i * 4
                val age = shockRingAge[i]
                if (age < 1.0f) {
                    val nextAge = age + dt * ringRate
                    shockRingAge[i] = nextAge
                    if (nextAge < 1.0f) {
                        val fadeIn = (nextAge / 0.14f).coerceIn(0f, 1f)
                        val smoothIn = fadeIn * fadeIn * (3f - 2f * fadeIn)
                        val fadeOut = (1f - nextAge).pow(2.0f)
                        shockRingData[base] = 0.03f + nextAge.pow(0.82f) * 0.78f
                        shockRingData[base + 1] = shockRingAmp[i] * smoothIn * fadeOut
                        shockRingData[base + 2] = 0.048f + nextAge * 0.115f
                        shockRingData[base + 3] = nextAge
                    } else {
                        shockRingData[base] = -1f
                        shockRingData[base + 1] = 0f
                        shockRingData[base + 2] = 0.03f
                        shockRingData[base + 3] = 1f
                    }
                } else {
                    shockRingData[base] = -1f
                    shockRingData[base + 1] = 0f
                    shockRingData[base + 2] = 0.03f
                    shockRingData[base + 3] = 1f
                }
            }
        }
        prevRawBeat = beat
        var camPosX = 0f; var camPosY = 0f; var camPosZ = -4f
        var rightX = 1f; var rightY = 0f; var rightZ = 0f
        var upX = 0f; var upY = 1f; var upZ = 0f
        var fwdX = 0f; var fwdY = 0f; var fwdZ = 1f
        var warpRightX = 1f; var warpRightY = 0f; var warpRightZ = 0f
        var warpUpX = 0f; var warpUpY = 1f; var warpUpZ = 0f
        var warpFwdX = 0f; var warpFwdY = 0f; var warpFwdZ = 1f
        var fovScale = 1.54f

        if (isStardust) {
            val t = shipPhase * 0.48f
            val eps = 0.05f

            // Mostly steady forward flight. Small heading corrections prevent a
            // fixed-screen look, but avoid the continuous sweeping turn that made
            // every ship appear to circle and hold a permanent bank.
            val discoverySporeLock = sporeTransitionActive && (starshipIndex == StarshipMesh.SHIP_DISCOVERY || pendingShipIndex == StarshipMesh.SHIP_DISCOVERY)
            val shipYaw = 0.075f * sin(t * 0.115f) + 0.028f * sin(t * 0.21f + 1.1f)
            val shipPitch = 0.035f * sin(t * 0.095f + 0.5f) + 0.014f * cos(t * 0.17f)
            val nextYaw = 0.075f * sin((t + eps) * 0.115f) + 0.028f * sin((t + eps) * 0.21f + 1.1f)
            val nextPitch = 0.035f * sin((t + eps) * 0.095f + 0.5f) + 0.014f * cos((t + eps) * 0.17f)
            val yawRate = (nextYaw - shipYaw) / eps
            val pitchRate = (nextPitch - shipPitch) / eps

            // Only a restrained, brief bank on genuine heading changes. The ship
            // spends most of its time level instead of leaning continuously.
            val shipRoll = (-yawRate * 0.48f).coerceIn(-0.055f, 0.055f)

            // Smooth curved plasma wake trailing behind the ship's turn rate
            val targetCurveX = (-yawRate * 4.4f).coerceIn(-1.15f, 1.15f)
            val targetCurveY = (pitchRate * 4.0f).coerceIn(-0.75f, 0.75f)
            turnCurveX += (targetCurveX - turnCurveX) * (dt * 4.0f).coerceIn(0f, 1f)
            turnCurveY += (targetCurveY - turnCurveY) * (dt * 4.0f).coerceIn(0f, 1f)

            // Build ship heading matrix (without roll) for orbiting chase camera framing
            Matrix.setIdentityM(headRotMatrix, 0)
            Matrix.rotateM(headRotMatrix, 0, Math.toDegrees(shipYaw.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.rotateM(headRotMatrix, 0, Math.toDegrees((-shipPitch).toDouble()).toFloat(), 1f, 0f, 0f)

            // Build full banked ship model matrix (surge slightly forward on bass/beat drops)
            val surgeZ = (shipBass * 0.14f + shipBeat * 0.12f).coerceAtMost(0.32f)
            Matrix.setIdentityM(shipModelMatrix, 0)
            Matrix.rotateM(shipModelMatrix, 0, Math.toDegrees(shipYaw.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.rotateM(shipModelMatrix, 0, Math.toDegrees((-shipPitch).toDouble()).toFloat(), 1f, 0f, 0f)
            Matrix.rotateM(shipModelMatrix, 0, Math.toDegrees(shipRoll.toDouble()).toFloat(), 0f, 0f, 1f)
            // Subtle translation along ship's own heading on warp surge
            val sfx = shipModelMatrix[8]; val sfy = shipModelMatrix[9]; val sfz = shipModelMatrix[10]
            shipModelMatrix[12] = sfx * surgeZ
            shipModelMatrix[13] = sfy * surgeZ
            shipModelMatrix[14] = sfz * surgeZ
            if (warpPhase != 0f && starshipIndex != StarshipMesh.SHIP_DISCOVERY) {
                val progress = if (warpPhase > 0f) warpPhase.coerceIn(0f, 1f) else (1f + warpPhase).coerceIn(0f, 1f)
                val warpScaleZ = if (warpPhase > 0f) {
                    1f + progress * progress * 14.0f
                } else {
                    12.0f * (1f - progress).let { it * it } + 1f
                }
                val warpScaleXY = if (warpPhase > 0f) {
                    (1f - progress * 0.92f).coerceAtLeast(0.04f)
                } else {
                    (0.08f + progress * 0.92f).coerceIn(0.08f, 1f)
                }
                val dashZ = if (warpPhase > 0f) {
                    progress * progress * 26.0f
                } else {
                    -(1f - progress).let { it * it } * 22.0f
                }
                val warpMat = FloatArray(16)
                android.opengl.Matrix.setIdentityM(warpMat, 0)
                android.opengl.Matrix.scaleM(warpMat, 0, warpScaleXY, warpScaleXY, warpScaleZ)
                val tmp = FloatArray(16)
                android.opengl.Matrix.multiplyMM(tmp, 0, shipModelMatrix, 0, warpMat, 0)
                System.arraycopy(tmp, 0, shipModelMatrix, 0, 16)
                shipModelMatrix[12] += sfx * dashZ
                shipModelMatrix[13] += sfy * dashZ
                shipModelMatrix[14] += sfz * dashZ
            }

            // Extract true ship basis vectors directly from OpenGL column-major matrix
            warpRightX = shipModelMatrix[0]; warpRightY = shipModelMatrix[1]; warpRightZ = shipModelMatrix[2]
            warpUpX = shipModelMatrix[4]; warpUpY = shipModelMatrix[5]; warpUpZ = shipModelMatrix[6]
            warpFwdX = sfx; warpFwdY = sfy; warpFwdZ = sfz

            // The aft chase is the permanent default. A slow, restrained
            // cinematic pass occasionally lifts to a genuine overhead angle,
            // then returns to the chase position. It never makes a full orbit.
            val isDiscoveryView = starshipIndex == StarshipMesh.SHIP_DISCOVERY
            val chaseAz = 0.035f * sin(t * 0.105f) + 0.018f * sin(t * 0.23f + 0.7f)
            val chaseEl = 0.105f + 0.035f * sin(t * 0.12f + 0.5f)
            val orbitCycle = t % 72.0f
            val orbitStart = 48.0f
            val orbitDuration = 20.0f
            val orbitProgress = ((orbitCycle - orbitStart) / orbitDuration).coerceIn(0f, 1f)
            val orbitActive = orbitCycle >= orbitStart && orbitCycle < orbitStart + orbitDuration
            val orbitBlend = if (orbitActive) {
                orbitProgress * orbitProgress * (3f - 2f * orbitProgress)
            } else 0f
            // A shallow side-to-side sweep, with elevation always above 0.65 rad
            // at the cinematic midpoint so the ship is clearly seen from above.
            val overheadArc = sin(orbitProgress * Math.PI.toFloat())
            val orbitAz = overheadArc * 0.72f
            val orbitEl = 0.72f + 0.07f * overheadArc
            val camAz = chaseAz + orbitAz * orbitBlend
            val camEl = chaseEl + (orbitEl - chaseEl) * orbitBlend
            val baseCamDist = StarshipMesh.FLEET[starshipIndex.coerceIn(0, StarshipMesh.SHIP_COUNT - 1)].camDist
            val camDist = (baseCamDist * if (isDiscoveryView) 0.88f else 0.94f) - 0.18f * sin(t * 0.13f) - shipBeat * 0.10f

            val ox = sin(camAz) * cos(camEl) * camDist
            val oy = sin(camEl) * camDist
            val oz = -cos(camAz) * cos(camEl) * camDist

            val shakeMag = (shipBass * shipBass * 0.008f + shipBeat * 0.008f).coerceAtMost(0.018f)
            val shakeX = sin(shipPhase * 22.0f) * shakeMag
            val shakeY = cos(shipPhase * 27.0f) * shakeMag * 0.8f

            // Rotate aft offset by ship heading (without full ship roll so banking clearly pops!)
            camPosX = headRotMatrix[0] * ox + headRotMatrix[4] * oy + headRotMatrix[8] * oz + shakeX
            camPosY = headRotMatrix[1] * ox + headRotMatrix[5] * oy + headRotMatrix[9] * oz + shakeY
            camPosZ = headRotMatrix[2] * ox + headRotMatrix[6] * oy + headRotMatrix[10] * oz

            // Lead aim smoothly across frame so Voyager weaves dynamically instead of staying dead-center
            val lx = -0.82f * sin(t * 0.22f) - sin(camAz) * 0.20f
            val ly = -0.22f * sin(t * 0.17f + 0.9f) + 0.08f
            val lz = 0.38f
            val targetX = headRotMatrix[0] * lx + headRotMatrix[4] * ly + headRotMatrix[8] * lz
            val targetY = headRotMatrix[1] * lx + headRotMatrix[5] * ly + headRotMatrix[9] * lz
            val targetZ = headRotMatrix[2] * lx + headRotMatrix[6] * ly + headRotMatrix[10] * lz

            val fx = targetX - camPosX
            val fy = targetY - camPosY
            val fz = targetZ - camPosZ
            val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
            fwdX = fx / fLen; fwdY = fy / fLen; fwdZ = fz / fLen

            val r0xRaw = -fwdZ
            val r0zRaw = fwdX
            val r0Len = sqrt(r0xRaw * r0xRaw + r0zRaw * r0zRaw).coerceAtLeast(1e-5f)
            val r0x = r0xRaw / r0Len
            val r0y = 0f
            val r0z = r0zRaw / r0Len

            val u0x = r0y * fwdZ - r0z * fwdY
            val u0y = r0z * fwdX - r0x * fwdZ
            val u0z = r0x * fwdY - r0y * fwdX

            // Follow only ~20% of ship roll so you dramatically see Voyager lean into curves
            val camRoll = shipRoll * 0.20f
            val cr = cos(camRoll)
            val sr = sin(camRoll)
            rightX = r0x * cr + u0x * sr
            rightY = r0y * cr + u0y * sr
            rightZ = r0z * cr + u0z * sr
            upX = -r0x * sr + u0x * cr
            upY = -r0y * sr + u0y * cr
            upZ = -r0z * sr + u0z * cr

            val baseFovScale = (1.54f - shipBeat * 0.055f - shipBass * 0.035f).coerceIn(1.36f, 1.72f)
            val baseFovYDeg = Math.toDegrees(2.0 * atan((0.5 / baseFovScale).toDouble())).toFloat()
            val aspect = (width / height.coerceAtLeast(1f)).coerceAtLeast(0.35f)
            val fovYDeg = if (aspect < 1.0f) {
                // Portrait FOV guard: widen vertical FOV so starship nacelles stay inside narrow screens
                val tanHalfV = tan(Math.toRadians((baseFovYDeg * 0.5).toDouble())) * (1.0f / aspect).coerceAtMost(2.0f)
                Math.toDegrees(2.0 * atan(tanHalfV)).toFloat().coerceIn(baseFovYDeg, 74f)
            } else {
                baseFovYDeg
            }
            // Keep background starfield shader perspective matched 1:1 with 3D mesh projection
            fovScale = (0.5 / tan(Math.toRadians((fovYDeg * 0.5).toDouble()))).toFloat()

            Matrix.setLookAtM(
                viewMatrix, 0,
                camPosX, camPosY, camPosZ,
                targetX, targetY, targetZ,
                upX, upY, upZ
            )
            Matrix.perspectiveM(projMatrix, 0, fovYDeg, aspect, 0.1f, 80.0f)
            Matrix.multiplyMM(viewProjMatrix, 0, projMatrix, 0, viewMatrix, 0)
        }

        // 1. Fullscreen background shader pass (no depth writes!)
        val u = programUniforms[presetIdx] ?: run {
            presentFrame()
            return
        }
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(program)

        if (u.uWaveform >= 0) {
            waveformByteBuf.position(0)
            waveformByteBuf.put(audioEngine.waveformBuffer)
            waveformByteBuf.position(0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, waveformTextureId)
            GLES30.glTexSubImage2D(
                GLES30.GL_TEXTURE_2D, 0, 0, 0, 256, 1,
                GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, waveformByteBuf
            )
            GLES30.glUniform1i(u.uWaveform, 0)
        }

        if (u.uFft >= 0) {
            fftByteBuf.position(0)
            fftByteBuf.put(audioEngine.fftBuffer)
            fftByteBuf.position(0)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fftTextureId)
            GLES30.glTexSubImage2D(
                GLES30.GL_TEXTURE_2D, 0, 0, 0, 256, 1,
                GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, fftByteBuf
            )
            GLES30.glUniform1i(u.uFft, 1)
        }

        val renderPhase = if (isStardust) shipPhase else phase
        val renderFlowTime = if (isStardust) shipFlowTime else flowTime
        val renderBass = if (isStardust) shipBass else bass
        val renderMid = if (isStardust) shipMid else mid
        val renderHigh = if (isStardust) shipHigh else high
        val renderBeat = if (isStardust) shipBeat else beat

        val palette = Presets.PALETTES[activePaletteIndex.coerceIn(0, Presets.PALETTES.lastIndex)].colors
        if (u.uResolution >= 0) GLES30.glUniform2f(u.uResolution, width, height)
        if (u.uPhase >= 0) GLES30.glUniform1f(u.uPhase, renderPhase)
        if (u.uFlowTime >= 0) GLES30.glUniform1f(u.uFlowTime, renderFlowTime)
        if (u.uBass >= 0) GLES30.glUniform1f(u.uBass, renderBass)
        if (u.uMid >= 0) GLES30.glUniform1f(u.uMid, renderMid)
        if (u.uHigh >= 0) GLES30.glUniform1f(u.uHigh, renderHigh)
        if (u.uBeat >= 0) GLES30.glUniform1f(u.uBeat, renderBeat)
        if (u.uPalette >= 0) GLES30.glUniform3fv(u.uPalette, 4, palette, 0)

        if (isStardust) {
            if (u.uCamRight >= 0) GLES30.glUniform3f(u.uCamRight, rightX, rightY, rightZ)
            if (u.uCamUp >= 0) GLES30.glUniform3f(u.uCamUp, upX, upY, upZ)
            if (u.uCamFwd >= 0) GLES30.glUniform3f(u.uCamFwd, fwdX, fwdY, fwdZ)
            if (u.uWarpRight >= 0) GLES30.glUniform3f(u.uWarpRight, warpRightX, warpRightY, warpRightZ)
            if (u.uWarpUp >= 0) GLES30.glUniform3f(u.uWarpUp, warpUpX, warpUpY, warpUpZ)
            if (u.uWarpFwd >= 0) GLES30.glUniform3f(u.uWarpFwd, warpFwdX, warpFwdY, warpFwdZ)
            if (u.uFovScale >= 0) GLES30.glUniform1f(u.uFovScale, fovScale)
            if (u.uStarFlowPhase >= 0) GLES30.glUniform1f(u.uStarFlowPhase, starFlowPhase)
            if (u.uShockRings >= 0) GLES30.glUniform4fv(u.uShockRings, MAX_SHOCK_RINGS, shockRingData, 0)
        }

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quadVertices)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)

        // 2. Preset-specific native 3D / particle foreground passes
        if (presetIdx == FIREFLY_PRESET_INDEX && fireflyParticleProgram != 0 && fireflyVboId != 0) {
            renderFireflyParticles(tempoDt, bass, mid, high, beat, palette)
        } else if (isStardust && starshipProgram != 0 && warpTrailProgram != 0 && beaconProgram != 0) {
            renderStardustShip(
                camPosX, camPosY, camPosZ,
                rightX, rightY, rightZ,
                upX, upY, upZ,
                shipPhase, shipFlowTime, shipBass, shipMid, shipHigh, shipBeat, palette
            )
        }
        presentFrame()
    }

    private fun renderStardustShip(
        camPosX: Float, camPosY: Float, camPosZ: Float,
        rightX: Float, rightY: Float, rightZ: Float,
        upX: Float, upY: Float, upZ: Float,
        shipPhase: Float,
        flowTime: Float,
        bass: Float, mid: Float, high: Float, beat: Float,
        palette: FloatArray
    ) {
        val nacCos = cos(nacelleAngleRad)
        val nacSin = sin(nacelleAngleRad)
        val sinPhase15 = sin(shipPhase * 1.5f)
        val effectiveBass = (bass + warpStreakBoost * 0.25f).coerceAtMost(2.5f)
        val effectiveBeat = (beat + warpStreakBoost * 0.35f).coerceAtMost(2.5f)
        val isNX01 = starshipIndex == StarshipMesh.SHIP_ENTERPRISE_NX01
        val isDiscovery = starshipIndex == StarshipMesh.SHIP_DISCOVERY

        // Keep the flight matrix untouched for the warp background. The imported
        // NX-01 asset is normalized to one unit bow-to-stern, so scale only its render matrix.
        System.arraycopy(shipModelMatrix, 0, shipRenderMatrix, 0, 16)
        if (isNX01) Matrix.scaleM(shipRenderMatrix, 0, 2.95f, 2.95f, 2.95f)
        if (isDiscovery) Matrix.scaleM(shipRenderMatrix, 0, 0.0045f, 0.0045f, 0.0045f)

        // Pass A: Opaque 3D Starship hull (depth write + backface culling!)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glFrontFace(GLES30.GL_CCW)
        GLES30.glDisable(GLES30.GL_BLEND)

        if (warpPhase <= 0.92f || isDiscovery) {
            if (isDiscovery) {
                val sporeAmount = if (warpPhase > 0f) warpPhase.coerceIn(0f, 1f) else if (warpPhase < 0f) (1f + warpPhase).coerceIn(0f, 1f) else 0f
                val easedSpin = sporeAmount * sporeAmount * (3f - 2f * sporeAmount)
                val spinDegrees = easedSpin * 720f
                // Fade the hull itself through the incoming spore cloud instead of
                // revealing it in one frame when the warp phase returns to idle.
                fun smoothFade(value: Float, edge0: Float, edge1: Float): Float {
                    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
                    return t * t * (3f - 2f * t)
                }
                val shipOpacity = when {
                    warpPhase < 0f -> smoothFade(1f + warpPhase, 0.12f, 0.88f)
                    warpPhase > 0f -> 1f - smoothFade(warpPhase, 0.08f, 0.92f)
                    else -> 1f
                }
                val needsTransparency = sporeAmount > 0.001f || shipOpacity < 0.999f
                if (needsTransparency) {
                    GLES30.glEnable(GLES30.GL_BLEND)
                    GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
                    GLES30.glDepthMask(false)
                }
                discoveryModel.draw(viewProjMatrix, shipRenderMatrix, camPosX, camPosY, camPosZ, flowTime, sporeAmount, spinDegrees, shipOpacity)
                if (needsTransparency) {
                    GLES30.glDisable(GLES30.GL_BLEND)
                    GLES30.glDepthMask(true)
                }
            } else if (isNX01) {
                // Gemini's multi-part NX-01 mesh and PBR maps are rendered by their own
                // material-aware pipeline; no Discovery geometry or legacy decals involved.
                // The imported NX-01 contains thin swept pylon surfaces with
                // mixed source winding. Back-face culling made those supports vanish
                // at some orbit angles, visually detaching the nacelles. Render this
                // multi-part asset two-sided; restore culling for the other passes.
                GLES30.glDisable(GLES30.GL_CULL_FACE)
                nx01Model.draw(
                    viewProjMatrix, shipRenderMatrix,
                    camPosX, camPosY, camPosZ,
                    flowTime, effectiveBass, effectiveBeat
                )
                GLES30.glEnable(GLES30.GL_CULL_FACE)
            } else {
                GLES30.glUseProgram(starshipProgram)
                if (shipViewProjLoc >= 0) GLES30.glUniformMatrix4fv(shipViewProjLoc, 1, false, viewProjMatrix, 0)
                if (shipModelLoc >= 0) GLES30.glUniformMatrix4fv(shipModelLoc, 1, false, shipRenderMatrix, 0)
                if (shipNacelleCSLoc >= 0) GLES30.glUniform2f(shipNacelleCSLoc, nacCos, nacSin)
                if (shipCamPosLoc >= 0) GLES30.glUniform3f(shipCamPosLoc, camPosX, camPosY, camPosZ)
                if (shipSinPhase15Loc >= 0) GLES30.glUniform1f(shipSinPhase15Loc, sinPhase15)
                if (shipFlowTimeLoc >= 0) GLES30.glUniform1f(shipFlowTimeLoc, flowTime)
                if (shipBassLoc >= 0) GLES30.glUniform1f(shipBassLoc, effectiveBass)
                if (shipMidLoc >= 0) GLES30.glUniform1f(shipMidLoc, mid)
                if (shipHighLoc >= 0) GLES30.glUniform1f(shipHighLoc, high)
                if (shipBeatLoc >= 0) GLES30.glUniform1f(shipBeatLoc, effectiveBeat)
                if (shipPaletteLoc >= 0) GLES30.glUniform3fv(shipPaletteLoc, 4, palette, 0)
                if (shipTypeLoc >= 0) GLES30.glUniform1f(shipTypeLoc, starshipIndex.toFloat())
                if (starshipDecalTex != 0 && shipDecalAtlasLoc >= 0) {
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, starshipDecalTex)
                    GLES30.glUniform1i(shipDecalAtlasLoc, 1)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                }
                starshipMesh.drawHull(starshipIndex)
            }
        }

        // Pass B: Additive 3D camera-facing curved warp trail ribbons & impulse plumes.
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)

        GLES30.glUseProgram(warpTrailProgram)
        if (trailViewProjLoc >= 0) GLES30.glUniformMatrix4fv(trailViewProjLoc, 1, false, viewProjMatrix, 0)
        if (trailModelLoc >= 0) GLES30.glUniformMatrix4fv(trailModelLoc, 1, false, shipRenderMatrix, 0)
        if (trailNacelleCSLoc >= 0) GLES30.glUniform2f(trailNacelleCSLoc, nacCos, nacSin)
        if (trailTurnCurveLoc >= 0) GLES30.glUniform2f(trailTurnCurveLoc, turnCurveX, turnCurveY)
        if (trailCamPosLoc >= 0) GLES30.glUniform3f(trailCamPosLoc, camPosX, camPosY, camPosZ)
        if (trailSinPhase15Loc >= 0) GLES30.glUniform1f(trailSinPhase15Loc, sinPhase15)
        if (trailFlowTimeLoc >= 0) GLES30.glUniform1f(trailFlowTimeLoc, flowTime)
        if (trailBassLoc >= 0) GLES30.glUniform1f(trailBassLoc, bass)
        if (trailBeatLoc >= 0) GLES30.glUniform1f(trailBeatLoc, beat)
        if (trailPaletteLoc >= 0) GLES30.glUniform3fv(trailPaletteLoc, 4, palette, 0)
        if (trailShipTypeLoc >= 0) GLES30.glUniform1f(trailShipTypeLoc, starshipIndex.toFloat())
        starshipMesh.drawTrails(starshipIndex)

        // Pass C: Additive depth-occluded navigation beacons and nozzle core flares.
        GLES30.glUseProgram(beaconProgram)
        if (beaconViewProjLoc >= 0) GLES30.glUniformMatrix4fv(beaconViewProjLoc, 1, false, viewProjMatrix, 0)
        if (beaconModelLoc >= 0) GLES30.glUniformMatrix4fv(beaconModelLoc, 1, false, shipRenderMatrix, 0)
        if (beaconNacelleCSLoc >= 0) GLES30.glUniform2f(beaconNacelleCSLoc, nacCos, nacSin)
        if (beaconCamRightLoc >= 0) GLES30.glUniform3f(beaconCamRightLoc, rightX, rightY, rightZ)
        if (beaconCamUpLoc >= 0) GLES30.glUniform3f(beaconCamUpLoc, upX, upY, upZ)
        if (beaconPhaseLoc >= 0) GLES30.glUniform1f(beaconPhaseLoc, shipPhase)
        if (beaconSinPhase15Loc >= 0) GLES30.glUniform1f(beaconSinPhase15Loc, sinPhase15)
        if (beaconBassLoc >= 0) GLES30.glUniform1f(beaconBassLoc, bass)
        if (beaconBeatLoc >= 0) GLES30.glUniform1f(beaconBeatLoc, beat)
        if (beaconPaletteLoc >= 0) GLES30.glUniform3fv(beaconPaletteLoc, 4, palette, 0)
        if (beaconShipTypeLoc >= 0) GLES30.glUniform1f(beaconShipTypeLoc, starshipIndex.toFloat())
        starshipMesh.drawBeacons(starshipIndex)

        // Restore clean defaults for subsequent frames and preset switches.
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
    }

    private fun renderFireflyParticles(
        dt: Float,
        bass: Float,
        mid: Float,
        high: Float,
        beat: Float,
        palette: FloatArray
    ) {
        val aspect = (width / height.coerceAtLeast(1f)).coerceAtLeast(0.35f)
        val resolutionScale = (min(width, height) / 1080f).coerceIn(0.6f, 2.2f)

        val shakeMag = (bass * bass * 0.008f + beat * 0.009f).coerceIn(0f, 0.018f)
        val shakeX = (sin(phase * 31.7f) * 0.65f + cos(phase * 47.3f) * 0.35f) * shakeMag / aspect
        val shakeY = (cos(phase * 37.1f) * 0.65f + sin(phase * 53.9f) * 0.35f) * shakeMag

        val trailStepInterval = (0.024f - smoothedTempoEnergy * 0.009f).coerceIn(0.010f, 0.028f)
        trailSampleAccum += dt
        val shiftTrail = trailSampleAccum >= trailStepInterval
        if (shiftTrail) trailSampleAccum = 0f

        val bpmSpeedMultiplier = 0.55f + smoothedTempoEnergy * 1.95f + beat * 0.85f

        var outIdx = 0
        for (i in 0 until FIREFLY_COUNT) {
            val f = fireflies[i]
            val bandEnergy = (audioEngine.fftBuffer[f.freqBand].toInt() and 0xFF) / 255f

            f.phase = (f.phase + dt * f.blinkSpeed * (0.85f + smoothedTempoEnergy * 1.45f)) % (PI.toFloat() * 2f)
            val swirl = sin(f.phase * 1.5f + i * 0.41f) * 1.85f + cos(phase * 0.75f + i) * 1.15f
            val angle = atan2(f.vy, f.vx) + swirl * dt * (1.2f + smoothedTempoEnergy * 2.2f)

            val targetSpeed = (0.11f + bandEnergy * 0.42f + bass * 0.22f + beat * 0.28f) * bpmSpeedMultiplier * f.depth
            val targetVx = cos(angle) * targetSpeed
            val targetVy = sin(angle) * targetSpeed
            val steerBlend = (dt * (3.5f + smoothedTempoEnergy * 3.8f)).coerceIn(0f, 1f)
            f.vx += (targetVx - f.vx) * steerBlend
            f.vy += (targetVy - f.vy) * steerBlend

            f.x += (f.vx / aspect) * dt
            f.y += f.vy * dt

            if (f.x < -0.94f) f.vx += 0.85f * dt
            if (f.x > 0.94f) f.vx -= 0.85f * dt
            if (f.y < -0.92f) f.vy += 0.85f * dt
            if (f.y > 0.92f) f.vy -= 0.85f * dt

            if (shiftTrail) {
                for (t in FIREFLY_TRAIL_STEPS - 1 downTo 1) {
                    f.trailX[t] = f.trailX[t - 1]
                    f.trailY[t] = f.trailY[t - 1]
                }
            }
            f.trailX[0] = f.x
            f.trailY[0] = f.y

            val beatFlare = beat * (0.60f + 0.55f * ((sin(i * 1.7f) + 1f) * 0.5f))
            val twinkle = 0.50f + 0.50f * ((sin(f.phase * 2.4f) + 1f) * 0.5f)
            val energyBoost = (0.70f + bandEnergy * 1.15f + high * 0.45f + beatFlare * 0.95f).coerceIn(0.35f, 2.35f)
            val headSize = f.baseSize * resolutionScale * (0.65f + bandEnergy * 0.85f + beatFlare * 0.85f)
            val headAlpha = (twinkle * energyBoost * (0.65f + f.depth * 0.35f)).coerceIn(0.28f, 1.45f)
            val dynamicMix = (f.colorMix + bandEnergy * 0.32f + beat * 0.25f) % 1f

            for (t in 0 until FIREFLY_TRAIL_STEPS) {
                val trailFrac = 1f - (t.toFloat() / FIREFLY_TRAIL_STEPS)
                val sizeScale = if (t == 0) 1.0f else (0.28f + 0.52f * trailFrac)
                val alphaScale = if (t == 0) 1.0f else (trailFrac * trailFrac * 0.52f)

                fireflyVertexArray[outIdx++] = f.trailX[t] + shakeX * f.depth
                fireflyVertexArray[outIdx++] = f.trailY[t] + shakeY * f.depth
                fireflyVertexArray[outIdx++] = headSize * sizeScale
                fireflyVertexArray[outIdx++] = headAlpha * alphaScale
                fireflyVertexArray[outIdx++] = dynamicMix
            }
        }

        fireflyVertexBuffer.position(0)
        fireflyVertexBuffer.put(fireflyVertexArray)
        fireflyVertexBuffer.position(0)

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)

        GLES30.glUseProgram(fireflyParticleProgram)
        if (fireflyPaletteLoc >= 0) GLES30.glUniform3fv(fireflyPaletteLoc, 4, palette, 0)
        if (fireflyBeatLoc >= 0) GLES30.glUniform1f(fireflyBeatLoc, beat)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fireflyVboId)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, fireflyVertexArray.size * 4, fireflyVertexBuffer)

        val strideBytes = FLOATS_PER_FIREFLY_VERTEX * 4
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, strideBytes, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, strideBytes, 2 * 4)

        GLES30.glDrawArrays(GLES30.GL_POINTS, 0, TOTAL_FIREFLY_POINTS)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun buildDecalAtlasTexture(): Int {
        val w = 256
        val h = 128
        val buf = java.nio.ByteBuffer.allocateDirect(w * h * 4).order(java.nio.ByteOrder.nativeOrder())
        val pixels = ByteArray(w * h * 4)
        for (y in 0 until h) {
            val v = y.toFloat() / h
            for (x in 0 until w) {
                val u = x.toFloat() / w
                val idx = (y * w + x) * 4
                var a = 0
                val cell = (u * 3f).toInt().coerceIn(0, 2)
                val lu = (u * 3f) - cell
                if (v > 0.35f && v < 0.72f) {
                    val stripe = ((lu * 18f).toInt() % 3 == 0)
                    if (stripe || (lu > 0.12f && lu < 0.88f && (y % 4 == 0))) {
                        a = if (cell == 1) 180 else 130
                    }
                }
                pixels[idx] = 0xE8.toByte()
                pixels[idx + 1] = 0xEE.toByte()
                pixels[idx + 2] = 0xFF.toByte()
                pixels[idx + 3] = a.toByte()
            }
        }
        buf.put(pixels).position(0)
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, w, h, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return tex
    }
}
