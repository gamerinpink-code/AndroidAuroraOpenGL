package com.aom.auroravisualiser.audio

import android.media.audiofx.Visualizer
import android.os.SystemClock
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

    // Default gain set to 0.6x (adjustable from 0.2x to 1.6x)
    @Volatile var gain = 0.6f

    @Volatile var statusText = "Initializing..."
    var onNoAudioStateChanged: ((Boolean) -> Unit)? = null

    val waveformBuffer = ByteArray(256) { 128.toByte() }
    val fftBuffer = ByteArray(256) { 0.toByte() }

    private val historySize = 43
    private val subBassFluxHistory = FloatArray(historySize)
    private val punchFluxHistory = FloatArray(historySize)
    private val snareFluxHistory = FloatArray(historySize)
    private var historyIndex = 0
    private var historyFilled = 0

    private var prevMagnitudes = FloatArray(0)
    private var lastBeatTimeNs = 0L
    private val minBeatIntervalNs = 220_000_000L

    private var bassBaseline = 0.15f
    private var smoothedBassEnv = 0f

    @Volatile private var callbackActive = false
    @Volatile private var isNoAudio = false
    @Volatile private var lastActiveAudioMs = SystemClock.elapsedRealtime()
    @Volatile private var lastTickNs = System.nanoTime()

    private val silenceTimeoutMs = 2800L
    private val silenceEnterThreshold = 0.0012f
    private val silenceExitThreshold = 0.0032f

    fun start() {
        if (visualizer != null) return
        stop()
        callbackActive = false
        lastActiveAudioMs = SystemClock.elapsedRealtime()
        lastTickNs = System.nanoTime()
        setNoAudioState(false)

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
            statusText = "No Audio Source"
            setNoAudioState(true)
        }
    }

    fun pollIfNeeded() {
        val nowNs = System.nanoTime()
        val dt = ((nowNs - lastTickNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastTickNs = nowNs

        // Monotonic forward flow accumulator driven smoothly by bass/mid energy
        flowTime += dt * (0.82f + smoothedBassEnv.coerceAtMost(1.35f) * 0.95f + beat * 0.45f)
        if (flowTime > 6283.185f) flowTime -= 6283.185f

        // Frame-independent silence check (works even if Visualizer stops firing callbacks)
        val silentMs = SystemClock.elapsedRealtime() - lastActiveAudioMs
        if (silentMs >= silenceTimeoutMs && !isNoAudio) {
            setNoAudioState(true)
            bass *= 0.90f
            mid *= 0.90f
            high *= 0.90f
            beat *= 0.85f
            for (i in 0 until 256) {
                waveformBuffer[i] = 128.toByte()
                fftBuffer[i] = 0.toByte()
            }
        }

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

    private fun setNoAudioState(silent: Boolean) {
        if (isNoAudio == silent) return
        isNoAudio = silent
        onNoAudioStateChanged?.invoke(silent)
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

        var rawUnGainedEnergy = 0f

        var subBassFlux = 0f
        var punchFlux = 0f
        var snareFlux = 0f

        val safeGain = gain.coerceIn(0.2f, 1.6f)

        for (i in 1 until n) {
            val re = fft[2 * i].toFloat()
            val im = fft[2 * i + 1].toFloat()
            val unGainedMag = hypot(re, im) / 128f
            val rawMag = unGainedMag * safeGain
            val mag = sqrt(rawMag.coerceAtLeast(0f))

            val delta = (mag - prevMagnitudes[i]).coerceAtLeast(0f)
            prevMagnitudes[i] = mag

            if (i <= 150) rawUnGainedEnergy += unGainedMag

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

        val totalEnergy = rawUnGainedEnergy
        val nowMs = SystemClock.elapsedRealtime()
        if (isNoAudio) {
            if (totalEnergy >= silenceExitThreshold) {
                lastActiveAudioMs = nowMs
                setNoAudioState(false)
            }
        } else {
            if (totalEnergy >= silenceEnterThreshold) {
                lastActiveAudioMs = nowMs
            }
        }

        for (bin in 0 until 256) {
            val norm = bin / 255f
            val idx = (1 + (norm.pow(1.6f) * (n - 2)).toInt()).coerceIn(1, n - 1)
            val re = fft[2 * idx].toFloat()
            val im = fft[2 * idx + 1].toFloat()
            val rawSpecMag = (hypot(re, im) / 145f) * safeGain
            val mag = tanh(rawSpecMag.coerceAtLeast(0f))
            val prev = (fftBuffer[bin].toInt() and 0xFF) / 255f
            val smoothed = if (mag > prev) prev * 0.28f + mag * 0.72f else prev * 0.82f + mag * 0.18f
            fftBuffer[bin] = (smoothed.coerceIn(0f, 1f) * 255f).toInt().toByte()
        }

        val rawBass = softLimitBand((subBassSum * 0.90f + punchSum * 0.70f) / 10.5f, 1.0f)
        val rawMid = softLimitBand(midSum / 44f, 1.0f)
        val rawHigh = softLimitBand(highSum / 140f, 1.0f)

        bass = if (rawBass > bass) bass * 0.50f + rawBass * 0.50f else bass * 0.87f + rawBass * 0.13f
        mid = if (rawMid > mid) mid * 0.56f + rawMid * 0.44f else mid * 0.88f + rawMid * 0.12f
        high = if (rawHigh > high) high * 0.52f + rawHigh * 0.48f else high * 0.86f + rawHigh * 0.14f

        bassBaseline += (bass - bassBaseline) * 0.015f
        val normBass = (bass / (bassBaseline + 0.18f)).coerceIn(0f, 1.45f)
        smoothedBassEnv += (normBass - smoothedBassEnv) * 0.14f

        val normSubFlux = subBassFlux / 3f
        val normPunchFlux = punchFlux / 5f
        val normSnareFlux = snareFlux / 19f

        subBassFluxHistory[historyIndex] = normSubFlux
        punchFluxHistory[historyIndex] = normPunchFlux
        snareFluxHistory[historyIndex] = normSnareFlux
        historyIndex = (historyIndex + 1) % historySize
        if (historyFilled < historySize) historyFilled++

        val floorScale = sqrt(safeGain.coerceAtLeast(0.2f))
        val subScore = computeOnsetScore(normSubFlux, subBassFluxHistory, historyFilled, 1.55f, 0.035f * floorScale)
        val punchScore = computeOnsetScore(normPunchFlux, punchFluxHistory, historyFilled, 1.50f, 0.035f * floorScale)
        val snareScore = computeOnsetScore(normSnareFlux, snareFluxHistory, historyFilled, 1.75f, 0.030f * floorScale)

        val combinedOnset = maxOf(subScore * 1.15f, punchScore * 1.10f, snareScore * 0.85f)
        val now = System.nanoTime()

        if (combinedOnset > 0f && (now - lastBeatTimeNs) >= minBeatIntervalNs) {
            lastBeatTimeNs = now
            val beatFloor = (0.28f + safeGain * 0.30f).coerceIn(0.34f, 0.72f)
            val beatCeiling = (0.35f + safeGain * 0.50f).coerceIn(0.45f, 1.0f)
            beat = (beatFloor + combinedOnset * 0.35f).coerceIn(beatFloor, beatCeiling)
        } else {
            beat *= 0.80f
        }
    }

    private fun softLimitBand(value: Float, ceiling: Float): Float {
        return ceiling * tanh((value.coerceAtLeast(0f)) / ceiling)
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

        val safeGain = gain.coerceIn(0.2f, 1.6f)
        val waveGain = if (safeGain <= 1.0f) safeGain * 0.58f else 0.58f * sqrt(safeGain)

        if (variance > 1.2f) {
            for (i in 0 until 256) {
                val normSample = (((raw[(i * step).coerceAtMost(raw.lastIndex)].toInt() and 0xFF) - 128) / 128f) * waveGain
                val softLimited = tanh(normSample * 1.15f)
                waveformBuffer[i] = (128f + softLimited * 116f).toInt().coerceIn(0, 255).toByte()
            }
        } else {
            // Flat centered line when silent (no synthetic wave)
            for (i in 0 until 256) {
                waveformBuffer[i] = 128.toByte()
            }
        }
    }
}
