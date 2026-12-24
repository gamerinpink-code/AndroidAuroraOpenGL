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
import android.view.GestureDetector
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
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
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var audioEngine: AudioEngine
    private lateinit var glView: AuroraGLSurfaceView
    private lateinit var hudLabel: TextView
    private lateinit var noAudioBanner: TextView
    private lateinit var nowPlayingCard: LinearLayout
    private lateinit var albumArtView: ImageView
    private lateinit var trackTitleView: TextView
    private lateinit var trackArtistView: TextView
    private lateinit var splashOverlay: FrameLayout
    private lateinit var gestureDetector: GestureDetector

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("aurora_gl_prefs", MODE_PRIVATE) }
    private var presetIdx = 0
    private var paletteIdx = 0
    private var gainValue = 1.0f
    private var slideshowEnabled = false
    private var longPressHandled = false
    private var lastInputWasTouch = false

    // Gain steps cycled with short press of OK / Center button or Double Tap
    private val gainSteps = floatArrayOf(0.6f, 0.9f, 1.2f, 1.5f, 1.8f, 2.2f)
    private val slideshowIntervalMs = 120_000L // 2 minutes

    private val slideshowRunnable = object : Runnable {
        override fun run() {
            if (slideshowEnabled) {
                presetIdx = (presetIdx + 1) % Presets.ALL.size
                paletteIdx = prefs.getInt("palette_for_$presetIdx", 0).coerceIn(0, Presets.PALETTES.lastIndex)
                applySelection(showBanner = true)
                mainHandler.postDelayed(this, slideshowIntervalMs)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        audioEngine = AudioEngine()
        glView = AuroraGLSurfaceView(this, audioEngine)
        setupTouchControls()

        presetIdx = prefs.getInt("last_preset", 0).coerceIn(0, Presets.ALL.lastIndex)
        paletteIdx = prefs.getInt("palette_for_$presetIdx", 0).coerceIn(0, Presets.PALETTES.lastIndex)
        val savedGain = prefs.getFloat("audio_gain", 1.0f)
        gainValue = savedGain.coerceIn(0.6f, 2.2f)
        if (savedGain != gainValue) {
            prefs.edit().putFloat("audio_gain", gainValue).apply()
        }
        slideshowEnabled = prefs.getBoolean("slideshow_enabled", false)
        audioEngine.gain = gainValue

        // Transparent, borderless HUD label with crisp drop shadow
        hudLabel = TextView(this).apply {
            setTextColor(Color.WHITE)
            background = null
            setShadowLayer(8f, 0f, 2f, Color.argb(230, 0, 0, 0))
            setPadding(16, 12, 16, 12)
            textSize = 17f
            alpha = 0f
        }

        // Transparent, borderless centered "NO AUDIO DETECTED" banner
        noAudioBanner = TextView(this).apply {
            text = "NO AUDIO DETECTED"
            setTextColor(Color.argb(220, 255, 255, 255))
            background = null
            setShadowLayer(10f, 0f, 2f, Color.argb(230, 0, 0, 0))
            textSize = 19f
            letterSpacing = 0.12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            alpha = 0f
        }

        audioEngine.onNoAudioStateChanged = { isSilent ->
            runOnUiThread {
                noAudioBanner.animate().cancel()
                noAudioBanner.animate()
                    .alpha(if (isSilent) 1f else 0f)
                    .setDuration(400)
                    .start()
            }
        }

        albumArtView = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                setColor(Color.argb(180, 20, 24, 36))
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
            setShadowLayer(8f, 0f, 2f, Color.argb(230, 0, 0, 0))
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        trackArtistView = TextView(this).apply {
            setTextColor(Color.argb(230, 210, 230, 240))
            setShadowLayer(8f, 0f, 2f, Color.argb(230, 0, 0, 0))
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

        // Transparent, borderless Now Playing overlay (auto-fades after 5 seconds)
        nowPlayingCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = null
            setPadding(8, 8, 16, 8)
            alpha = 0f
            addView(albumArtView, LinearLayout.LayoutParams(96, 96).apply {
                marginEnd = 22
            })
            addView(textColumn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        // Sleek, dark OLED AoM Splash Screen (1.8 seconds on launch)
        val aomTitle = TextView(this).apply {
            text = "AoM"
            setTextColor(Color.WHITE)
            textSize = 72f
            letterSpacing = 0.22f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            gravity = Gravity.CENTER
            setShadowLayer(28f, 0f, 0f, Color.argb(220, 180, 70, 255))
        }
        val aomSub = TextView(this).apply {
            text = "AURORA VISUALISER"
            setTextColor(Color.argb(185, 220, 200, 255))
            textSize = 14f
            letterSpacing = 0.45f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 0)
        }
        val splashColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(aomTitle)
            addView(aomSub)
        }
        splashOverlay = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            alpha = 1f
            addView(splashColumn, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ))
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
            addView(noAudioBanner, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ))
            addView(hudLabel, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                setMargins(48, 0, 0, 44)
            })
            addView(splashOverlay, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        setContentView(root)

        NowPlayingBus.listener = { track ->
            runOnUiThread { showNowPlayingBanner(track) }
        }
        NowPlayingBus.currentTrack?.let { showNowPlayingBanner(it) }

        ensurePermissions()
        applySelection(showBanner = false)

        // Smoothly fade out the AoM splash screen after 1.8s
        mainHandler.postDelayed({
            splashOverlay.animate()
                .alpha(0f)
                .setDuration(600)
                .withEndAction {
                    splashOverlay.visibility = View.GONE
                    applySelection(showBanner = true)
                }
                .start()
        }, 1800L)

        if (slideshowEnabled) {
            mainHandler.postDelayed(slideshowRunnable, slideshowIntervalMs)
        }
    }

    private fun setupTouchControls() {
        val density = resources.displayMetrics.density
        val minSwipeDist = 52f * density
        val minSwipeVel = 120f * density

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                lastInputWasTouch = true
                applySelection(showBanner = true)
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                lastInputWasTouch = true
                cycleGain()
                return true
            }

            override fun onLongPress(e: MotionEvent) {
                lastInputWasTouch = true
                toggleSlideshow()
            }

            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val dx = e2.x - e1.x
                val dy = e2.y - e1.y

                if (abs(dx) > abs(dy)) {
                    if (abs(dx) >= minSwipeDist && abs(velocityX) >= minSwipeVel) {
                        lastInputWasTouch = true
                        if (dx < 0f) nextPreset() else prevPreset()
                        return true
                    }
                } else {
                    if (abs(dy) >= minSwipeDist && abs(velocityY) >= minSwipeVel) {
                        lastInputWasTouch = true
                        if (dy < 0f) nextPalette() else prevPalette()
                        return true
                    }
                }
                return false
            }
        })

        glView.isFocusable = true
        glView.isFocusableInTouchMode = true
        glView.setOnTouchListener { _, event ->
            if (::splashOverlay.isInitialized && splashOverlay.visibility == View.VISIBLE) {
                return@setOnTouchListener false
            }
            gestureDetector.onTouchEvent(event)
            true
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
            }, 2400L)
        }
    }

    private fun nextPreset() {
        presetIdx = (presetIdx + 1) % Presets.ALL.size
        paletteIdx = prefs.getInt("palette_for_$presetIdx", 0).coerceIn(0, Presets.PALETTES.lastIndex)
        applySelection(showBanner = true)
    }

    private fun prevPreset() {
        presetIdx = (presetIdx - 1 + Presets.ALL.size) % Presets.ALL.size
        paletteIdx = prefs.getInt("palette_for_$presetIdx", 0).coerceIn(0, Presets.PALETTES.lastIndex)
        applySelection(showBanner = true)
    }

    private fun nextPalette() {
        paletteIdx = (paletteIdx + 1) % Presets.PALETTES.size
        prefs.edit().putInt("palette_for_$presetIdx", paletteIdx).apply()
        applySelection(showBanner = true)
    }

    private fun prevPalette() {
        paletteIdx = (paletteIdx - 1 + Presets.PALETTES.size) % Presets.PALETTES.size
        prefs.edit().putInt("palette_for_$presetIdx", paletteIdx).apply()
        applySelection(showBanner = true)
    }

    private fun cycleGain() {
        val nextStep = gainSteps.firstOrNull { it > gainValue + 0.05f } ?: gainSteps.first()
        gainValue = nextStep
        audioEngine.gain = gainValue
        prefs.edit().putFloat("audio_gain", gainValue).apply()
        applySelection(showBanner = true)
    }

    private fun toggleSlideshow() {
        slideshowEnabled = !slideshowEnabled
        prefs.edit().putBoolean("slideshow_enabled", slideshowEnabled).apply()
        mainHandler.removeCallbacks(slideshowRunnable)
        if (slideshowEnabled) {
            mainHandler.postDelayed(slideshowRunnable, slideshowIntervalMs)
        }
        applySelection(showBanner = true)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                audioEngine.start()
                applySelection(showBanner = true)
            }
            promptNotificationAccessIfNeeded()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                lastInputWasTouch = false
                nextPreset()
                return true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                lastInputWasTouch = false
                prevPreset()
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                lastInputWasTouch = false
                nextPalette()
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                lastInputWasTouch = false
                prevPalette()
                return true
            }
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER -> {
                if (event?.repeatCount == 0) {
                    longPressHandled = false
                    event.startTracking()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyLongPress(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            lastInputWasTouch = false
            longPressHandled = true
            toggleSlideshow()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (!longPressHandled) {
                lastInputWasTouch = false
                cycleGain()
            }
            longPressHandled = false
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun applySelection(showBanner: Boolean) {
        glView.renderer.activePresetIndex = presetIdx
        glView.renderer.activePaletteIndex = paletteIdx
        prefs.edit().putInt("last_preset", presetIdx).apply()

        if (showBanner && ::hudLabel.isInitialized) {
            val pName = Presets.ALL[presetIdx].name
            val cName = Presets.PALETTES[paletteIdx].name
            val gainStr = String.format(Locale.US, "%.1fx", gainValue)
            val slideStr = if (slideshowEnabled) "Auto-Cycle: ON" else "Auto-Cycle: OFF"
            val controlsHint = if (lastInputWasTouch) {
                "Swipe \u25C0\u25B6 Preset   Swipe \u25B2\u25BC Color   Tap HUD   2\u00D7Tap Gain   Hold Auto-Cycle"
            } else {
                "\u25C0 \u25B6 Preset   \u25B2 \u25BC Color   OK Cycle Gain   Hold OK Auto-Cycle"
            }

            hudLabel.text =
                "Preset: $pName  \u2022  Palette: $cName  \u2022  Gain: $gainStr  \u2022  $slideStr  (${audioEngine.statusText})\n$controlsHint"
            hudLabel.animate().cancel()
            hudLabel.alpha = 1f
            hudLabel.animate().alpha(0f).setStartDelay(3000).setDuration(500).start()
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
        if (slideshowEnabled) {
            mainHandler.removeCallbacks(slideshowRunnable)
            mainHandler.postDelayed(slideshowRunnable, slideshowIntervalMs)
        }
    }

    override fun onPause() {
        mainHandler.removeCallbacksAndMessages(null)
        audioEngine.stop()
        glView.onPause()
        super.onPause()
    }
}
