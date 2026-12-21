package com.aom.auroravisualiser.audio

import android.media.audiofx.Visualizer
import kotlin.math.*

class AudioEngine {

    private var visualizer: Visualizer? = null
    private var pollWaveform = ByteArray(0)
    private var pollFft = ByteArray(0)

    @Volatile var bass = 0f
    @Volatile var mid = 0f
    @Volatile var high = 0f
    @Volatile var beat = 0f
    @Volatile var flowTime = 0f

    // Default gain set to 1.0x (adjustable from 0.25x to 4.0x)
    @Volatile var gain = 1.0f

    @Volatile var statusText = "Initializing..."
    @Volatile var isNoAudio = false
    var onNoAudioStateChanged: ((Boolean) -> Unit)? = null

    val waveformBuffer = ByteArray(256) { 128.toByte() }
    val fftBuffer = ByteArray(256) { 0.toByte() }

    private val historySize = 43
    private val subBassFluxHistory = FloatArray(historySize)
    private val punchFluxHistory = FloatArray(historySize)
    private val snareFluxHistory = FloatArray(historySize)
    private var historyIndex = 0
    private var historyFilled = 0

    // Rolling baseline for refined EMA bass detection (prevents loud tracks pinning bass at max)
    private var bassBaseline = 0.05f
    private var smoothedBassEnv = 0f

    private var prevMagnitudes = FloatArray(0)
    private var lastBeatTimeNs = 0L
    private val minBeatIntervalNs = 165_000_000L

    private var lastUpdateNs = System.nanoTime()
    private var lastFlowNs = System.nanoTime()
    @Volatile private var callbackActive = false
    private var silenceTimerSec = 0f

