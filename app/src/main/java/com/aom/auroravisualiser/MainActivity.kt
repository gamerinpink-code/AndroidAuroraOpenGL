package com.aom.auroravisualiser

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.aom.auroravisualiser.audio.AudioEngine
import com.aom.auroravisualiser.gl.AuroraGLSurfaceView
import com.aom.auroravisualiser.gl.Presets
import com.aom.auroravisualiser.media.NowPlayingBus
import com.aom.auroravisualiser.media.NowPlayingListenerService
import com.aom.auroravisualiser.media.TrackInfo
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var audioEngine: AudioEngine
    private lateinit var glView: AuroraGLSurfaceView
    private lateinit var hudLabel: TextView
    private lateinit var nowPlayingOverlay: TextView

    private val prefs by lazy { getSharedPreferences("aurora_gl_prefs", MODE_PRIVATE) }
    private var presetIdx = 0
    private var paletteIdx = 0
    private var gainValue = 1.2f
    private var nowPlayingEnabled = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        audioEngine = AudioEngine()
        glView = AuroraGLSurfaceView(this, audioEngine)

        presetIdx = prefs.getInt("last_preset", 0).coerceIn(0, Presets.ALL.lastIndex)
        paletteIdx = prefs.getInt("palette_for_$presetIdx", 0).coerceIn(0, Presets.PALETTES.lastIndex)
        gainValue = prefs.getFloat("audio_gain", 1.2f).coerceIn(0.2f, 4.0f)
        nowPlayingEnabled = prefs.getBoolean("now_playing_enabled", true)
        audioEngine.gain = gainValue

        hudLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.argb(175, 10, 12, 18))
                cornerRadius = 18f
                setStroke(2, Color.argb(90, 255, 255, 255))
            }
            setPadding(36, 22, 36, 22)
            textSize = 17f
            alpha = 0f
        }

        nowPlayingOverlay = TextView(this).apply {
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.argb(185, 8, 10, 16))
                cornerRadius = 20f
                setStroke(2, Color.argb(110, 80, 240, 200))
            }
            setPadding(36, 20, 40, 20)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            alpha = 0f
        }

        val root = FrameLayout(this).apply {
            addView(glView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(nowPlayingOverlay, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(48, 44, 0, 0)
            })
            addView(hudLabel, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                setMargins(48, 0, 0, 44)
            })
        }
        setContentView(root)

        applySelection(showBanner = true)

        NowPlayingBus.listener = { track ->
            runOnUiThread { showNowPlayingBanner(track) }
        }
        NowPlayingBus.currentTrack?.let { showNowPlayingBanner(it) }

        ensureAudioPermission()
    }

    private fun showNowPlayingBanner(track: TrackInfo) {
        if (!nowPlayingEnabled || !::nowPlayingOverlay.isInitialized) return
        val subtitle = if (track.artist.isNotBlank()) "\n${track.artist}" else ""
        nowPlayingOverlay.text = "♪  ${track.title}$subtitle"
        nowPlayingOverlay.animate().cancel()
        nowPlayingOverlay.alpha = 1f
        nowPlayingOverlay.animate().alpha(0f).setStartDelay(5000).setDuration(600).start()
    }

    private fun isNotificationAccessGranted(): Boolean {
        val enabledListeners = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val cn = ComponentName(this, NowPlayingListenerService::class.java).flattenToString()
        return enabledListeners.contains(cn)
    }

    private fun toggleNowPlayingOption() {
        if (!isNotificationAccessGranted()) {
            nowPlayingEnabled = true
            prefs.edit().putBoolean("now_playing_enabled", true).apply()
            hudLabel.text = "Grant 'Notification Access' for AuroraVisualiser to read active media tracks..."
            hudLabel.animate().cancel()
            hudLabel.alpha = 1f
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
            }
            return
        }

        nowPlayingEnabled = !nowPlayingEnabled
        prefs.edit().putBoolean("now_playing_enabled", nowPlayingEnabled).apply()
        if (nowPlayingEnabled) {
            NowPlayingBus.currentTrack?.let { showNowPlayingBanner(it) }
        } else {
            nowPlayingOverlay.animate().cancel()
            nowPlayingOverlay.alpha = 0f
        }
        applySelection(showBanner = true)
    }

    private fun adjustGain(delta: Float) {
        gainValue = (gainValue + delta).coerceIn(0.2f, 4.0f)
        audioEngine.gain = gainValue
        prefs.edit().putFloat("audio_gain", gainValue).apply()
        applySelection(showBanner = true)
    }

    private fun ensureAudioPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            audioEngine.start()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            audioEngine.start()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                presetIdx = (presetIdx + 1) % Presets.ALL.size
                paletteIdx = prefs.getInt("palette_for_$presetIdx", 0).coerceIn(0, Presets.PALETTES.lastIndex)
                applySelection(showBanner = true)
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                presetIdx = (presetIdx - 1 + Presets.ALL.size) % Presets.ALL.size
                paletteIdx = prefs.getInt("palette_for_$presetIdx", 0).coerceIn(0, Presets.PALETTES.lastIndex)
                applySelection(showBanner = true)
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                paletteIdx = (paletteIdx + 1) % Presets.PALETTES.size
                prefs.edit().putInt("palette_for_$presetIdx", paletteIdx).apply()
                applySelection(showBanner = true)
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                paletteIdx = (paletteIdx - 1 + Presets.PALETTES.size) % Presets.PALETTES.size
                prefs.edit().putInt("palette_for_$presetIdx", paletteIdx).apply()
                applySelection(showBanner = true)
                return true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_CHANNEL_UP,
            KeyEvent.KEYCODE_PLUS,
            KeyEvent.KEYCODE_NUMPAD_ADD -> {
                adjustGain(+0.2f)
                return true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_CHANNEL_DOWN,
            KeyEvent.KEYCODE_MINUS,
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> {
                adjustGain(-0.2f)
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_MENU -> {
                toggleNowPlayingOption()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun applySelection(showBanner: Boolean) {
        glView.renderer.activePresetIndex = presetIdx
        glView.renderer.activePaletteIndex = paletteIdx
        prefs.edit().putInt("last_preset", presetIdx).apply()

        if (showBanner && ::hudLabel.isInitialized) {
            val pName = Presets.ALL[presetIdx].name
            val cName = Presets.PALETTES[paletteIdx].name
            val gainStr = String.format(Locale.US, "%.1fx", gainValue)
            val trackStatus = if (!isNotificationAccessGranted()) "Setup" else if (nowPlayingEnabled) "ON" else "OFF"

            hudLabel.text =
                "Preset: $pName  •  Palette: $cName  •  Gain: $gainStr  •  Track Info: $trackStatus\n" +
                "◀ ▶ Preset   ▲ ▼ Color   CH+/CH- (FF/RW) Gain   OK Toggle Track Info"
            hudLabel.animate().cancel()
            hudLabel.alpha = 1f
            hudLabel.animate().alpha(0f).setStartDelay(3200).setDuration(500).start()
        }
    }

    override fun onResume() {
        super.onResume()
        glView.onResume()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            audioEngine.start()
        }
    }

    override fun onPause() {
        audioEngine.stop()
        glView.onPause()
        super.onPause()
    }
}
