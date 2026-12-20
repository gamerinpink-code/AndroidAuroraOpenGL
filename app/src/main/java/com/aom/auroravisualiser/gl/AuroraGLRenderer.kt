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

    @Volatile var activePresetIndex: Int = 0
    @Volatile var activePaletteIndex: Int = 0

    private val programs = IntArray(Presets.ALL.size)
    private var quadBuffer: FloatBuffer
    private var width = 1920
    private var height = 1080
    private val startNanos = System.nanoTime()

    private val vertexShader = """#version 300 es
        layout(location = 0) in vec2 aPos;
        void main() {
            gl_Position = vec4(aPos, 0.0, 1.0);
        }
    """.trimIndent()

    init {
        val verts = floatArrayOf(
            -1f, -1f,
             1f, -1f,
            -1f,  1f,
             1f,  1f
        )
        quadBuffer = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(verts)
                position(0)
            }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        for (i in Presets.ALL.indices) {
            programs[i] = ShaderCompiler.buildProgram(vertexShader, Presets.ALL[i].fragmentShader)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        width = w.coerceAtLeast(1)
        height = h.coerceAtLeast(1)
        GLES30.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        audioEngine.tickFrame()
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        val pIdx = activePresetIndex.coerceIn(0, programs.lastIndex)
        val cIdx = activePaletteIndex.coerceIn(0, Presets.PALETTES.lastIndex)
        val prog = programs[pIdx]
        if (prog == 0) return

        val pal = Presets.PALETTES[cIdx]
        val elapsed = (System.nanoTime() - startNanos) / 1_000_000_000f

        GLES30.glUseProgram(prog)

        GLES30.glUniform2f(GLES30.glGetUniformLocation(prog, "uResolution"), width.toFloat(), height.toFloat())
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uTime"), elapsed)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uFlowTime"), audioEngine.flowTime)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uBass"), audioEngine.bassSmooth)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uMid"), audioEngine.midSmooth)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(prog, "uHigh"), audioEngine.highSmooth)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(prog, "uColorPrimary"), 1, pal.primary, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(prog, "uColorSecondary"), 1, pal.secondary, 0)
        GLES30.glUniform3fv(GLES30.glGetUniformLocation(prog, "uColorAccent"), 1, pal.accent, 0)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, quadBuffer)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
    }
}
