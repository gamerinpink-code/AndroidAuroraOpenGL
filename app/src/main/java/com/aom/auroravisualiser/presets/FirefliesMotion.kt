package com.aom.auroravisualiser.presets

import kotlin.math.cos
import kotlin.math.sin

object FirefliesMotion {
    fun computeOffset(
        time: Float,
        seed: Float,
        bassSmooth: Float
    ): Pair<Float, Float> {
        val driftX = sin(time * 0.45f + seed * 6.2831f) * 0.035f
        val driftY = cos(time * 0.38f + seed * 9.4247f) * 0.035f

        val nudge = (bassSmooth * 0.008f).coerceAtMost(0.01f)
        val shakeX = sin(time * 3.2f + seed * 12.0f) * nudge
        val shakeY = cos(time * 2.7f + seed * 15.0f) * nudge

        return Pair(driftX + shakeX, driftY + shakeY)
    }
}
