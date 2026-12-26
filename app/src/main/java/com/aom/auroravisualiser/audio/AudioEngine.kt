package com.aom.auroravisualiser.audio

import android.media.audiofx.Visualizer
import android.os.SystemClock
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * AudioEngine for AuroraVisualiser.
 *
 * Preserves full compatibility with MainActivity and AuroraGLRenderer while fixing:
 * 1. First-run NO AUDIO DETECTED banner: gates silence detection behind visualizer != null
 *    so permission dialogs do not trigger false silence.
 * 2. Adds a 1000ms grace period on start() so initial zero-filled Visualizer buffers
 *    do not prematurely trip the no-audio banner.
 */
class AudioEngine {

    private var visualizer: Visualizer? = null
    private var callbackActive: Boolean = false

    private var lastTickNs: Long = System.nanoTime()
    private var lastActiveAudioMs: Long = SystemClock.elapsedRealtime()
    private val silenceTimeoutMs: Long = 2800L

    var gain: Float = 1.0f
        set(value) {
            field = value.coerceIn(0.1f, 3.0f)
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

    private var prevEnergy: Float = 0f
    private var onNoAudioChanged: ((Boolean) -> Unit)? = null

    fun setOnNoAudioChangedListener(listener: ((Boolean) -> Unit)?) {
        onNoAudioChanged = listener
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
            val centered = ((waveform[i].toInt() and 0xFF) - 128) * gain
            waveformBuffer[i] = (centered + 128f).coerceIn(0f, 255f).toInt().toByte()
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
            val mag = (hypot(re, im) * gain).coerceIn(0f, 255f)
            fftBuffer[i] = mag.toInt().toByte()
        }

        fun bandAvg(startBin: Int, endBin: Int): Float {
            val s = max(1, startBin)
            val e = min(bins - 1, endBin)
            if (e < s) return 0f
            var acc = 0f
            var count = 0
            for (i in s..e) {
                val re = fft[i * 2].toFloat()
                val im = fft[i * 2 + 1].toFloat()
                acc += hypot(re, im)
                count++
            }
            return if (count > 0) ((acc / count) / 128f) * gain else 0f
        }

        val rawBass = bandAvg(1, bins / 8).coerceIn(0f, 1.5f)
        val rawMid = bandAvg(bins / 8, bins / 2).coerceIn(0f, 1.5f)
        val rawHigh = bandAvg(bins / 2, bins - 1).coerceIn(0f, 1.5f)

        bass = bass * 0.72f + rawBass * 0.28f
        mid = mid * 0.75f + rawMid * 0.25f
        high = high * 0.78f + rawHigh * 0.22f
        smoothedBassEnv = smoothedBassEnv * 0.90f + bass * 0.10f

        val energy = bass * 0.65f + mid * 0.25f + high * 0.10f
        val delta = energy - prevEnergy
        prevEnergy = energy
        beat = if (delta > 0.06f) min(1f, beat * 0.6f + delta * 4.5f) else max(0f, beat * 0.88f)

        if (energy > 0.025f) {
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
