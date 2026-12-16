package com.aom.auroravisualiser.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.Visualizer
import kotlin.math.*

class AudioEngine {

    private var visualizer: Visualizer? = null
    private var pollWaveform = ByteArray(0)
    private var pollFft = ByteArray(0)

    private var micRecord: AudioRecord? = null
    private var micThread: Thread? = null
    @Volatile private var micRunning = false

    @Volatile var bass = 0f
    @Volatile var mid = 0f
    @Volatile var high = 0f
    @Volatile var beat = 0f

    // Default gain set to 1.0x (adjustable from 0.25x to 4.0x)
    @Volatile var gain = 1.0f

    @Volatile var statusText = "Initializing..."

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
    private val minBeatIntervalNs = 165_000_000L

    private var synthPhase = 0f
    private var lastUpdateNs = System.nanoTime()
    @Volatile private var callbackActive = false
    @Volatile private var zeroSignalFrames = 0

    fun start() {
        stop()
        callbackActive = false
        zeroSignalFrames = 0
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
            statusText = "Mic Fallback"
            startMicFallback()
        }
    }

    fun pollIfNeeded() {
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

    @SuppressLint("MissingPermission")
    private fun startMicFallback() {
        if (micRunning) return
        try {
            val sampleRate = 44100
            val bufSize = maxOf(
                AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT),
                2048
            )
            val rec = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                statusText = "No Audio Source"
                return
            }
            micRecord = rec
            micRunning = true
            rec.startRecording()

            micThread = Thread {
                val pcm16 = ShortArray(1024)
                val waveBytes = ByteArray(1024)
                val fftBytes = ByteArray(1024)
                while (micRunning) {
                    val read = rec.read(pcm16, 0, pcm16.size)
                    if (read > 0) {
                        for (i in 0 until 1024) {
                            val s = if (i < read) pcm16[i].toInt() else 0
                            waveBytes[i] = ((s shr 8) + 128).coerceIn(0, 255).toByte()
                        }
                        processWaveform(waveBytes)
                        computeSimpleDft(pcm16, read, fftBytes)
                        processFft(fftBytes)
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }
        } catch (e: Exception) {
            statusText = "Audio Err: ${e.javaClass.simpleName}"
        }
    }

    private fun computeSimpleDft(pcm: ShortArray, len: Int, outFft: ByteArray) {
        val bins = outFft.size / 2
        val n = minOf(len, 512)
        for (k in 1 until bins) {
            var re = 0f
            var im = 0f
            val freq = (2.0 * PI * k / n).toFloat()
            for (i in 0 until n step 2) {
                val sample = pcm[i] / 32768f
                re += sample * cos(freq * i)
                im -= sample * sin(freq * i)
            }
            outFft[2 * k] = (re * 24f).toInt().coerceIn(-127, 127).toByte()
            outFft[2 * k + 1] = (im * 24f).toInt().coerceIn(-127, 127).toByte()
        }
    }

    fun stop() {
        callbackActive = false
        micRunning = false
        try {
            micThread?.join(150)
        } catch (_: Exception) {
        }
        micThread = null
        try {
            micRecord?.stop()
            micRecord?.release()
        } catch (_: Exception) {
        }
        micRecord = null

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

        // If Visualizer(0) succeeds in attaching on Android TV but returns pure silence (e.g. HDMI bitstream passthrough),
        // automatically switch to Mic Fallback after ~2 seconds of dead-zero signal while music is playing.
        if (visualizer != null && !micRunning) {
            val totalEnergy = subBassSum + punchSum + midSum + highSum
            if (totalEnergy < 0.001f) {
                zeroSignalFrames++
                if (zeroSignalFrames > 90) {
                    statusText = "Mic Fallback"
                    startMicFallback()
                }
            } else {
                zeroSignalFrames = 0
            }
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

        val rawBass = ((subBassSum * 1.15f + punchSum * 0.85f) / 8f).coerceIn(0f, 1.8f)
        val rawMid = (midSum / 34f).coerceIn(0f, 1.8f)
        val rawHigh = (highSum / 108f).coerceIn(0f, 1.8f)

        bass = if (rawBass > bass) bass * 0.30f + rawBass * 0.70f else bass * 0.85f + rawBass * 0.15f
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
        val now = System.nanoTime()

        if (combinedOnset > 0f && (now - lastBeatTimeNs) >= minBeatIntervalNs) {
            lastBeatTimeNs = now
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
            val now = System.nanoTime()
            val dt = ((now - lastUpdateNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.05f)
            lastUpdateNs = now
            synthPhase = (synthPhase + dt * (4.0f + bass * 8f)) % (PI.toFloat() * 200f)

            val amp = tanh((0.12f + bass * 0.38f + beat * 0.16f) * waveGain * 1.2f).coerceIn(0.08f, 0.88f)
            for (i in 0 until 256) {
                val t = i / 255f
                val envelope = sin(t * PI).toFloat()
                val wave = sin(t * 12.566f + synthPhase) * 0.60f +
                    sin(t * 25.132f - synthPhase * 1.7f) * (0.25f + mid * 0.3f) +
                    sin(t * 50.265f + synthPhase * 2.9f) * (0.15f + high * 0.35f)
                val byteVal = (128f + wave * envelope * amp * 114f).toInt().coerceIn(0, 255)
                waveformBuffer[i] = byteVal.toByte()
            }
        }
    }
}
