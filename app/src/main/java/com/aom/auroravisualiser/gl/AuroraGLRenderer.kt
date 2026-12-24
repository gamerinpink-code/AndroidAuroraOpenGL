package com.aom.auroravisualiser.gl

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

class AuroraGLRenderer(private val audioEngine: AudioEngine) : GLSurfaceView.Renderer {

    companion object {
        private const val FIREFLY_PRESET_INDEX = 3
        private const val STARDUST_PRESET_INDEX = 4
        private const val FIREFLY_COUNT = 165
        private const val FIREFLY_TRAIL_STEPS = 8
        private const val TOTAL_FIREFLY_POINTS = FIREFLY_COUNT * FIREFLY_TRAIL_STEPS
        // Attributes per vertex: x, y, size, alpha, colorMix
        private const val FLOATS_PER_FIREFLY_VERTEX = 5
        private const val MAX_SHOCK_RINGS = 4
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

    // Reusable 3D camera matrices (zero per-frame heap allocations!)
    private val viewMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val viewProjMatrix = FloatArray(16)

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
    private val programs = IntArray(Presets.ALL.size)
    private var fireflyParticleProgram = 0
    private var fireflyVboId = 0

    // Native 3D Starship GLES 3.0 programs & mesh (Stardust Warp preset)
    private val starshipMesh = StarshipMesh()
    private var starshipProgram = 0
    private var warpTrailProgram = 0
    private var beaconProgram = 0

    @Volatile var activePresetIndex = 0
    @Volatile var activePaletteIndex = 0

    private var width = 1920f
    private var height = 1080f
    private var lastFrameNs = System.nanoTime()
    private var phase = 0f
    private var trailSampleAccum = 0f
    private var smoothedTempoEnergy = 0.25f

    // Calm, damped dynamics dedicated to Stardust Warp (cruise speed + gentle inertia)
    private var shipPhase = 0f
    private var shipFlowTime = 0f
    private var shipBass = 0f
    private var shipMid = 0f
    private var shipHigh = 0f
    private var shipBeat = 0f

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

        Presets.ALL.forEachIndexed { idx, preset ->
            programs[idx] = ShaderCompiler.buildProgram(Presets.VERTEX_SHADER, preset.fragmentShader)
        }

        fireflyParticleProgram = ShaderCompiler.buildProgram(
            Presets.FIREFLY_VERTEX_SHADER,
            Presets.FIREFLY_FRAGMENT_SHADER
        )

        starshipProgram = ShaderCompiler.buildProgram(
            Presets.STARSHIP_VERTEX_SHADER,
            Presets.STARSHIP_FRAGMENT_SHADER
        )
        warpTrailProgram = ShaderCompiler.buildProgram(
            Presets.WARP_TRAIL_VERTEX_SHADER,
            Presets.WARP_TRAIL_FRAGMENT_SHADER
        )
        beaconProgram = ShaderCompiler.buildProgram(
            Presets.BEACON_VERTEX_SHADER,
            Presets.BEACON_FRAGMENT_SHADER
        )
        starshipMesh.init()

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
        GLES30.glViewport(0, 0, w, h)
        width = w.toFloat()
        height = h.toFloat()
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastFrameNs = now

        audioEngine.pollIfNeeded()
        val bass = audioEngine.bass
        val mid = audioEngine.mid
        val high = audioEngine.high
        val beat = audioEngine.beat
        val flowTime = audioEngine.flowTime

        val instantActivity = (bass * 0.45f + mid * 0.30f + high * 0.25f + beat * 0.55f).coerceIn(0f, 2.0f)
        val tempoLerp = if (instantActivity > smoothedTempoEnergy) dt * 2.8f else dt * 1.05f
        smoothedTempoEnergy += (instantActivity - smoothedTempoEnergy) * tempoLerp.coerceIn(0f, 1f)

        phase += dt * (0.90f + smoothedTempoEnergy.coerceAtMost(1.45f) * 0.85f)
        if (phase > 6283.185f) {
            phase -= 6283.185f
        }

        val shipAttack = (dt * 3.2f).coerceIn(0f, 1f)
        val shipDecay = (dt * 1.6f).coerceIn(0f, 1f)
        shipBass += (bass - shipBass) * if (bass > shipBass) shipAttack else shipDecay
        shipMid += (mid - shipMid) * if (mid > shipMid) shipAttack else shipDecay
        shipHigh += (high - shipHigh) * if (high > shipHigh) shipAttack else shipDecay
        shipBeat += (beat - shipBeat) * if (beat > shipBeat) (dt * 4.5f).coerceIn(0f, 1f) else (dt * 2.1f).coerceIn(0f, 1f)

        shipPhase += dt * (0.42f + (shipBass * 0.25f + shipMid * 0.15f + shipBeat * 0.18f).coerceAtMost(0.42f))
        if (shipPhase > 6283.185f) {
            shipPhase -= 6283.185f
        }
        shipFlowTime += dt * (0.34f + (shipBass * 0.34f + shipBeat * 0.28f + shipMid * 0.14f).coerceAtMost(0.48f))
        if (shipFlowTime > 6283.185f) {
            shipFlowTime -= 6283.185f
        }

        val presetIdx = activePresetIndex.coerceIn(0, programs.lastIndex)
        val program = programs[presetIdx]
        if (program == 0) return

        // Always re-enable depth write before clearing color + depth buffers
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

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
            if (beat > 0.48f && (beat - prevRawBeat) > 0.12f && timeSinceLastRingSec >= 0.30f) {
                shockRingAge[nextShockRingIdx] = 0f
                shockRingAmp[nextShockRingIdx] = beat.coerceIn(0.55f, 1.0f)
                nextShockRingIdx = (nextShockRingIdx + 1) % MAX_SHOCK_RINGS
                timeSinceLastRingSec = 0f
            }
            val ringRate = 0.42f + shipBass.coerceAtMost(1.4f) * 0.15f
            for (i in 0 until MAX_SHOCK_RINGS) {
                val base = i * 4
                val age = shockRingAge[i]
                if (age < 1.0f) {
                    val nextAge = age + dt * ringRate
                    shockRingAge[i] = nextAge
                    if (nextAge < 1.0f) {
                        val fadeIn = (nextAge / 0.06f).coerceIn(0f, 1f)
                        val smoothIn = fadeIn * fadeIn * (3f - 2f * fadeIn)
                        val fadeOut = (1f - nextAge).pow(1.45f)
                        shockRingData[base] = 0.018f + nextAge.pow(0.78f) * 1.18f
                        shockRingData[base + 1] = shockRingAmp[i] * smoothIn * fadeOut
                        shockRingData[base + 2] = 0.022f + nextAge * 0.072f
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
        var fovScale = 1.64f

        if (isStardust) {
            val camT = shipPhase * 0.19f
            val shakeMag = (shipBass * shipBass * 0.005f + shipBeat * 0.005f).coerceAtMost(0.012f)
            val shakeX = sin(shipPhase * 22.0f) * shakeMag
            val shakeY = cos(shipPhase * 27.0f) * shakeMag * 0.8f

            camPosX = 0.42f + sin(camT) * 0.22f + shakeX
            camPosY = 1.24f + cos(camT * 0.78f) * 0.12f + shakeY
            camPosZ = -5.50f + sin(camT * 0.55f) * 0.14f

            val targetX = 0.00f
            val targetY = 0.02f
            val targetZ = -0.05f

            val fx = targetX - camPosX
            val fy = targetY - camPosY
            val fz = targetZ - camPosZ
            val fLen = sqrt(fx * fx + fy * fy + fz * fz).coerceAtLeast(1e-5f)
            fwdX = fx / fLen; fwdY = fy / fLen; fwdZ = fz / fLen

            // right0 = normalize(cross(fwd, worldUp(0,1,0))) = normalize((-fwdZ, 0, fwdX))
            val r0xRaw = -fwdZ
            val r0zRaw = fwdX
            val r0Len = sqrt(r0xRaw * r0xRaw + r0zRaw * r0zRaw).coerceAtLeast(1e-5f)
            val r0x = r0xRaw / r0Len
            val r0y = 0f
            val r0z = r0zRaw / r0Len

            // up0 = cross(right0, fwd)
            val u0x = r0y * fwdZ - r0z * fwdY
            val u0y = r0z * fwdX - r0x * fwdZ
            val u0z = r0x * fwdY - r0y * fwdX

            val roll = 0.045f + sin(camT * 0.85f) * 0.028f
            val cr = cos(roll)
            val sr = sin(roll)
            rightX = r0x * cr + u0x * sr
            rightY = r0y * cr + u0y * sr
            rightZ = r0z * cr + u0z * sr
            upX = -r0x * sr + u0x * cr
            upY = -r0y * sr + u0y * cr
            upZ = -r0z * sr + u0z * cr

            fovScale = (1.66f - shipBeat * 0.03f - shipBass * 0.02f).coerceIn(1.45f, 1.85f)
            val fovYDeg = Math.toDegrees(2.0 * atan((0.5 / fovScale).toDouble())).toFloat()
            val aspect = (width / height.coerceAtLeast(1f)).coerceAtLeast(0.5f)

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
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(program)

        waveformByteBuf.position(0)
        waveformByteBuf.put(audioEngine.waveformBuffer)
        waveformByteBuf.position(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, waveformTextureId)
        GLES30.glTexSubImage2D(
            GLES30.GL_TEXTURE_2D, 0, 0, 0, 256, 1,
            GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, waveformByteBuf
        )
        val waveLoc = GLES30.glGetUniformLocation(program, "uWaveform")
        if (waveLoc >= 0) GLES30.glUniform1i(waveLoc, 0)

        fftByteBuf.position(0)
        fftByteBuf.put(audioEngine.fftBuffer)
        fftByteBuf.position(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fftTextureId)
        GLES30.glTexSubImage2D(
            GLES30.GL_TEXTURE_2D, 0, 0, 0, 256, 1,
            GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, fftByteBuf
        )
        val fftLoc = GLES30.glGetUniformLocation(program, "uFft")
        if (fftLoc >= 0) GLES30.glUniform1i(fftLoc, 1)

        val renderPhase = if (isStardust) shipPhase else phase
        val renderFlowTime = if (isStardust) shipFlowTime else flowTime
        val renderBass = if (isStardust) shipBass else bass
        val renderMid = if (isStardust) shipMid else mid
        val renderHigh = if (isStardust) shipHigh else high
        val renderBeat = if (isStardust) shipBeat else beat

        val palette = Presets.PALETTES[activePaletteIndex.coerceIn(0, Presets.PALETTES.lastIndex)].colors
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uResolution"), width, height)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uPhase"), renderPhase)
        val flowLoc = GLES30.glGetUniformLocation(program, "uFlowTime")
        if (flowLoc >= 0) GLES30.glUniform1f(flowLoc, renderFlowTime)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBass"), renderBass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uMid"), renderMid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uHigh"), renderHigh)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBeat"), renderBeat)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(program, "uPalette"), 4, palette, 0)

        if (isStardust) {
            GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uCamRight"), rightX, rightY, rightZ)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uCamUp"), upX, upY, upZ)
            GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uCamFwd"), fwdX, fwdY, fwdZ)
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uFovScale"), fovScale)
            val ringLoc = GLES30.glGetUniformLocation(program, "uShockRings")
            if (ringLoc >= 0) {
                GLES30.glUniform4fv(ringLoc, MAX_SHOCK_RINGS, shockRingData, 0)
            }
        }

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quadVertices)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)

        // 2. Preset-specific native 3D / particle foreground passes
        if (presetIdx == FIREFLY_PRESET_INDEX && fireflyParticleProgram != 0 && fireflyVboId != 0) {
            renderFireflyParticles(dt, bass, mid, high, beat, palette)
        } else if (isStardust && starshipProgram != 0 && warpTrailProgram != 0 && beaconProgram != 0) {
            renderStardustShip(
                camPosX, camPosY, camPosZ,
                rightX, rightY, rightZ,
                upX, upY, upZ,
                shipPhase, shipFlowTime, shipBass, shipMid, shipHigh, shipBeat, palette
            )
        }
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
        // Pass A: Opaque 3D Starship hull (depth write + backface culling!)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthFunc(GLES30.GL_LEQUAL)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glFrontFace(GLES30.GL_CCW)
        GLES30.glDisable(GLES30.GL_BLEND)

        GLES30.glUseProgram(starshipProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(starshipProgram, "uViewProj"), 1, false, viewProjMatrix, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(starshipProgram, "uCamPos"), camPosX, camPosY, camPosZ)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(starshipProgram, "uPhase"), shipPhase)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(starshipProgram, "uFlowTime"), flowTime)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(starshipProgram, "uBass"), bass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(starshipProgram, "uMid"), mid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(starshipProgram, "uHigh"), high)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(starshipProgram, "uBeat"), beat)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(starshipProgram, "uPalette"), 4, palette, 0)
        starshipMesh.drawHull()

        // Pass B: Additive 3D camera-facing warp trail ribbons & impulse plumes (hardware depth occluded!)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE)

        GLES30.glUseProgram(warpTrailProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(warpTrailProgram, "uViewProj"), 1, false, viewProjMatrix, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(warpTrailProgram, "uCamPos"), camPosX, camPosY, camPosZ)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(warpTrailProgram, "uPhase"), shipPhase)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(warpTrailProgram, "uFlowTime"), flowTime)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(warpTrailProgram, "uBass"), bass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(warpTrailProgram, "uBeat"), beat)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(warpTrailProgram, "uPalette"), 4, palette, 0)
        starshipMesh.drawTrails()

        // Pass C: Additive depth-occluded navigation beacons, strobes & nozzle core flares
        GLES30.glUseProgram(beaconProgram)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(beaconProgram, "uViewProj"), 1, false, viewProjMatrix, 0)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(beaconProgram, "uCamRight"), rightX, rightY, rightZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(beaconProgram, "uCamUp"), upX, upY, upZ)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(beaconProgram, "uPhase"), shipPhase)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(beaconProgram, "uBass"), bass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(beaconProgram, "uBeat"), beat)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(beaconProgram, "uPalette"), 4, palette, 0)
        starshipMesh.drawBeacons()

        // Restore clean defaults for subsequent frames & preset switches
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
        val aspect = (width / height.coerceAtLeast(1f)).coerceAtLeast(0.5f)
        val resolutionScale = (height / 1080f).coerceIn(0.6f, 2.2f)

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
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(fireflyParticleProgram, "uPalette"), 4, palette, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(fireflyParticleProgram, "uBeat"), beat)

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
}
