package com.aom.auroravisualiser.audio

import android.media.audiofx.Visualizer
import kotlin.math.*

class AudioEngine {

    private var visualizer: Visualizer? = null

    @Volatile var bass = 0f
    @Volatile var mid = 0f
    @Volatile var high = 0f
    @Volatile var beat = 0f

    // Adjustable gain multiplier (0.25x to 4.0x)
    @Volatile var gain = 1.2f

    // 256-byte unsigned waveform (0..255, 128 = center) uploaded to OpenGL 1D texture
    val waveformBuffer = ByteArray(256) { 128.toByte() }
    // 256-byte unsigned FFT spectrum uploaded to OpenGL 1D texture for radial/spectrum shaders
    val fftBuffer = ByteArray(256) { 0.toByte() }

    private var rollingBassAvg = 0.05f
    private var synthPhase = 0f
    private var lastUpdateNs = System.nanoTime()

    fun start() {
        stop()
        try {
            val vis = Visualizer(0).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
                        if (waveform != null) processWaveform(waveform)
                    }

                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        if (fft != null) processFft(fft)
                    }
                }, Visualizer.getMaxCaptureRate(), true, true)
                enabled = true
            }
            visualizer = vis
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Exception) {
        } finally {
            visualizer = null
        }
    }

    private fun processFft(fft: ByteArray) {
        val n = fft.size / 2
        if (n < 16) return

        var bassSum = 0f
        var midSum = 0f
        var highSum = 0f

        for (i in 1 until n) {
            val re = fft[2 * i].toFloat()
            val im = fft[2 * i + 1].toFloat()
            val mag = (hypot(re, im) / 128f) * gain
            when {
                i <= 6 -> bassSum += mag
                i <= 36 -> midSum += mag
                i <= 140 -> highSum += mag
            }
        }

        // Fill 256-bin logarithmic FFT texture buffer
        for (bin in 0 until 256) {
            val norm = bin / 255f
            val idx = (1 + (norm.pow(1.6f) * (n - 2)).toInt()).coerceIn(1, n - 1)
            val re = fft[2 * idx].toFloat()
            val im = fft[2 * idx + 1].toFloat()
            val mag = (hypot(re, im) / 110f) * gain
            val prev = (fftBuffer[bin].toInt() and 0xFF) / 255f
            val smoothed = if (mag > prev) prev * 0.3f + mag * 0.7f else prev * 0.82f + mag * 0.18f
            fftBuffer[bin] = (smoothed.coerceIn(0f, 1f) * 255f).toInt().toByte()
        }

        val rawBass = (bassSum / 6f).coerceIn(0f, 1.8f)
        val rawMid = (midSum / 30f).coerceIn(0f, 1.8f)
        val rawHigh = (highSum / 104f).coerceIn(0f, 1.8f)

        bass = if (rawBass > bass) bass * 0.35f + rawBass * 0.65f else bass * 0.86f + rawBass * 0.14f
        mid = if (rawMid > mid) mid * 0.40f + rawMid * 0.60f else mid * 0.88f + rawMid * 0.12f
        high = if (rawHigh > high) high * 0.35f + rawHigh * 0.65f else high * 0.85f + rawHigh * 0.15f

        rollingBassAvg = rollingBassAvg * 0.94f + rawBass * 0.06f
        if (rawBass > rollingBassAvg * 1.30f && rawBass > 0.10f) {
            beat = 1.0f
        } else {
            beat *= 0.84f
        }
    }

    private fun processWaveform(raw: ByteArray) {
        var variance = 0f
        val step = (raw.size / 256).coerceAtLeast(1)
        for (i in 0 until 256) {
            val sample = (raw[(i * step).coerceAtMost(raw.lastIndex)].toInt() and 0xFF) - 128
            variance += abs(sample)
        }
        variance /= 256f

        if (variance > 1.8f) {
            for (i in 0 until 256) {
                val rawSample = ((raw[(i * step).coerceAtMost(raw.lastIndex)].toInt() and 0xFF) - 128) * gain
                waveformBuffer[i] = (128 + rawSample.toInt()).coerceIn(0, 255).toByte()
            }
        } else {
            val now = System.nanoTime()
            val dt = ((now - lastUpdateNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
            lastUpdateNs = now
            synthPhase += dt * (4.5f + bass * 10f)

            val amp = (0.14f + bass * 0.55f + beat * 0.25f).coerceIn(0.1f, 0.94f)
            for (i in 0 until 256) {
                val t = i / 255f
                val envelope = sin(t * PI).toFloat()
                val wave = sin(t * 12.566f + synthPhase) * 0.60f +
                    sin(t * 25.132f - synthPhase * 1.7f) * (0.25f + mid * 0.3f) +
                    sin(t * 50.265f + synthPhase * 2.9f) * (0.15f + high * 0.35f)
                val byteVal = (128f + wave * envelope * amp * 115f).toInt().coerceIn(0, 255)
                waveformBuffer[i] = byteVal.toByte()
            }
        }
    }
}
