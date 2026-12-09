package com.aom.auroravisualiser.gl

import android.content.Context
import android.opengl.GLSurfaceView
import com.aom.auroravisualiser.audio.AudioEngine

class AuroraGLSurfaceView(context: Context, audioEngine: AudioEngine) : GLSurfaceView(context) {
    val renderer = AuroraGLRenderer(audioEngine)

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }
}
