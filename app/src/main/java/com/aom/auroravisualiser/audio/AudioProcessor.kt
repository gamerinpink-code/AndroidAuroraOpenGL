package com.aom.auroravisualiser.audio

import kotlin.math.abs

class AudioProcessor(
    private val onNoAudioStateChanged: (isSilent: Boolean) -> Unit
) {
    private var bassBaseline = 0.05f
    var bassSmooth = 0f
        private set
    var midSmooth = 0f
        private set
    var highSmooth = 0f
        private set

    var flowTime = 0f
        private set

    private var silenceTimer = 0f
    private var isNoAudioVisible = false
    private val silenceThreshold = 0.005f
    private val silenceDelaySeconds = 2.5f

    fun update(fft: FloatArray?, deltaTime: Float) {
        val dt = deltaTime.coerceIn(0.001f, 0.1f)

        if (fft == null || fft.isEmpty()) {
            handleSilence(dt)
            decayBands()
            flowTime += dt * 0.35f
            return
        }

        var peak = 0f
        for (i in fft.indices) {
            val v = abs(fft[i])
            if (v > peak) peak = v
        }

        if (peak < silenceThreshold) {
            handleSilence(dt)
        } else {
            silenceTimer = 0f
            if (isNoAudioVisible) {
                isNoAudioVisible = false
                onNoAudioStateChanged(false)
            }
        }

        val b1 = fft.getOrElse(1) { 0f }
        val b2 = fft.getOrElse(2) { 0f }
        val b3 = fft.getOrElse(3) { 0f }
        val instantBass = (b1 + b2 + b3) / 3f

        bassBaseline = bassBaseline * 0.96f + instantBass * 0.04f
        val bassHit = ((instantBass - bassBaseline * 1.15f).coerceAtLeast(0f) * 3.0f).coerceIn(0f, 1f)

        bassSmooth = if (bassHit > bassSmooth) {
            bassSmooth * 0.65f + bassHit * 0.35f
        } else {
            bassSmooth * 0.88f + bassHit * 0.12f
        }

        val midRaw = averageRange(fft, 4, (fft.size * 0.35f).toInt())
        val highRaw = averageRange(fft, (fft.size * 0.35f).toInt(), (fft.size * 0.75f).toInt())
        midSmooth = midSmooth * 0.80f + midRaw * 0.20f
        highSmooth = highSmooth * 0.78f + highRaw * 0.22f

        flowTime += dt * (0.42f + bassSmooth * 1.15f)
    }

    private fun handleSilence(dt: Float) {
        silenceTimer += dt
        if (silenceTimer >= silenceDelaySeconds && !isNoAudioVisible) {
            isNoAudioVisible = true
            onNoAudioStateChanged(true)
        }
    }

    private fun decayBands() {
        bassSmooth *= 0.92f
        midSmooth *= 0.92f
        highSmooth *= 0.92f
    }

    private fun averageRange(arr: FloatArray, start: Int, end: Int): Float {
        val s = start.coerceIn(0, arr.lastIndex)
        val e = end.coerceIn(s, arr.lastIndex)
        if (e <= s) return 0f
        var sum = 0f
        for (i in s..e) sum += arr[i]
        return (sum / (e - s + 1)).coerceIn(0f, 1f)
    }
}
