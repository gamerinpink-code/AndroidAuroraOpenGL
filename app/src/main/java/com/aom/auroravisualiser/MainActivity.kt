package com.aom.auroravisualiser

import android.Manifest
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.aom.auroravisualiser.audio.AudioEngine
import com.aom.auroravisualiser.gl.AuroraGLSurfaceView
import com.aom.auroravisualiser.gl.Presets
import com.aom.auroravisualiser.media.NowPlayingBus
import com.aom.auroravisualiser.media.NowPlayingListenerService
import com.aom.auroravisualiser.media.TrackInfo
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private companion object {
        const val HUD_LOG_TAG = "AuroraHUD"
    }

    private lateinit var rootLayout: FrameLayout
    private lateinit var audioEngine: AudioEngine
    private lateinit var glView: AuroraGLSurfaceView
    private lateinit var hudLabel: TextView
    private lateinit var fleetIdentityLabel: FleetIdentityHudView
    private lateinit var hudPopupRoot: FrameLayout
    private lateinit var hudPopupText: TextView
    private lateinit var hudPopup: PopupWindow
    private lateinit var noAudioBanner: TextView
    private lateinit var nowPlayingCard: LinearLayout
    private lateinit var albumArtView: ImageView
    private lateinit var textColumn: LinearLayout
    private lateinit var trackTitleView: TextView
    private lateinit var trackArtistView: TextView
    private lateinit var splashOverlay: SplashOverlayView
    private lateinit var startupCurtain: View
    private lateinit var gestureDetector: GestureDetector

    // v31 translucent OLED control panel overlay (touch + TV D-pad friendly)
    private lateinit var controlBackdrop: FrameLayout
    private lateinit var controlCard: LinearLayout
    private lateinit var controlStatusText: TextView
    private lateinit var controlGainReadout: TextView
    private lateinit var btnPrevTrack: TextView
    private lateinit var btnPlayPause: TextView
    private lateinit var btnNextTrack: TextView
    private lateinit var btnPrevPreset: TextView
    private lateinit var btnNextPreset: TextView
    private lateinit var btnPrevPalette: TextView
    private lateinit var btnNextPalette: TextView
    private lateinit var btnGainDown: TextView
    private lateinit var btnGainUp: TextView
    private lateinit var btnSlideshow: TextView
    private lateinit var btnClosePanel: TextView
    private var controlPanelOpen = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("aurora_gl_prefs", MODE_PRIVATE) }
    private var presetIdx = 0
    private var lastTrackKey: String? = null
    private var paletteIdx = 0
    private var gainValue = 0.8f
    private var slideshowEnabled = false
    private var longPressHandled = false
    private var lastInputWasTouch = false
    private var hudAnimToken = 0
    private var usingPopupFallback = false
    private var postSplashHudPending = false
    private var postSplashHudShownAtMs = 0L

    // 2-stage splash & permission lifecycle state (Mic -> Notification Access -> 1.25s hold)
    private var isActivityResumed = false
    private var permissionDialogActive = false
    private var pausedForPermission = false
    private var waitingForNotifSettings = false
    private var pausedForNotifSettings = false
    private var notifSettingsLaunched = false
    private var notifSettingsLaunchScheduled = false
    private var splashDone = false
    private var splashDismissing = false
    private var splashDismissScheduled = false
    private var splashResumeImmediate = false
    private var splashPostPermMode = false
    private var splashResumeTickMs = 0L
    private var splashActiveElapsedMs = 0L
    private var splashMinAfterPermMs = 0L
    @Volatile private var rendererFirstFrameReady = false

    private val splashDurationMs = 2650L
    private val splashPostPermHoldMs = 1250L
    private val splashFadeMs = 650L
    private val postSplashHudHoldMs = 5000L
    private val hudHoldMs = 5000L
    private val hudFadeMs = 600L
    private val controlPanelAutoHideMs = 8000L

    // Expanded v31 gain steps up to 5.0x (paired with soft-knee tanh limiting in AudioEngine)
    private val gainSteps = floatArrayOf(0.2f, 0.4f, 0.6f, 0.8f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f, 5.0f)
    private val slideshowIntervalMs = 120_000L // 2 minutes

    private val nowPlayingListener: (TrackInfo) -> Unit = { track ->
        runOnUiThread { showNowPlayingBanner(track) }
    }

    private val playbackStateListener: (Boolean) -> Unit = { _ ->
        runOnUiThread { updateControlPanelState() }
    }

    private val controlPanelAutoHideRunnable = Runnable {
        if (controlPanelOpen) {
            hideControlPanel()
        }
    }

    private val splashDismissRunnable = Runnable {
        splashDismissScheduled = false
        dismissSplash(quick = false)
    }

    private val splashFinishFallbackRunnable = Runnable {
        Log.d(HUD_LOG_TAG, "splashFinishFallbackRunnable triggered")
        finishSplash()
    }

    private val hudHideRunnable = Runnable {
        val token = hudAnimToken
        if (::fleetIdentityLabel.isInitialized && fleetIdentityLabel.visibility == View.VISIBLE) {
            fleetIdentityLabel.animate().cancel()
            fleetIdentityLabel.animate().alpha(0f).setDuration(hudFadeMs).withEndAction {
                if (hudAnimToken == token) {
                    fleetIdentityLabel.alpha = 0f
                    fleetIdentityLabel.visibility = View.GONE
                }
            }.start()
        }
        if (!usingPopupFallback && ::hudPopup.isInitialized && hudPopup.isShowing) {
            hudPopupText.animate().cancel()
            hudPopupText.animate()
                .alpha(0f)
                .setDuration(hudFadeMs)
                .withEndAction {
                    if (hudAnimToken == token) {
                        dismissHudPopupSafe()
                    }
                }
                .start()
        } else if (::hudLabel.isInitialized) {
            hudLabel.animate().cancel()
            hudLabel.animate()
                .alpha(0f)
                .setDuration(hudFadeMs)
                .withEndAction {
                    if (hudAnimToken == token) {
                        hudLabel.alpha = 0f
                        hudLabel.visibility = View.GONE
                    }
                }
                .start()
        }
    }

    private val notifPromptRunnable = Runnable {
        notifSettingsLaunchScheduled = false
        if (!isActivityResumed || isFinishing || isDestroyed) return@Runnable
        if (shouldPromptNotificationAccess()) {
            prefs.edit().putBoolean("prompted_notif_access", true).apply()
            notifSettingsLaunched = true
            try {
                val component = ComponentName(this, NowPlayingListenerService::class.java)
                val detailIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).apply {
                        putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component)
                    }
                } else {
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                }
                startActivity(detailIntent)
            } catch (_: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                } catch (_: Exception) {
                    completePermissionsAndHoldSplash()
                }
            }
        } else if (!splashDone && waitingForNotifSettings) {
            completePermissionsAndHoldSplash()
        }
    }

    private fun defaultPaletteFor(idx: Int): Int =
        if (idx == Presets.NEON_CITY_PRESET_INDEX) Presets.NEON_CITY_DEFAULT_PALETTE_INDEX else 0

    private val slideshowRunnable = object : Runnable {
        override fun run() {
            if (slideshowEnabled) {
                presetIdx = (presetIdx + 1) % Presets.ALL.size
                paletteIdx = prefs.getInt("palette_for_$presetIdx", defaultPaletteFor(presetIdx)).coerceIn(0, Presets.PALETTES.lastIndex)
                applySelection(showBanner = !controlPanelOpen)
                mainHandler.postDelayed(this, slideshowIntervalMs)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        audioEngine = AudioEngine()
        glView = AuroraGLSurfaceView(this, audioEngine).apply {
            // Render one prepared frame behind the startup sequence, then animate continuously.
            renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
        }
        glView.renderer.onFirstFrameReady = {
            mainHandler.post {
                rendererFirstFrameReady = true
                scheduleSplashDismissIfReady()
            }
        }
        lastInputWasTouch = !isTelevisionDevice()
        setupTouchControls()

        if (!prefs.getBoolean("neon_city_v29_default_palette", false)) {
            prefs.edit()
                .putInt("palette_for_${Presets.NEON_CITY_PRESET_INDEX}", Presets.NEON_CITY_DEFAULT_PALETTE_INDEX)
                .putBoolean("neon_city_v29_default_palette", true)
                .apply()
        }
        presetIdx = prefs.getInt("last_preset", 0).coerceIn(0, Presets.ALL.lastIndex)
        paletteIdx = prefs.getInt("palette_for_$presetIdx", defaultPaletteFor(presetIdx)).coerceIn(0, Presets.PALETTES.lastIndex)
        val savedGain = prefs.getFloat("audio_gain", 0.8f)
        gainValue = savedGain.coerceIn(0.2f, 5.0f)
        if (savedGain != gainValue) {
            prefs.edit().putFloat("audio_gain", gainValue).apply()
        }
        slideshowEnabled = prefs.getBoolean("slideshow_enabled", false)
        audioEngine.gain = gainValue

        // In-window transparent, borderless fallback HUD (used only if PopupWindow fails)
        hudLabel = createHudTextView().apply {
            alpha = 0f
            visibility = View.GONE
        }

        // Dedicated non-focusable, non-touchable PopupWindow layer strictly above GLSurfaceView
        hudPopupText = createHudTextView().apply {
            alpha = 1f
            visibility = View.VISIBLE
        }
        hudPopupRoot = FrameLayout(this).apply {
            background = null
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
            addView(
                hudPopupText,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.START
                )
            )
        }
        hudPopup = PopupWindow(
            hudPopupRoot,
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        ).apply {
            isFocusable = false
            isTouchable = false
            isOutsideTouchable = false
            isClippingEnabled = false
            isAttachedInDecor = false
            animationStyle = 0
            elevation = 0f
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                setIsLaidOutInScreen(true)
            }
        }

        // Transparent, borderless centered "NO AUDIO DETECTED" banner
        noAudioBanner = TextView(this).apply {
            text = "AUDIO INPUT  /  WAITING"
            setTextColor(Color.rgb(168, 226, 245))
            background = GradientDrawable().apply {
                setColor(Color.argb(218, 4, 12, 25))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1).coerceAtLeast(1), Color.argb(190, 255, 166, 78))
            }
            setPadding(dp(12), dp(7), dp(12), dp(7))
            textSize = 11.5f
            letterSpacing = 0.07f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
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

        textColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(trackTitleView)
            addView(trackArtistView)
        }

        fleetIdentityLabel = FleetIdentityHudView(
            this,
            if (isTelevisionDevice()) dp(340) else dp(304),
            if (isTelevisionDevice()) dp(104) else dp(94)
        ).apply {
            visibility = View.GONE
            isClickable = true
            isFocusable = false
            setOnClickListener { changeFleetShip() }
        }

        // Transparent, borderless Now Playing overlay centered at the top (auto-fades after 5 seconds)
        nowPlayingCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = null
            setPadding(12, 8, 12, 8)
            alpha = 0f
            addView(albumArtView, LinearLayout.LayoutParams(96, 96).apply {
                marginEnd = 22
            })
            addView(textColumn, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        // Build v31 control panel overlay
        buildControlPanel()

        // Opaque black cover prevents the live renderer/HUD flashing through while
        // Android permission screens are opened and returned from. The animated AoM
        // splash itself is still shown only after the permission sequence has completed.
        startupCurtain = View(this).apply {
            setBackgroundColor(Color.BLACK)
            isClickable = true
            isFocusable = true
        }

        // Lightweight OLED AoM Splash Screen (pure #000000 background + ring + pre-baked glow)
        splashOverlay = SplashOverlayView(this).apply {
            alpha = 1f
            visibility = View.INVISIBLE
            setProgressTarget(splashDurationMs / 1000f)
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN &&
                    event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN)
                ) {
                    lastInputWasTouch = true
                }
                false
            }
            setOnClickListener {
                if (!permissionDialogActive && !waitingForNotifSettings && splashActiveElapsedMs >= 500L) {
                    dismissSplash(quick = true)
                }
            }
        }

        rootLayout = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(glView, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(nowPlayingCard, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply {
                setMargins(64, 44, 64, 0)
            })
            addView(noAudioBanner, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                val edge = if (isTelevisionDevice()) dp(42) else dp(14)
                setMargins(edge, edge, edge, 0)
            })
            addView(fleetIdentityLabel, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply {
                val hMargin = if (isTelevisionDevice()) dp(42) else dp(14)
                val tMargin = if (isTelevisionDevice()) dp(42) else dp(14)
                setMargins(hMargin, tMargin, hMargin, 0)
            })
            addView(hudLabel, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                val hMargin = if (isTelevisionDevice()) dp(48) else dp(24)
                val bMargin = if (isTelevisionDevice()) dp(40) else dp(32)
                setMargins(hMargin, 0, hMargin, bMargin)
            })
            addView(controlBackdrop, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(startupCurtain, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
            addView(splashOverlay, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        setContentView(rootLayout)
        hideSystemBars()
        updateHudLayoutMargins()

        NowPlayingBus.listener = nowPlayingListener
        NowPlayingBus.playbackStateListener = playbackStateListener
        NowPlayingBus.currentTrack?.let { showNowPlayingBanner(it) }

        applySelection(showBanner = false)
        updateControlPanelState()
        ensurePermissions()
    }

    private fun buildControlPanel() {
        val isTv = isTelevisionDevice()
        val padH = if (isTv) dp(22) else dp(16)
        val padV = if (isTv) dp(18) else dp(14)
        val rowGap = if (isTv) dp(10) else dp(8)

        controlStatusText = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = if (isTv) 16f else 13.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }

        controlGainReadout = TextView(this).apply {
            setTextColor(Color.rgb(130, 232, 255))
            textSize = if (isTv) 14f else 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(6), dp(8), dp(6))
            maxLines = 1
        }

        btnPrevTrack = createPanelButton("⏮ Prev") {
            NowPlayingBus.skipPrevious()
            resetControlPanelTimer()
        }
        btnPlayPause = createPanelButton("⏯ Play") {
            NowPlayingBus.togglePlayPause()
            resetControlPanelTimer()
        }
        btnNextTrack = createPanelButton("Next ⏭") {
            NowPlayingBus.skipNext()
            resetControlPanelTimer()
        }

        btnPrevPreset = createPanelButton("◀ Preset") {
            prevPreset(showHud = false)
            resetControlPanelTimer()
        }
        btnNextPreset = createPanelButton("Preset ▶") {
            nextPreset(showHud = false)
            resetControlPanelTimer()
        }
        btnPrevPalette = createPanelButton("◀ Color") {
            prevPalette(showHud = false)
            resetControlPanelTimer()
        }
        btnNextPalette = createPanelButton("Color ▶") {
            nextPalette(showHud = false)
            resetControlPanelTimer()
        }

        btnGainDown = createPanelButton("Gain −") {
            stepGain(-1)
            resetControlPanelTimer()
        }
        btnGainUp = createPanelButton("Gain +") {
            stepGain(1)
            resetControlPanelTimer()
        }
        btnSlideshow = createPanelButton("Auto: OFF") {
            toggleSlideshow(showHud = false)
            resetControlPanelTimer()
        }
        btnClosePanel = createPanelButton("Close") {
            hideControlPanel()
        }

        val mediaRow = createPanelRow(rowGap).apply {
            addView(btnPrevTrack, weightedParams(weight = 1f, endMargin = dp(6)))
            addView(btnPlayPause, weightedParams(weight = 1.25f, endMargin = dp(6)))
            addView(btnNextTrack, weightedParams(weight = 1f, endMargin = 0))
        }

        val presetPaletteRow = createPanelRow(rowGap).apply {
            addView(btnPrevPreset, weightedParams(weight = 1f, endMargin = dp(6)))
            addView(btnNextPreset, weightedParams(weight = 1f, endMargin = dp(6)))
            addView(btnPrevPalette, weightedParams(weight = 1f, endMargin = dp(6)))
            addView(btnNextPalette, weightedParams(weight = 1f, endMargin = 0))
        }

        val gainAutoRow = createPanelRow(0).apply {
            addView(btnGainDown, weightedParams(weight = 0.9f, endMargin = dp(4)))
            addView(controlGainReadout, weightedParams(weight = 0.9f, endMargin = dp(4)))
            addView(btnGainUp, weightedParams(weight = 0.9f, endMargin = dp(6)))
            addView(btnSlideshow, weightedParams(weight = 1.15f, endMargin = dp(6)))
            addView(btnClosePanel, weightedParams(weight = 0.85f, endMargin = 0))
        }

        controlCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(padH, padV, padH, padV)
            isClickable = true
            isFocusable = false
            background = GradientDrawable().apply {
                setColor(Color.argb(218, 9, 12, 20))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1).coerceAtLeast(1), Color.argb(85, 110, 215, 255))
            }
            addView(controlStatusText, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = rowGap
            })
            addView(mediaRow)
            addView(presetPaletteRow)
            addView(gainAutoRow)
        }

        controlBackdrop = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(96, 0, 0, 0))
            visibility = View.GONE
            alpha = 0f
            isClickable = true
            isFocusable = false
            setOnClickListener { hideControlPanel() }
            addView(
                controlCard,
                FrameLayout.LayoutParams(
                    if (isTv) dp(640) else FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                ).apply {
                    val hMargin = if (isTv) dp(40) else dp(12)
                    val bMargin = if (isTv) dp(42) else dp(28)
                    setMargins(hMargin, dp(16), hMargin, bMargin)
                }
            )
        }
    }

    private fun createPanelRow(bottomMargin: Int): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                this.bottomMargin = bottomMargin
            }
        }
    }

    private fun weightedParams(weight: Float, endMargin: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight).apply {
            marginEnd = endMargin
        }
    }

    private fun createPanelButton(label: String, onClick: () -> Unit): TextView {
        val isTv = isTelevisionDevice()
        val radius = dp(11).toFloat()

        val focusedBg = GradientDrawable().apply {
            setColor(Color.argb(230, 18, 62, 92))
            cornerRadius = radius
            setStroke(dp(2).coerceAtLeast(2), Color.rgb(0, 229, 255))
        }
        val pressedBg = GradientDrawable().apply {
            setColor(Color.argb(235, 0, 145, 195))
            cornerRadius = radius
            setStroke(dp(2).coerceAtLeast(2), Color.rgb(180, 250, 255))
        }
        val normalBg = GradientDrawable().apply {
            setColor(Color.argb(170, 24, 30, 44))
            cornerRadius = radius
            setStroke(dp(1).coerceAtLeast(1), Color.argb(72, 255, 255, 255))
        }
        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedBg)
            addState(intArrayOf(android.R.attr.state_focused), focusedBg)
            addState(intArrayOf(android.R.attr.state_selected), focusedBg)
            addState(intArrayOf(), normalBg)
        }

        return TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = if (isTv) 14.5f else 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            background = states
            setPadding(dp(8), if (isTv) dp(12) else dp(10), dp(8), if (isTv) dp(12) else dp(10))
            isClickable = true
            isFocusable = true
            isFocusableInTouchMode = false
            setOnClickListener { onClick() }
            setOnFocusChangeListener { v, hasFocus ->
                if (hasFocus) resetControlPanelTimer()
                v.animate().cancel()
                v.animate()
                    .scaleX(if (hasFocus) 1.05f else 1.0f)
                    .scaleY(if (hasFocus) 1.05f else 1.0f)
                    .setDuration(120L)
                    .start()
            }
        }
    }

    private fun updateControlPanelState() {
        if (!::controlStatusText.isInitialized) return
        val pName = Presets.ALL[presetIdx].name
        val cName = Presets.PALETTES[paletteIdx].name
        val statusSuffix = if (audioEngine.statusText.isNotBlank()) "  (${audioEngine.statusText})" else ""
        controlStatusText.text = "$pName  •  $cName$statusSuffix"
        controlGainReadout.text = String.format(Locale.US, "%.1fx", gainValue)
        btnSlideshow.text = if (slideshowEnabled) "Auto: ON" else "Auto: OFF"
        btnPlayPause.text = if (NowPlayingBus.isPlaying) "⏸ Pause" else "▶ Play"
    }

    private fun showControlPanel() {
        if (!splashDone || !::controlBackdrop.isInitialized) return
        controlPanelOpen = true
        updateControlPanelState()
        dismissHudPopupSafe()
        if (::hudLabel.isInitialized) {
            hudLabel.animate().cancel()
            hudLabel.alpha = 0f
            hudLabel.visibility = View.GONE
        }
        mainHandler.removeCallbacks(hudHideRunnable)

        controlBackdrop.visibility = View.VISIBLE
        controlBackdrop.animate().cancel()
        controlBackdrop.animate().alpha(1f).setDuration(180L).start()

        if (!lastInputWasTouch) {
            btnPlayPause.post { btnPlayPause.requestFocus() }
        }
        resetControlPanelTimer()
    }

    private fun hideControlPanel() {
        if (!::controlBackdrop.isInitialized) return
        controlPanelOpen = false
        mainHandler.removeCallbacks(controlPanelAutoHideRunnable)
        controlBackdrop.animate().cancel()
        controlBackdrop.animate()
            .alpha(0f)
            .setDuration(160L)
            .withEndAction {
                if (!controlPanelOpen) {
                    controlBackdrop.visibility = View.GONE
                    glView.requestFocus()
                }
            }
            .start()
    }

    private fun toggleControlPanel() {
        if (controlPanelOpen) hideControlPanel() else showControlPanel()
    }

    private fun resetControlPanelTimer() {
        mainHandler.removeCallbacks(controlPanelAutoHideRunnable)
        if (controlPanelOpen) {
            mainHandler.postDelayed(controlPanelAutoHideRunnable, controlPanelAutoHideMs)
        }
    }

    private fun createHudTextView(): TextView {
        val isTv = isTelevisionDevice()
        return TextView(this).apply {
            setTextColor(Color.rgb(218, 238, 248))
            background = GradientDrawable().apply {
                setColor(Color.argb(205, 4, 10, 22))
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1).coerceAtLeast(1), Color.argb(115, 76, 190, 225))
            }
            setShadowLayer(5f, 0f, 1f, Color.argb(150, 0, 0, 0))
            setPadding(dp(11), dp(7), dp(11), dp(7))
            setLineSpacing(dp(2).toFloat(), 1.0f)
            textSize = if (isTv) 14f else 11.5f
            maxWidth = dp(if (isTv) 680 else 520)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            isClickable = false
            isFocusable = false
            isFocusableInTouchMode = false
        }
    }

    private fun updateHudLayoutMargins() {
        val isTv = isTelevisionDevice()
        val baseH = if (isTv) dp(48) else dp(24)
        val baseB = if (isTv) dp(40) else dp(32)
        val insets = ViewCompat.getRootWindowInsets(window.decorView)
            ?.getInsets(WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout())
        val sideInset = if (insets != null) maxOf(insets.left, insets.right) else 0
        val bottomInset = insets?.bottom ?: 0

        val hMargin = maxOf(baseH, sideInset + dp(12))
        val bMargin = maxOf(baseB, bottomInset + dp(12))

        if (::hudPopupRoot.isInitialized) {
            hudPopupRoot.setPadding(hMargin, dp(10), hMargin, bMargin)
        }
        if (::hudLabel.isInitialized) {
            val lp = hudLabel.layoutParams as? FrameLayout.LayoutParams
            if (lp != null) {
                lp.setMargins(hMargin, 0, hMargin, bMargin)
                hudLabel.layoutParams = lp
            }
        }
        if (::controlBackdrop.isInitialized && ::controlCard.isInitialized) {
            val clp = controlCard.layoutParams as? FrameLayout.LayoutParams
            if (clp != null) {
                val cSide = if (isTv) maxOf(dp(40), sideInset + dp(12)) else maxOf(dp(12), sideInset + dp(8))
                val cBot = if (isTv) maxOf(dp(42), bottomInset + dp(12)) else maxOf(dp(28), bottomInset + dp(12))
                val maxW = if (isTv) dp(660) else dp(560)
                val availW = (resources.displayMetrics.widthPixels - cSide * 2).coerceAtLeast(dp(240))
                clp.width = minOf(availW, maxW)
                clp.setMargins(cSide, dp(16), cSide, cBot)
                controlCard.layoutParams = clp
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        hideSystemBars()
        updateHudLayoutMargins()
    }

    private fun dismissHudPopupSafe() {
        if (!::hudPopup.isInitialized) return
        try {
            if (hudPopup.isShowing) {
                hudPopup.dismiss()
            }
        } catch (e: Exception) {
            Log.w(HUD_LOG_TAG, "Ignored error dismissing HUD popup", e)
        }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.decorView.setBackgroundColor(Color.BLACK)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).roundToInt()
    }

    private fun isTelevisionDevice(): Boolean {
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val hasLeanback = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val hasNoTouch = !packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        return isTvMode || hasLeanback || hasNoTouch
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun shouldPromptNotificationAccess(): Boolean {
        return !isNotificationAccessGranted() && !prefs.getBoolean("prompted_notif_access", false)
    }

    private fun handleFirstPermissionResolved() {
        permissionDialogActive = false
        pausedForPermission = false
        if (shouldPromptNotificationAccess()) {
            waitingForNotifSettings = true
            pausedForNotifSettings = false
            notifSettingsLaunched = false

            // Keep the opaque startup curtain in place during the handover.
            // Do not replace it with an intermediate splash/waiting frame.
            if (isActivityResumed && !notifSettingsLaunchScheduled) {
                notifSettingsLaunchScheduled = true
                mainHandler.removeCallbacks(notifPromptRunnable)
                // Launch the Android Notification Access screen immediately.
                notifPromptRunnable.run()
            }
        } else {
            completePermissionsAndHoldSplash()
        }
    }

    private fun completePermissionsAndHoldSplash() {
        permissionDialogActive = false
        pausedForPermission = false
        waitingForNotifSettings = false
        pausedForNotifSettings = false
        notifSettingsLaunched = false
        notifSettingsLaunchScheduled = false
        mainHandler.removeCallbacks(notifPromptRunnable)

        splashPostPermMode = true
        splashMinAfterPermMs = splashActiveElapsedMs
        splashOverlay.alpha = 1f
        splashOverlay.scaleX = 1f
        splashOverlay.scaleY = 1f
        splashOverlay.visibility = View.VISIBLE
        splashOverlay.setPermissionResolved(splashPostPermHoldMs / 1000f)
        startupCurtain.visibility = View.GONE

        if (isActivityResumed && !splashDone) {
            if (splashResumeTickMs == 0L) splashResumeTickMs = SystemClock.elapsedRealtime()
            splashOverlay.startAnimation()
            scheduleSplashDismissIfReady()
        }
    }

    private fun scheduleSplashDismissIfReady() {
        if (splashDone || splashDismissing || permissionDialogActive || waitingForNotifSettings || !isActivityResumed || !rendererFirstFrameReady || !splashPostPermMode) return
        if (splashResumeImmediate) {
            splashResumeImmediate = false
            dismissSplash(quick = true)
            return
        }
        if (splashDismissScheduled) return

        val remainingMs = if (splashPostPermMode) {
            val elapsedSincePerm = (splashActiveElapsedMs - splashMinAfterPermMs).coerceAtLeast(0L)
            (splashPostPermHoldMs - elapsedSincePerm).coerceAtLeast(0L)
        } else {
            (splashDurationMs - splashActiveElapsedMs).coerceAtLeast(0L)
        }

        splashDismissScheduled = true
        mainHandler.postDelayed(splashDismissRunnable, remainingMs)
    }

    private fun dismissSplash(quick: Boolean) {
        if (splashDone || splashDismissing || !::splashOverlay.isInitialized) return
        if (!isActivityResumed || !rendererFirstFrameReady || !splashPostPermMode) {
            splashResumeImmediate = quick
            return
        }
        splashDismissing = true
        splashDismissScheduled = false
        mainHandler.removeCallbacks(splashDismissRunnable)

        // Wake continuous GL rendering right as the splash fades out
        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        glView.requestRender()
        splashOverlay.pauseAnimation()

        val fadeDuration = if (quick) 280L else splashFadeMs
        mainHandler.removeCallbacks(splashFinishFallbackRunnable)
        mainHandler.postDelayed(splashFinishFallbackRunnable, fadeDuration + 150L)

        splashOverlay.animate().cancel()
        splashOverlay.animate()
            .alpha(0f)
            .scaleX(if (quick) 1.02f else 1.045f)
            .scaleY(if (quick) 1.02f else 1.045f)
            .setDuration(fadeDuration)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { finishSplash() }
            .start()
    }

    private fun finishSplash() {
        if (splashDone || isFinishing || isDestroyed) return
        splashDone = true
        splashDismissing = false
        splashDismissScheduled = false
        mainHandler.removeCallbacks(splashFinishFallbackRunnable)

        splashOverlay.animate().cancel()
        splashOverlay.stopAnimation()
        splashOverlay.releaseResources()
        splashOverlay.alpha = 0f
        splashOverlay.visibility = View.GONE
        rootLayout.post {
            (splashOverlay.parent as? ViewGroup)?.removeView(splashOverlay)
        }

        glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        glView.requestFocus()

        postSplashHudPending = true
        Log.d(HUD_LOG_TAG, "finishSplash resumed=$isActivityResumed touch=$lastInputWasTouch")
        if (isActivityResumed) {
            showPendingPostSplashHud()
        }
    }

    private fun showPendingPostSplashHud() {
        if (!splashDone || !postSplashHudPending || isFinishing || isDestroyed) return
        applySelection(showBanner = true, holdMs = postSplashHudHoldMs, isPostSplash = true)
    }

    private fun showHudOverlay(holdMs: Long, isPostSplash: Boolean) {
        val token = ++hudAnimToken
        mainHandler.removeCallbacks(hudHideRunnable)

        val text = buildHudText()
        if (::hudLabel.isInitialized) {
            hudLabel.text = text
            hudLabel.animate().cancel()
        }
        if (::hudPopupText.isInitialized) {
            hudPopupText.text = text
            hudPopupText.animate().cancel()
        }
        updateHudLayoutMargins()

        val decorView = window.decorView
        if (!decorView.isAttachedToWindow || decorView.windowToken == null) {
            Log.d(HUD_LOG_TAG, "decorView not attached yet; deferring HUD token=$token")
            decorView.post {
                if (hudAnimToken == token && isActivityResumed && !isFinishing && !isDestroyed) {
                    presentHudNow(token, holdMs, isPostSplash)
                }
            }
            return
        }
        presentHudNow(token, holdMs, isPostSplash)
    }

    private fun presentHudNow(token: Int, holdMs: Long, isPostSplash: Boolean) {
        if (hudAnimToken != token || !isActivityResumed || isFinishing || isDestroyed) return
        if (isPostSplash) {
            postSplashHudPending = false
            postSplashHudShownAtMs = SystemClock.elapsedRealtime()
        }

        val decorView = window.decorView
        try {
            if (!decorView.isAttachedToWindow || decorView.windowToken == null) {
                throw IllegalStateException("decorView windowToken unavailable")
            }
            hudLabel.alpha = 0f
            hudLabel.visibility = View.GONE
            hudPopupRoot.visibility = View.VISIBLE
            hudPopupText.visibility = View.VISIBLE
            hudPopupText.alpha = 1f
            hudPopupText.requestLayout()

            if (!hudPopup.isShowing) {
                hudPopup.showAtLocation(decorView, Gravity.BOTTOM or Gravity.START, 0, 0)
                Log.d(HUD_LOG_TAG, "PopupWindow shown hold=${holdMs}ms touch=$lastInputWasTouch")
            } else {
                hudPopup.update()
                Log.d(HUD_LOG_TAG, "PopupWindow updated hold=${holdMs}ms touch=$lastInputWasTouch")
            }
            usingPopupFallback = false
        } catch (e: Exception) {
            Log.w(HUD_LOG_TAG, "PopupWindow failed; using in-window fallback HUD", e)
            dismissHudPopupSafe()
            usingPopupFallback = true
            hudLabel.visibility = View.VISIBLE
            hudLabel.alpha = 1f
            hudLabel.bringToFront()
            hudLabel.requestLayout()
            hudLabel.invalidate()
        }

        mainHandler.postDelayed(hudHideRunnable, holdMs)
    }

    private fun setupTouchControls() {
        val density = resources.displayMetrics.density
        val minSwipeDist = 52f * density
        val minSwipeVel = 120f * density

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                lastInputWasTouch = true
                if (isStardustWarpActive() && e.x >= glView.width * 0.78f) {
                    changeFleetShip()
                } else {
                    toggleControlPanel()
                }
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
                        if (isStardustWarpActive() && e1.x >= glView.width * 0.78f) {
                            changeFleetShip()
                        } else if (dx < 0f) nextPreset() else prevPreset()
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
            if (!splashDone || controlPanelOpen) {
                return@setOnTouchListener false
            }
            gestureDetector.onTouchEvent(event)
            true
        }
    }

    private fun showNowPlayingBanner(track: TrackInfo) {
        val trackKey = "${track.title.trim()}|${track.artist.trim()}"
        if (trackKey.isNotBlank() && trackKey != lastTrackKey) {
            val isFirstTrack = lastTrackKey == null
            lastTrackKey = trackKey
            if (!isFirstTrack && Presets.ALL.getOrNull(presetIdx)?.name?.contains("Stardust", ignoreCase = true) == true) {
                cycleFleetShipAfterTrackChange()
            }
        }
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
            textColumn.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            trackTitleView.gravity = Gravity.START
            trackArtistView.gravity = Gravity.START
        } else {
            albumArtView.visibility = View.GONE
            textColumn.gravity = Gravity.CENTER_HORIZONTAL
            trackTitleView.gravity = Gravity.CENTER_HORIZONTAL
            trackArtistView.gravity = Gravity.CENTER_HORIZONTAL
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
        if (hasRecordAudioPermission()) {
            permissionDialogActive = false
            pausedForPermission = false
            audioEngine.start()
            if (shouldPromptNotificationAccess()) {
                waitingForNotifSettings = true
                pausedForNotifSettings = false
                notifSettingsLaunched = false
                notifSettingsLaunchScheduled = true
                mainHandler.removeCallbacks(notifPromptRunnable)
                mainHandler.post(notifPromptRunnable)
            } else {
                completePermissionsAndHoldSplash()
            }
        } else {
            permissionDialogActive = true
            splashOverlay.showWaitingHeroFrame(progress = 0.32f)
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
        }
    }

    private fun nextPreset(showHud: Boolean = true) {
        presetIdx = (presetIdx + 1) % Presets.ALL.size
        paletteIdx = prefs.getInt("palette_for_$presetIdx", defaultPaletteFor(presetIdx)).coerceIn(0, Presets.PALETTES.lastIndex)
        applySelection(showBanner = showHud && !controlPanelOpen)
    }

    private fun prevPreset(showHud: Boolean = true) {
        presetIdx = (presetIdx - 1 + Presets.ALL.size) % Presets.ALL.size
        paletteIdx = prefs.getInt("palette_for_$presetIdx", defaultPaletteFor(presetIdx)).coerceIn(0, Presets.PALETTES.lastIndex)
        applySelection(showBanner = showHud && !controlPanelOpen)
    }

    private fun nextPalette(showHud: Boolean = true) {
        paletteIdx = (paletteIdx + 1) % Presets.PALETTES.size
        prefs.edit().putInt("palette_for_$presetIdx", paletteIdx).apply()
        applySelection(showBanner = showHud && !controlPanelOpen)
    }

    private fun prevPalette(showHud: Boolean = true) {
        paletteIdx = (paletteIdx - 1 + Presets.PALETTES.size) % Presets.PALETTES.size
        prefs.edit().putInt("palette_for_$presetIdx", paletteIdx).apply()
        applySelection(showBanner = showHud && !controlPanelOpen)
    }

    private fun stepGain(delta: Int) {
        var bestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in gainSteps.indices) {
            val d = abs(gainSteps[i] - gainValue)
            if (d < bestDist) {
                bestDist = d
                bestIdx = i
            }
        }
        val nextIdx = (bestIdx + delta).coerceIn(0, gainSteps.lastIndex)
        gainValue = gainSteps[nextIdx]
        audioEngine.gain = gainValue
        prefs.edit().putFloat("audio_gain", gainValue).apply()
        applySelection(showBanner = !controlPanelOpen)
    }

    private fun cycleGain() {
        val nextStep = gainSteps.firstOrNull { it > gainValue + 0.05f } ?: gainSteps.first()
        gainValue = nextStep
        audioEngine.gain = gainValue
        prefs.edit().putFloat("audio_gain", gainValue).apply()
        applySelection(showBanner = !controlPanelOpen)
    }

    private fun toggleSlideshow(showHud: Boolean = true) {
        slideshowEnabled = !slideshowEnabled
        prefs.edit().putBoolean("slideshow_enabled", slideshowEnabled).apply()
        mainHandler.removeCallbacks(slideshowRunnable)
        if (slideshowEnabled) {
            mainHandler.postDelayed(slideshowRunnable, slideshowIntervalMs)
        }
        applySelection(showBanner = showHud && !controlPanelOpen)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 101) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                audioEngine.start()
            } else {
                audioEngine.statusText = "Permission Denied"
            }
            handleFirstPermissionResolved()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            updateHudLayoutMargins()
            if (splashDone && postSplashHudPending && isActivityResumed) {
                showPendingPostSplashHud()
            }
        }
        // Safety net for Android TV ROMs if a system permission screen closes without expected ordering
        if (hasFocus && !splashDone) {
            if (permissionDialogActive && pausedForPermission) {
                if (hasRecordAudioPermission()) {
                    audioEngine.start()
                }
                handleFirstPermissionResolved()
            } else if (waitingForNotifSettings && pausedForNotifSettings) {
                completePermissionsAndHoldSplash()
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (controlPanelOpen && event.action == KeyEvent.ACTION_DOWN) {
            resetControlPanelTimer()
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!splashDone) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_SPACE -> {
                    lastInputWasTouch = false
                    if (!permissionDialogActive && !waitingForNotifSettings && splashActiveElapsedMs >= 500L) {
                        dismissSplash(quick = true)
                    }
                    true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_UP,
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    lastInputWasTouch = false
                    true
                }
                else -> super.onKeyDown(keyCode, event)
            }
        }

        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                if (NowPlayingBus.togglePlayPause()) return true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                if (NowPlayingBus.skipNext()) return true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                if (NowPlayingBus.skipPrevious()) return true
            }
            KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_SETTINGS -> {
                lastInputWasTouch = false
                toggleControlPanel()
                return true
            }
            KeyEvent.KEYCODE_BACK -> {
                if (controlPanelOpen) {
                    hideControlPanel()
                    return true
                }
            }
        }

        // Let Android focus navigation drive buttons while the control panel is open
        if (controlPanelOpen) {
            return super.onKeyDown(keyCode, event)
        }

        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                lastInputWasTouch = false
                if (isStardustWarpActive()) changeFleetShip() else nextPreset()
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
        if (!splashDone) return true
        if (controlPanelOpen) return super.onKeyLongPress(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            lastInputWasTouch = false
            longPressHandled = true
            toggleSlideshow()
            return true
        }
        return super.onKeyLongPress(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (!splashDone) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_ENTER,
                KeyEvent.KEYCODE_SPACE -> true
                else -> super.onKeyUp(keyCode, event)
            }
        }
        if (controlPanelOpen) {
            return super.onKeyUp(keyCode, event)
        }
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
            if (!longPressHandled) {
                lastInputWasTouch = false
                toggleControlPanel()
            }
            longPressHandled = false
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private fun isStardustWarpActive(): Boolean =
        Presets.ALL.getOrNull(presetIdx)?.name?.contains("Stardust", ignoreCase = true) == true

    private fun updateFleetIdentity() {
        if (!::fleetIdentityLabel.isInitialized) return
        val visible = splashDone && isStardustWarpActive()
        fleetIdentityLabel.visibility = if (visible) View.VISIBLE else View.GONE
        fleetIdentityLabel.animate().cancel()
        fleetIdentityLabel.alpha = if (visible) 1f else 0f
        if (visible) {
            val spec = com.aom.auroravisualiser.gl.StarshipMesh.FLEET[
                glView.renderer.getStarshipIndex().coerceIn(0, com.aom.auroravisualiser.gl.StarshipMesh.SHIP_COUNT - 1)
            ]
            fleetIdentityLabel.setShipIdentity(
                name = spec.name,
                registry = spec.registry,
                shipClass = spec.shipClass.uppercase(Locale.US)
            )
            fleetIdentityLabel.alpha = 1f
            // Entering Stardust Warp can happen while the control panel is open,
            // where the normal banner is intentionally suppressed. Still arm the
            // identity HUD's own timeout so the ship card never stays pinned onscreen.
            mainHandler.removeCallbacks(hudHideRunnable)
            mainHandler.postDelayed(hudHideRunnable, hudHoldMs)
        }
    }

    /**
     * Track changes request a warp asynchronously. The renderer keeps the outgoing
     * ship active until warp-out completes, then swaps to the incoming ship.
     * Do not refresh the LCARS identity immediately after queuing the request:
     * wait for the renderer's actual index swap so Discovery's spore arrival and
     * the displayed vessel identity stay in sync.
     */
    private fun cycleFleetShipAfterTrackChange() {
        glView.queueEvent {
            val targetShip = glView.renderer.cycleStarshipWithWarp()
            val startedAt = SystemClock.uptimeMillis()
            val syncIdentity = object : Runnable {
                override fun run() {
                    val currentShip = glView.renderer.getStarshipIndex()
                    if (currentShip == targetShip || SystemClock.uptimeMillis() - startedAt > 6000L) {
                        updateFleetIdentity()
                    } else {
                        mainHandler.postDelayed(this, 40L)
                    }
                }
            }
            mainHandler.post { mainHandler.post(syncIdentity) }
        }
    }

    private fun changeFleetShip() {
        if (!isStardustWarpActive()) return
        val previousShip = glView.renderer.getStarshipIndex()
        glView.queueEvent { glView.renderer.cycleStarshipWithWarp() }
        // Follow the renderer's real swap instead of guessing its timing.
        val startedAt = android.os.SystemClock.uptimeMillis()
        val syncIdentity = object : Runnable {
            override fun run() {
                val currentShip = glView.renderer.getStarshipIndex()
                if (currentShip != previousShip || android.os.SystemClock.uptimeMillis() - startedAt > 4500L) {
                    updateFleetIdentity()
                    showHudOverlay(holdMs = hudHoldMs, isPostSplash = false)
                } else {
                    mainHandler.postDelayed(this, 40L)
                }
            }
        }
        mainHandler.post(syncIdentity)
    }

    private fun buildHudText(): String {
        val pName = Presets.ALL[presetIdx].name
        val cName = Presets.PALETTES[paletteIdx].name
        val gainStr = String.format(Locale.US, "%.1fx", gainValue)
        val slideStr = if (slideshowEnabled) "Auto-Cycle: ON" else "Auto-Cycle: OFF"
        val controlsHint = if (lastInputWasTouch) {
            "SWIPE  ◀ ▶  PRESET   •   ▲ ▼  COLOUR   •   DOUBLE-TAP  GAIN   •   HOLD  AUTO"
        } else {
            "D-PAD  ◀ ▶  PRESET   •   ▲ ▼  COLOUR   •   HOLD  OK  AUTO"
        }
        return "AURORA VISUALISER   /   $pName   •   $cName   •   GAIN $gainStr   •   AUTO " +
            (if (slideshowEnabled) "ON" else "OFF") + "\n$controlsHint"
    }

    private fun applySelection(
        showBanner: Boolean,
        holdMs: Long = hudHoldMs,
        isPostSplash: Boolean = false
    ) {
        glView.renderer.activePresetIndex = presetIdx
        glView.renderer.activePaletteIndex = paletteIdx
        updateFleetIdentity()
        prefs.edit().putInt("last_preset", presetIdx).apply()
        updateControlPanelState()

        if (showBanner && splashDone && !controlPanelOpen) {
            showHudOverlay(holdMs = holdMs, isPostSplash = isPostSplash)
        } else if (::hudLabel.isInitialized) {
            val text = buildHudText()
            hudLabel.text = text
            if (::hudPopupText.isInitialized) {
                hudPopupText.text = text
            }
        }
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        isActivityResumed = true
        glView.onResume()
        glView.requestRender()

        if (hasRecordAudioPermission()) {
            audioEngine.start()
            if (permissionDialogActive) {
                handleFirstPermissionResolved()
            }
        }

        if (splashDone) {
            glView.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
            if (postSplashHudPending) {
                showPendingPostSplashHud()
            }
        } else {
            if (waitingForNotifSettings) {
                if (pausedForNotifSettings || notifSettingsLaunched || !shouldPromptNotificationAccess()) {
                    completePermissionsAndHoldSplash()
                } else if (!notifSettingsLaunchScheduled) {
                    notifSettingsLaunchScheduled = true
                    mainHandler.removeCallbacks(notifPromptRunnable)
                    mainHandler.post(notifPromptRunnable)
                }
            }

            if (splashPostPermMode && !permissionDialogActive && !waitingForNotifSettings) {
                if (splashResumeTickMs == 0L) splashResumeTickMs = SystemClock.elapsedRealtime()
                splashOverlay.visibility = View.VISIBLE
                splashOverlay.startAnimation()
                scheduleSplashDismissIfReady()
            }
        }

        if (slideshowEnabled) {
            mainHandler.removeCallbacks(slideshowRunnable)
            mainHandler.postDelayed(slideshowRunnable, slideshowIntervalMs)
        }
    }

    override fun onPause() {
        if (!splashDone && !permissionDialogActive && !waitingForNotifSettings && splashResumeTickMs > 0L) {
            splashActiveElapsedMs += (SystemClock.elapsedRealtime() - splashResumeTickMs).coerceAtLeast(0L)
            splashResumeTickMs = 0L
        }
        if (permissionDialogActive) {
            pausedForPermission = true
        }
        if (waitingForNotifSettings && notifSettingsLaunched) {
            pausedForNotifSettings = true
        }
        isActivityResumed = false

        mainHandler.removeCallbacks(splashDismissRunnable)
        mainHandler.removeCallbacks(splashFinishFallbackRunnable)
        mainHandler.removeCallbacks(hudHideRunnable)
        mainHandler.removeCallbacks(controlPanelAutoHideRunnable)
        if (controlPanelOpen) {
            controlPanelOpen = false
            controlBackdrop.animate().cancel()
            controlBackdrop.alpha = 0f
            controlBackdrop.visibility = View.GONE
        }
        splashDismissScheduled = false
        mainHandler.removeCallbacks(slideshowRunnable)
        mainHandler.removeCallbacks(notifPromptRunnable)

        if (splashDone && postSplashHudShownAtMs > 0L &&
            SystemClock.elapsedRealtime() - postSplashHudShownAtMs < 2000L
        ) {
            postSplashHudPending = true
        }

        ++hudAnimToken
        dismissHudPopupSafe()
        if (::hudLabel.isInitialized) {
            hudLabel.animate().cancel()
            hudLabel.alpha = 0f
            hudLabel.visibility = View.GONE
        }
        if (!notifSettingsLaunched) {
            notifSettingsLaunchScheduled = false
        }

        if (!splashDone) {
            if (splashDismissing) {
                splashOverlay.animate().cancel()
                splashDismissing = false
                splashResumeImmediate = true
            }
            splashOverlay.pauseAnimation()
        }

        audioEngine.stop()
        glView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        dismissHudPopupSafe()
        if (NowPlayingBus.listener === nowPlayingListener) {
            NowPlayingBus.listener = null
        }
        if (NowPlayingBus.playbackStateListener === playbackStateListener) {
            NowPlayingBus.playbackStateListener = null
        }
        if (::splashOverlay.isInitialized) {
            splashOverlay.stopAnimation()
            splashOverlay.releaseResources()
        }
        audioEngine.stop()
        super.onDestroy()
    }
}
