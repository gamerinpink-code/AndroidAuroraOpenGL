package com.aom.auroravisualiser.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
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
        private const val FIREFLY_COUNT = 165
        private const val FIREFLY_TRAIL_STEPS = 8
        private const val TOTAL_FIREFLY_POINTS = FIREFLY_COUNT * FIREFLY_TRAIL_STEPS
        // Attributes per vertex: x, y, size, alpha, colorMix
        private const val FLOATS_PER_FIREFLY_VERTEX = 5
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
        val depth = 0.45f + Random.nextFloat() * 1.05f // Foreground pops larger & faster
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

    @Volatile var activePresetIndex = 0
    @Volatile var activePaletteIndex = 0

    private var width = 1920f
    private var height = 1080f
    private var lastFrameNs = System.nanoTime()
    private var phase = 0f
    private var trailSampleAccum = 0f
    private var smoothedTempoEnergy = 0.25f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)

        Presets.ALL.forEachIndexed { idx, preset ->
            programs[idx] = ShaderCompiler.buildProgram(Presets.VERTEX_SHADER, preset.fragmentShader)
        }

        fireflyParticleProgram = ShaderCompiler.buildProgram(
            Presets.FIREFLY_VERTEX_SHADER,
            Presets.FIREFLY_FRAGMENT_SHADER
        )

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

        phase += dt * (0.95f + smoothedTempoEnergy * 1.25f)
        if (phase > 6283.185f) {
            phase -= 6283.185f
        }

        val presetIdx = activePresetIndex.coerceIn(0, programs.lastIndex)
        val program = programs[presetIdx]
        if (program == 0) return

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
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
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uWaveform"), 0)

        fftByteBuf.position(0)
        fftByteBuf.put(audioEngine.fftBuffer)
        fftByteBuf.position(0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fftTextureId)
        GLES30.glTexSubImage2D(
            GLES30.GL_TEXTURE_2D, 0, 0, 0, 256, 1,
            GLES30.GL_RED, GLES30.GL_UNSIGNED_BYTE, fftByteBuf
        )
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uFft"), 1)

        val palette = Presets.PALETTES[activePaletteIndex.coerceIn(0, Presets.PALETTES.lastIndex)].colors
        GLES30.glUniform2f(GLES30.glGetUniformLocation(program, "uResolution"), width, height)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uPhase"), phase)
        val flowLoc = GLES30.glGetUniformLocation(program, "uFlowTime")
        if (flowLoc >= 0) GLES30.glUniform1f(flowLoc, flowTime)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBass"), bass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uMid"), mid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uHigh"), high)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBeat"), beat)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(program, "uPalette"), 4, palette, 0)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quadVertices)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)

        if (presetIdx == FIREFLY_PRESET_INDEX && fireflyParticleProgram != 0 && fireflyVboId != 0) {
            renderFireflyParticles(dt, bass, mid, high, beat, palette)
        }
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

        // Subtle, tactile bass camera shake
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

            // Energetic swirl & beat-triggered burst so it feels alive, not a screensaver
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
