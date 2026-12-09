package com.aom.auroravisualiser.gl

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import com.aom.auroravisualiser.audio.AudioEngine
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class AuroraGLRenderer(private val audioEngine: AudioEngine) : GLSurfaceView.Renderer {

    private val quadVertices: FloatBuffer = ByteBuffer
        .allocateDirect(8 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
        .apply { position(0) }

    private val waveformByteBuf: ByteBuffer = ByteBuffer.allocateDirect(256)
    private val fftByteBuf: ByteBuffer = ByteBuffer.allocateDirect(256)
    private var waveformTextureId = 0
    private var fftTextureId = 0
    private val programs = IntArray(Presets.ALL.size)

    @Volatile var activePresetIndex = 0
    @Volatile var activePaletteIndex = 0

    private var width = 1920f
    private var height = 1080f
    private var lastFrameNs = System.nanoTime()
    private var phase = 0f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)

        Presets.ALL.forEachIndexed { idx, preset ->
            programs[idx] = ShaderCompiler.buildProgram(Presets.VERTEX_SHADER, preset.fragmentShader)
        }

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
        val dt = ((now - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
        lastFrameNs = now

        val bass = audioEngine.bass
        val mid = audioEngine.mid
        val high = audioEngine.high
        val beat = audioEngine.beat

        phase += dt * (1.0f + bass * 2.5f + beat * 1.3f)

        val program = programs[activePresetIndex.coerceIn(0, programs.lastIndex)]
        if (program == 0) return

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(program)

        // Upload waveform texture (unit 0)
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

        // Upload FFT spectrum texture (unit 1)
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
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBass"), bass)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uMid"), mid)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uHigh"), high)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uBeat"), beat)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(program, "uPalette"), 4, palette, 0)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quadVertices)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
    }
}
