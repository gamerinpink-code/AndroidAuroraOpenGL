package com.aom.auroravisualiser.audio

import android.media.audiofx.Visualizer
import kotlin.math.hypot

class AudioEngine(
    private val onNoAudioStateChanged: (isSilent: Boolean) -> Unit = {}
) {
    @Volatile var gain: Float = 1.0f
    @Volatile var statusText: String = "Listening"
        private set

    var bassSmooth: Float = 0f
        private set
    var midSmooth: Float = 0f
        private set
    var highSmooth: Float = 0f
        private set
    var energySmooth: Float = 0f
        private set
    var flowTime: Float = 0f
        private set

    val spectrum = FloatArray(64)

    private var visualizer: Visualizer? = null
    private var bassBaseline = 0.04f
    private var silenceTimer = 0f
    private var isNoAudioVisible = false
    private val silenceThreshold = 0.008f
    private val silenceDelaySeconds = 2.5f
    private var lastFrameNanos = System.nanoTime()

    fun start() {
        if (visualizer != null) return
        try {
            val v = Visualizer(0).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int
                    ) { /* Using FFT */ }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (fft != null && fft.size >= 4) {
                            processFft(fft)
                        }
                    }
                }, Visualizer.getMaxCaptureRate() / 2, false, true)
                enabled = true
            }
            visualizer = v
            statusText = "System Audio"
        } catch (_: Exception) {
            visualizer = null
            statusText = "No audio detected"
            if (!isNoAudioVisible) {
                isNoAudioVisible = true
                onNoAudioStateChanged(true)
            }
        }
    }

    fun stop() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Exception) {
        }
        visualizer = null
    }

    fun tickFrame() {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.08f)
        lastFrameNanos = now

        if (visualizer == null) {
            handleSilence(dt)
            decayBands()
        }
        flowTime += dt * (0.42f + bassSmooth * 1.15f)
    }

    private fun processFft(fft: ByteArray) {
        val n = (fft.size / 2).coerceAtMost(64)
        var peak = 0f
        var bassSum = 0f
        var midSum = 0f
        var highSum = 0f

        for (i in 1 until n) {
            val re = fft[2 * i].toFloat()
            val im = fft[2 * i + 1].toFloat()
            val mag = (hypot(re, im) / 128f) * gain
            val clamped = mag.coerceIn(0f, 1.5f)
            spectrum[i] = spectrum[i] * 0.72f + clamped * 0.28f
            if (clamped > peak) peak = clamped

            when {
                i in 1..4 -> bassSum += clamped
                i in 5..18 -> midSum += clamped
                i > 18 -> highSum += clamped
            }
        }

        val dt = 0.03f
        if (peak < silenceThreshold) {
            handleSilence(dt)
            decayBands()
            return
        } else {
            silenceTimer = 0f
            if (isNoAudioVisible) {
                isNoAudioVisible = false
                statusText = "System Audio"
                onNoAudioStateChanged(false)
            }
        }

        // Refined EMA bass detection with rolling baseline
        val instantBass = (bassSum / 4f).coerceIn(0f, 1.5f)
        bassBaseline = bassBaseline * 0.96f + instantBass * 0.04f
        val bassHit = ((instantBass - bassBaseline * 1.12f).coerceAtLeast(0f) * 2.8f).coerceIn(0f, 1f)

        bassSmooth = if (bassHit > bassSmooth) {
            bassSmooth * 0.65f + bassHit * 0.35f
        } else {
            bassSmooth * 0.88f + bassHit * 0.12f
        }

        val midRaw = (midSum / 14f).coerceIn(0f, 1f)
        val highRaw = (highSum / (n - 18).coerceAtLeast(1)).coerceIn(0f, 1f)
        midSmooth = midSmooth * 0.80f + midRaw * 0.20f
        highSmooth = highSmooth * 0.78f + highRaw * 0.22f
        energySmooth = (bassSmooth * 0.55f + midSmooth * 0.30f + highSmooth * 0.15f).coerceIn(0f, 1f)
    }

    private fun handleSilence(dt: Float) {
        silenceTimer += dt
        if (silenceTimer >= silenceDelaySeconds && !isNoAudioVisible) {
            isNoAudioVisible = true
            statusText = "No audio detected"
            onNoAudioStateChanged(true)
        }
    }

    private fun decayBands() {
        bassSmooth *= 0.92f
        midSmooth *= 0.92f
        highSmooth *= 0.92f
        energySmooth *= 0.92f
        for (i in spectrum.indices) {
            spectrum[i] *= 0.90f
        }
    }
}
