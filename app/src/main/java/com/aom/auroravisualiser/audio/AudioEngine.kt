package com.aom.auroravisualiser.audio

import android.media.audiofx.Visualizer
import kotlin.math.*

class AudioEngine {

    private var visualizer: Visualizer? = null

    @Volatile var bass = 0f
    @Volatile var mid = 0f
    @Volatile var high = 0f
    @Volatile var beat = 0f

    // 256-byte unsigned waveform (0..255, 128 = center) uploaded to OpenGL 1D texture
    val waveformBuffer = ByteArray(256) { 128.toByte() }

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
            // Fallback idle animation continues seamlessly if audio session 0 is blocked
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
            val mag = hypot(re, im) / 128f
            when {
                i <= 6 -> bassSum += mag
                i <= 36 -> midSum += mag
                i <= 140 -> highSum += mag
            }
        }

        val rawBass = (bassSum / 6f).coerceIn(0f, 1.5f)
        val rawMid = (midSum / 30f).coerceIn(0f, 1.5f)
        val rawHigh = (highSum / 104f).coerceIn(0f, 1.5f)

        // Fast attack, smooth exponential decay
        bass = if (rawBass > bass) bass * 0.35f + rawBass * 0.65f else bass * 0.86f + rawBass * 0.14f
        mid = if (rawMid > mid) mid * 0.40f + rawMid * 0.60f else mid * 0.88f + rawMid * 0.12f
        high = if (rawHigh > high) high * 0.35f + rawHigh * 0.65f else high * 0.85f + rawHigh * 0.15f

        // Transient onset beat detector
        rollingBassAvg = rollingBassAvg * 0.94f + rawBass * 0.06f
        if (rawBass > rollingBassAvg * 1.32f && rawBass > 0.12f) {
            beat = 1.0f
        } else {
            beat *= 0.84f
        }
    }

    private fun processWaveform(raw: ByteArray) {
        // Measure deviation from unsigned 128 (silence)
        var variance = 0f
        val step = (raw.size / 256).coerceAtLeast(1)
        for (i in 0 until 256) {
            val sample = (raw[(i * step).coerceAtMost(raw.lastIndex)].toInt() and 0xFF) - 128
            variance += abs(sample)
        }
        variance /= 256f

        if (variance > 1.8f) {
            // Live PCM audio is active
            for (i in 0 until 256) {
                waveformBuffer[i] = raw[(i * step).coerceAtMost(raw.lastIndex)]
            }
        } else {
            // Harmonic synthesis fallback when HDMI passthrough mutes raw PCM
            val now = System.nanoTime()
            val dt = ((now - lastUpdateNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
            lastUpdateNs = now
            synthPhase += dt * (4.5f + bass * 10f)

            val amp = (0.14f + bass * 0.55f + beat * 0.25f).coerceIn(0.1f, 0.92f)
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