    fun start() {
        stop()
        callbackActive = false
        silenceTimerSec = 0f
        updateNoAudioState(false)
        try {
            val vis = Visualizer(0).apply {
                val capSize = Visualizer.getCaptureSizeRange()[1].coerceAtMost(1024)
                captureSize = capSize
                pollWaveform = ByteArray(capSize)
                pollFft = ByteArray(capSize)
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
                        callbackActive = true
                        if (waveform != null) processWaveform(waveform)
                    }

                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, samplingRate: Int) {
                        callbackActive = true
                        if (fft != null) processFft(fft)
                    }
                }, Visualizer.getMaxCaptureRate(), true, true)
                enabled = true
            }
            visualizer = vis
            statusText = "System Audio"
        } catch (e: Exception) {
            visualizer = null
            statusText = "No Audio Detected"
            updateNoAudioState(true)
        }
    }

    fun pollIfNeeded() {
        val now = System.nanoTime()
        val dt = ((now - lastFlowNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastFlowNs = now

        // Monotonic forward-only flow accumulator for Liquid Magma
        flowTime += dt * (0.42f + smoothedBassEnv * 1.15f)
        if (flowTime > 6283.185f) flowTime -= 6283.185f

        val vis = visualizer ?: return
        if (callbackActive) return
        try {
            if (vis.enabled) {
                if (vis.getWaveForm(pollWaveform) == Visualizer.SUCCESS) {
                    processWaveform(pollWaveform)
                }
                if (vis.getFft(pollFft) == Visualizer.SUCCESS) {
                    processFft(pollFft)
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun updateNoAudioState(noAudio: Boolean) {
        if (isNoAudio != noAudio) {
            isNoAudio = noAudio
            statusText = if (noAudio) "No Audio Detected" else "System Audio"
            onNoAudioStateChanged?.invoke(noAudio)
        }
    }

    fun stop() {
        callbackActive = false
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

        if (prevMagnitudes.size != n) {
            prevMagnitudes = FloatArray(n)
        }

        var subBassSum = 0f
        var punchSum = 0f
        var midSum = 0f
        var highSum = 0f

        var subBassFlux = 0f
        var punchFlux = 0f
        var snareFlux = 0f

        for (i in 1 until n) {
            val re = fft[2 * i].toFloat()
            val im = fft[2 * i + 1].toFloat()
            val rawMag = (hypot(re, im) / 128f) * gain
            val mag = sqrt(rawMag.coerceAtLeast(0f))

            val delta = (mag - prevMagnitudes[i]).coerceAtLeast(0f)
            prevMagnitudes[i] = mag

            when {
                i <= 3 -> {
                    subBassSum += rawMag
                    subBassFlux += delta
                }
                i <= 8 -> {
                    punchSum += rawMag
                    punchFlux += delta
                }
                i <= 42 -> {
                    midSum += rawMag
                    if (i in 10..28) snareFlux += delta
                }
                i <= 150 -> {
                    highSum += rawMag
                }
            }
        }

        val nowNs = System.nanoTime()
        val dt = ((nowNs - lastUpdateNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.08f)
        lastUpdateNs = nowNs

        // Silence detection: trigger "NO AUDIO DETECTED" banner after 2.5s of dead silence (no mic fallback)
        val totalEnergy = subBassSum + punchSum + midSum + highSum
        if (totalEnergy < 0.0025f) {
            silenceTimerSec += dt
            if (silenceTimerSec > 2.5f) {
                updateNoAudioState(true)
            }
        } else {
            silenceTimerSec = 0f
            updateNoAudioState(false)
        }

        for (bin in 0 until 256) {
            val norm = bin / 255f
            val idx = (1 + (norm.pow(1.6f) * (n - 2)).toInt()).coerceIn(1, n - 1)
            val re = fft[2 * idx].toFloat()
            val im = fft[2 * idx + 1].toFloat()
            val mag = (hypot(re, im) / 110f) * gain
            val prev = (fftBuffer[bin].toInt() and 0xFF) / 255f
            val smoothed = if (mag > prev) prev * 0.28f + mag * 0.72f else prev * 0.82f + mag * 0.18f
            fftBuffer[bin] = (smoothed.coerceIn(0f, 1f) * 255f).toInt().toByte()
        }

        // Refined EMA bass envelope with rolling baseline so loud tracks don't pin it
        val instantBass = ((subBassSum * 1.15f + punchSum * 0.85f) / 8f).coerceIn(0f, 1.8f)
        bassBaseline = bassBaseline * 0.96f + instantBass * 0.04f
        val dynamicHit = ((instantBass - bassBaseline * 1.05f).coerceAtLeast(0f) * 1.9f).coerceIn(0f, 1.2f)
        val targetBass = (instantBass * 0.65f + dynamicHit * 0.35f).coerceIn(0f, 1.6f)

        smoothedBassEnv = if (targetBass > smoothedBassEnv) {
            smoothedBassEnv * 0.72f + targetBass * 0.28f
        } else {
            smoothedBassEnv * 0.90f + targetBass * 0.10f
        }

        bass = if (targetBass > bass) bass * 0.34f + targetBass * 0.66f else bass * 0.86f + targetBass * 0.14f

        val rawMid = (midSum / 34f).coerceIn(0f, 1.8f)
        val rawHigh = (highSum / 108f).coerceIn(0f, 1.8f)
        mid = if (rawMid > mid) mid * 0.38f + rawMid * 0.62f else mid * 0.87f + rawMid * 0.13f
        high = if (rawHigh > high) high * 0.32f + rawHigh * 0.68f else high * 0.84f + rawHigh * 0.16f

        val normSubFlux = subBassFlux / 3f
        val normPunchFlux = punchFlux / 5f
        val normSnareFlux = snareFlux / 19f

        subBassFluxHistory[historyIndex] = normSubFlux
        punchFluxHistory[historyIndex] = normPunchFlux
        snareFluxHistory[historyIndex] = normSnareFlux
        historyIndex = (historyIndex + 1) % historySize
        if (historyFilled < historySize) historyFilled++

        val subScore = computeOnsetScore(normSubFlux, subBassFluxHistory, historyFilled, 1.55f, 0.035f)
        val punchScore = computeOnsetScore(normPunchFlux, punchFluxHistory, historyFilled, 1.50f, 0.035f)
        val snareScore = computeOnsetScore(normSnareFlux, snareFluxHistory, historyFilled, 1.75f, 0.030f)

        val combinedOnset = maxOf(subScore * 1.15f, punchScore * 1.10f, snareScore * 0.85f)

        if (combinedOnset > 0f && (nowNs - lastBeatTimeNs) >= minBeatIntervalNs) {
            lastBeatTimeNs = nowNs
            beat = (0.72f + combinedOnset * 0.45f).coerceIn(0.72f, 1.0f)
        } else {
            beat *= 0.80f
        }
    }

    private fun computeOnsetScore(
        current: Float,
        history: FloatArray,
        count: Int,
        stdMultiplier: Float,
        noiseFloor: Float
    ): Float {
        if (count < 6 || current < noiseFloor) return 0f

        var sum = 0f
        for (i in 0 until count) sum += history[i]
        val mean = sum / count

        var varianceSum = 0f
        for (i in 0 until count) {
            val diff = history[i] - mean
            varianceSum += diff * diff
        }
        val stdDev = sqrt(varianceSum / count)
        val threshold = maxOf(mean + stdMultiplier * stdDev, noiseFloor)

        return if (current > threshold) {
            ((current - threshold) / (threshold + 0.05f)).coerceAtLeast(0.05f)
        } else {
            0f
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

        val waveGain = if (gain <= 1.0f) gain * 0.78f else 0.78f * sqrt(gain)

        if (variance > 1.8f) {
            for (i in 0 until 256) {
                val normSample = (((raw[(i * step).coerceAtMost(raw.lastIndex)].toInt() and 0xFF) - 128) / 128f) * waveGain
                val softLimited = tanh(normSample * 1.15f)
                waveformBuffer[i] = (128f + softLimited * 116f).toInt().coerceIn(0, 255).toByte()
            }
        } else {
            // Flat centered line when silent (no fake synthetic wave)
            for (i in 0 until 256) {
                waveformBuffer[i] = 128.toByte()
            }
        }
    }
}
