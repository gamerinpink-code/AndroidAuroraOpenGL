package com.aom.auroravisualiser.gl

import android.content.Context
import android.opengl.GLSurfaceView
import com.aom.auroravisualiser.audio.AudioEngine

class AuroraGLSurfaceView(context: Context, audioEngine: AudioEngine) : GLSurfaceView(context) {
    val renderer = AuroraGLRenderer(context, audioEngine)

    init {
        setEGLContextClientVersion(3)
        // Guarantee RGBA8 color + 16-bit hardware depth buffer for native 3D mesh occlusion
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }
}
