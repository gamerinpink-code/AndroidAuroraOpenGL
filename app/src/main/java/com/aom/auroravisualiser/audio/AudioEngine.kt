package com.aom.auroravisualiser.audio

import android.media.audiofx.Visualizer
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * AudioEngine for AuroraVisualiser (v31).
 *
 * Updates in v31:
 * 1. Expanded gain range 0.2f..5.0f to lift quiet sources without losing headroom.
 * 2. Soft-knee tanh compression on waveform, FFT bins, and band energy so high gain
 *    boosts quiet passages smoothly instead of hard-clipping peaks.
 * 3. RMS + peak band energy blend (65% RMS / 35% peak) for punchier transient response.
 * 4. Preserves v30 first-run silence-banner grace period and visualizer != null gating.
 */
class AudioEngine {

    private var visualizer: Visualizer? = null
    private var callbackActive: Boolean = false

    private var lastTickNs: Long = System.nanoTime()
    private var lastActiveAudioMs: Long = SystemClock.elapsedRealtime()
    private val silenceTimeoutMs: Long = 2800L

    var gain: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.2f, 5.0f)
        }

    var statusText: String = "Idle"

    var onNoAudioStateChanged: ((Boolean) -> Unit)? = null

    val waveformBuffer: ByteArray = ByteArray(256) { 128.toByte() }
    val fftBuffer: ByteArray = ByteArray(256)

    var isNoAudio: Boolean = false
        private set

    var flowTime: Float = 0f
        private set

    var bass: Float = 0f
        private set

    var mid: Float = 0f
        private set

    var high: Float = 0f
        private set

    var beat: Float = 0f
        private set

    var smoothedBassEnv: Float = 0f
        private set

    // Estimated musical tempo from repeated spectral transients (not raw loudness).
    var tempoBpm: Float = 110f
        private set
    var tempoConfidence: Float = 0f
        private set
    private var previousTempoBeatHigh = false
    private var lastTempoPulseMs = 0L
    private val tempoIntervalsMs = LongArray(6)
    private var tempoIntervalCount = 0
    private var tempoIntervalCursor = 0

    private var prevEnergy: Float = 0f
    private var onNoAudioChanged: ((Boolean) -> Unit)? = null

    fun setOnNoAudioChangedListener(listener: ((Boolean) -> Unit)?) {
        onNoAudioChanged = listener
    }

    private fun softKnee(value: Float, ceiling: Float = 1.45f): Float {
        if (value <= 0f) return 0f
        return (tanh((value / ceiling).toDouble()) * ceiling).toFloat()
    }

    fun start(audioSessionId: Int = 0) {
        stop()
        // Grace period so initial zero-filled Visualizer buffers don't trip the banner.
        lastActiveAudioMs = SystemClock.elapsedRealtime() + 1000L
        statusText = "Listening"
        setNoAudioState(false)

        try {
            val vis = Visualizer(audioSessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1]
                val listener = object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(
                        visualizer: Visualizer?,
                        waveform: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (waveform != null) ingestWaveform(waveform)
                    }

                    override fun onFftDataCapture(
                        visualizer: Visualizer?,
                        fft: ByteArray?,
                        samplingRate: Int
                    ) {
                        if (fft != null) ingestFft(fft)
                    }
                }
                val rate = Visualizer.getMaxCaptureRate()
                setDataCaptureListener(listener, rate, true, true)
                enabled = true
            }
            visualizer = vis
            callbackActive = true
        } catch (_: Throwable) {
            visualizer = null
            callbackActive = false
            statusText = "Audio Unavailable"
        }
    }

    fun stop() {
        callbackActive = false
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Throwable) {
        } finally {
            visualizer = null
        }
    }

    fun pollIfNeeded() {
        val nowNs = System.nanoTime()
        val dt = ((nowNs - lastTickNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.05f)
        lastTickNs = nowNs

        flowTime += dt * (0.82f + smoothedBassEnv.coerceAtMost(1.35f) * 0.95f + beat * 0.45f)
        if (flowTime > 6283.185f) flowTime -= 6283.185f

        // Do not run silence detection before Visualizer starts (e.g. during permission prompts).
        val vis = visualizer ?: return

        val silentMs = SystemClock.elapsedRealtime() - lastActiveAudioMs
        if (silentMs >= silenceTimeoutMs && !isNoAudio) {
            setNoAudioState(true)
            bass *= 0.85f
            mid *= 0.85f
            high *= 0.85f
            beat *= 0.80f
            smoothedBassEnv *= 0.88f
        }

        if (callbackActive) return

        val fft = ByteArray(vis.captureSize)
        val status = try {
            vis.getFft(fft)
        } catch (_: Throwable) {
            Visualizer.ERROR
        }
        if (status == Visualizer.SUCCESS) {
            ingestFft(fft)
        }
    }

    private fun ingestWaveform(waveform: ByteArray) {
        val copyLen = min(waveformBuffer.size, waveform.size)
        for (i in 0 until copyLen) {
            val normalized = (((waveform[i].toInt() and 0xFF) - 128) / 128f) * gain
            val shaped = tanh(normalized.toDouble()).toFloat()
            waveformBuffer[i] = (shaped * 127f + 128f).coerceIn(0f, 255f).toInt().toByte()
        }

        var sumSq = 0.0
        for (b in waveform) {
            val centered = ((b.toInt() and 0xFF) - 128) / 128.0
            sumSq += centered * centered
        }
        val rms = sqrt(sumSq / max(1, waveform.size)).toFloat() * gain
        if (rms > 0.012f) {
            lastActiveAudioMs = SystemClock.elapsedRealtime()
            if (statusText != "Active") statusText = "Active"
            if (isNoAudio) setNoAudioState(false)
        }
    }

    private fun ingestFft(fft: ByteArray) {
        if (fft.size < 4) return
        val bins = fft.size / 2

        val fftCopyLen = min(fftBuffer.size, bins)
        for (i in 0 until fftCopyLen) {
            val re = fft[i * 2].toFloat()
            val im = fft[i * 2 + 1].toFloat()
            val magNorm = (hypot(re, im) * gain) / 255f
            val shaped = tanh(magNorm.toDouble() * 1.15).toFloat() * 255f
            fftBuffer[i] = shaped.coerceIn(0f, 255f).toInt().toByte()
        }

        fun bandEnergy(startBin: Int, endBin: Int): Float {
            val s = max(1, startBin)
            val e = min(bins - 1, endBin)
            if (e < s) return 0f
            var sumSq = 0.0
            var peak = 0f
            var count = 0
            for (i in s..e) {
                val re = fft[i * 2].toFloat()
                val im = fft[i * 2 + 1].toFloat()
                val mag = hypot(re, im)
                sumSq += (mag * mag).toDouble()
                if (mag > peak) peak = mag
                count++
            }
            if (count == 0) return 0f
            val rms = (sqrt(sumSq / count) / 128.0).toFloat()
            val peakNorm = peak / 128f
            val blended = softKnee((rms * 0.65f + peakNorm * 0.35f) * gain, ceiling = 1.45f)
            // Visualizer FFT magnitudes are often numerically small even for audible
            // programme material. Expand the useful musical range while keeping the
            // noise floor quiet, so ordinary listening produces visible movement.
            if (blended <= 0.018f) return 0f
            return ((blended - 0.018f) / 0.62f).coerceAtLeast(0f).pow(0.72f).coerceAtMost(1.55f)
        }

        val rawBass = bandEnergy(1, bins / 8)
        val rawMid = bandEnergy(bins / 8, bins / 2)
        val rawHigh = bandEnergy(bins / 2, bins - 1)

        // Fast attack and musical release: transients feel immediate without jittering
        // every preset continuously. Each band keeps its own envelope and character.
        fun follow(current: Float, target: Float, attack: Float, release: Float): Float {
            val coefficient = if (target > current) attack else release
            return current + (target - current) * coefficient
        }
        bass = follow(bass, rawBass * 1.18f, 0.62f, 0.105f).coerceAtMost(1.6f)
        mid = follow(mid, rawMid * 1.12f, 0.46f, 0.095f).coerceAtMost(1.55f)
        high = follow(high, rawHigh * 1.24f, 0.56f, 0.16f).coerceAtMost(1.65f)
        smoothedBassEnv = follow(smoothedBassEnv, bass, 0.22f, 0.045f)
        val energy = bass * 0.52f + mid * 0.30f + high * 0.18f
        val delta = energy - prevEnergy
        prevEnergy = energy
        val transient = (delta - 0.006f).coerceAtLeast(0f) * 13.0f
        beat = if (transient > beat) follow(beat, transient.coerceAtMost(1.25f), 0.78f, 0.22f)
               else follow(beat, 0f, 0.0f, 0.075f)

        // Track pulse spacing over several beats so animation speed follows actual tempo
        // changes rather than merely getting faster whenever the music gets louder.
        val tempoPulseHigh = beat >= 0.42f
        val pulseNowMs = SystemClock.elapsedRealtime()
        if (tempoPulseHigh && !previousTempoBeatHigh) {
            if (lastTempoPulseMs > 0L) {
                val interval = pulseNowMs - lastTempoPulseMs
                if (interval in 300L..1500L) {
                    tempoIntervalsMs[tempoIntervalCursor] = interval
                    tempoIntervalCursor = (tempoIntervalCursor + 1) % tempoIntervalsMs.size
                    tempoIntervalCount = (tempoIntervalCount + 1).coerceAtMost(tempoIntervalsMs.size)
                    var total = 0L
                    for (i in 0 until tempoIntervalCount) total += tempoIntervalsMs[i]
                    val averageMs = total.toFloat() / tempoIntervalCount
                    val measuredBpm = (60_000f / averageMs).coerceIn(40f, 200f)
                    tempoBpm += (measuredBpm - tempoBpm) * 0.22f
                    tempoConfidence = (tempoIntervalCount / 4f).coerceIn(0f, 1f)
                }
            }
            lastTempoPulseMs = pulseNowMs
        }
        previousTempoBeatHigh = tempoPulseHigh
        if (lastTempoPulseMs > 0L && pulseNowMs - lastTempoPulseMs > 2800L) {
            tempoConfidence = (tempoConfidence - 0.012f).coerceAtLeast(0f)
            if (tempoConfidence == 0f) lastTempoPulseMs = 0L
        }

        if (energy > 0.018f) {
            lastActiveAudioMs = SystemClock.elapsedRealtime()
            if (statusText != "Active") statusText = "Active"
            if (isNoAudio) setNoAudioState(false)
        }
    }

    private fun setNoAudioState(noAudio: Boolean) {
        if (isNoAudio == noAudio) return
        isNoAudio = noAudio
        if (noAudio) statusText = "No Audio"
        onNoAudioStateChanged?.invoke(noAudio)
        onNoAudioChanged?.invoke(noAudio)
    }
}
