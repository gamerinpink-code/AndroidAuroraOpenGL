package com.aom.auroravisualiser

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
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
    private lateinit var nowPlayingCard: LinearLayout
    private lateinit var albumArtView: ImageView
    private lateinit var trackTitleView: TextView
    private lateinit var trackArtistView: TextView
    private lateinit var noAudioBanner: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("aurora_gl_prefs", MODE_PRIVATE) }
    private var presetIdx = 0
    private var paletteIdx = 0
    private var gainValue = 1.0f

    // Gain steps cycled with the OK / Center button
    private val gainSteps = floatArrayOf(0.6f, 1.0f, 1.4f, 2.0f, 2.8f, 3.6f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        audioEngine = AudioEngine()
        glView = AuroraGLSurfaceView(this, audioEngine)

        presetIdx = prefs.getInt("last_preset", 0).coerceIn(0, Presets.ALL.lastIndex)
        paletteIdx = prefs.getInt("palette_for_$presetIdx", 0).coerceIn(0, Presets.PALETTES.lastIndex)
        gainValue = prefs.getFloat("audio_gain", 1.0f).coerceIn(0.2f, 4.0f)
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

        albumArtView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                setColor(Color.argb(220, 20, 24, 36))
                cornerRadius = 14f
            }
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, 14f)
                }
            }
            visibility = View.GONE
        }

        trackTitleView = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        trackArtistView = TextView(this).apply {
            setTextColor(Color.argb(210, 195, 225, 235))
            textSize = 15f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            addView(trackTitleView)
            addView(trackArtistView)
        }

        nowPlayingCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.argb(195, 8, 10, 16))
                cornerRadius = 22f
            }
            setPadding(24, 18, 36, 18)
            alpha = 0f
            addView(albumArtView, LinearLayout.LayoutParams(96, 96).apply {
                marginEnd = 22
            })
            addView(textColumn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        noAudioBanner = TextView(this).apply {
            text = "NO AUDIO DETECTED"
            setTextColor(Color.argb(235, 255, 255, 255))
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            background = GradientDrawable().apply {
                setColor(Color.argb(190, 8, 10, 16))
                cornerRadius = 18f
            }
            setPadding(40, 22, 40, 22)
            alpha = 0f
            visibility = View.GONE
        }

        val root = FrameLayout(this).apply {
            addView(glView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(nowPlayingCard, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                setMargins(48, 44, 48, 0)
            })
            addView(hudLabel, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                setMargins(48, 0, 0, 44)
            })
            addView(noAudioBanner, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ))
        }
        setContentView(root)

        applySelection(showBanner = true)

        audioEngine.onNoAudioStateChanged = { noAudio ->
            runOnUiThread { setNoAudioBannerVisible(noAudio) }
        }

        NowPlayingBus.listener = { track ->
            runOnUiThread { showNowPlayingBanner(track) }
        }
        NowPlayingBus.currentTrack?.let { showNowPlayingBanner(it) }

        ensurePermissions()
    }

    private fun setNoAudioBannerVisible(show: Boolean) {
        if (!::noAudioBanner.isInitialized) return
        noAudioBanner.animate().cancel()
        if (show) {
            noAudioBanner.visibility = View.VISIBLE
            noAudioBanner.animate().alpha(1f).setDuration(300).start()
        } else {
            noAudioBanner.animate().alpha(0f).setDuration(250).withEndAction {
                noAudioBanner.visibility = View.GONE
            }.start()
        }
    }

    private fun showNowPlayingBanner(track: TrackInfo) {
        if (!::nowPlayingCard.isInitialized) return
        trackTitleView.text = "\u266A  ${track.title}"
        if (track.artist.isNotBlank()) {
            trackArtistView.text = track.artist
            trackArtistView.visibility = View.VISIBLE
        } else {
            trackArtistView.visibility = View.GONE
        }

        if (track.albumArt != null) {
            albumArtView.setImageBitmap(track.albumArt)
            albumArtView.visibility = View.VISIBLE
        } else {
            albumArtView.visibility = View.GONE
        }

        nowPlayingCard.animate().cancel()
        nowPlayingCard.alpha = 1f
        nowPlayingCard.animate().alpha(0f).setStartDelay(5000).setDuration(600).start()
    }

    private fun isNotificationAccessGranted(): Boolean {
        val enabledListeners = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val cn = ComponentName(this, NowPlayingListenerService::class.java).flattenToString()
        return enabledListeners.contains(cn)
    }

    private fun ensurePermissions() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            audioEngine.start()
            promptNotificationAccessIfNeeded()
        } else {
            // Request RECORD_AUDIO first WITHOUT immediately launching Settings over the dialog!
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }
    }

    private fun promptNotificationAccessIfNeeded() {
        if (!isNotificationAccessGranted() && !prefs.getBoolean("prompted_notif_access", false)) {
            prefs.edit().putBoolean("prompted_notif_access", true).apply()
            mainHandler.postDelayed({
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (_: Exception) {
                }
            }, 650L)
        }
    }

    private fun cycleGain() {
        val nextStep = gainSteps.firstOrNull { it > gainValue + 0.05f } ?: gainSteps.first()
        gainValue = nextStep
        audioEngine.gain = gainValue
        prefs.edit().putFloat("audio_gain", gainValue).apply()
        applySelection(showBanner = true)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                // Retry Visualizer binding slightly after audio focus returns from permission dialog
                audioEngine.start()
            }
            promptNotificationAccessIfNeeded()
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
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> {
                cycleGain()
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

            hudLabel.text =
                "Preset: $pName  \u2022  Palette: $cName  \u2022  Gain: $gainStr  (${audioEngine.statusText})\n" +
                "\u25C0 \u25B6 Preset   \u25B2 \u25BC Color   OK Cycle Gain"
            hudLabel.animate().cancel()
            hudLabel.alpha = 1f
            hudLabel.animate().alpha(0f).setStartDelay(2800).setDuration(500).start()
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
        mainHandler.removeCallbacksAndMessages(null)
        audioEngine.stop()
        glView.onPause()
        super.onPause()
    }
}
