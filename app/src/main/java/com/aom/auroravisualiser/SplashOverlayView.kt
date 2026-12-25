package com.aom.auroravisualiser

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.SystemClock
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Hardware-accelerated OLED splash screen for AoM Aurora Visualiser.
 * Zero per-frame heap allocations; scales cleanly across 720p/1080p/4K TV and phones.
 */
class SplashOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private companion object {
        const val MOTE_COUNT = 34
        const val WAVE_SEGMENTS = 64
        const val EQ_BAR_COUNT = 5
        const val HERO_FRAME_SEC = 1.05f
        const val INTRO_SHIMMER_START = 0.92f
        const val INTRO_SHIMMER_END = 1.62f
        const val ECHO_SHIMMER_START = 2.05f
        const val ECHO_SHIMMER_END = 2.62f
    }

    // Timing state driven by real elapsed monotonic time (pauses cleanly in onPause)
    private var animTimeSec = 0f
    private var lastTickMs = 0L
    private var animator: ValueAnimator? = null
    private var isRunning = false
    private var waitingForPermission = false
    private var progressFraction = 0f
    private var progressTargetSec = 2.6f

    // Layout geometry (recomputed in onSizeChanged)
    private var viewW = 0f
    private var viewH = 0f
    private var unit = 0f
    private var cx = 0f
    private var cy = 0f
    private var ringRadius = 0f
    private var eqCenterY = 0f
    private var eqMaxHeight = 0f
    private var eqBarWidth = 0f
    private var eqBarGap = 0f
    private var aomCenterY = 0f
    private var aomBaselineOffset = 0f
    private var aomTextWidth = 0f
    private var dividerY = 0f
    private var dividerHalfMax = 0f
    private var subtitleY = 0f
    private var progressY = 0f
    private var progressHalfW = 0f
    private var progressH = 0f

    // Reusable drawing primitives (no allocations in onDraw)
    private val ringBounds = RectF()
    private val outerRingBounds = RectF()
    private val progressRect = RectF()
    private val wavePathA = Path()
    private val wavePathB = Path()
    private val gradientMatrix = Matrix()
    private val shimmerMatrix = Matrix()
    private val eqWeights = floatArrayOf(0.46f, 0.78f, 1.0f, 0.76f, 0.44f)
    private val eqPhases = floatArrayOf(0.0f, 1.15f, 2.35f, 3.40f, 4.65f)

    // Pre-allocated drifting stardust motes
    private val moteX = FloatArray(MOTE_COUNT)
    private val moteY = FloatArray(MOTE_COUNT)
    private val moteSpeed = FloatArray(MOTE_COUNT)
    private val moteDrift = FloatArray(MOTE_COUNT)
    private val motePhase = FloatArray(MOTE_COUNT)
    private val moteRadiusScale = FloatArray(MOTE_COUNT)
    private val moteColor = IntArray(MOTE_COUNT)

    // Cached shaders
    private var nebulaShaderA: RadialGradient? = null
    private var nebulaShaderB: RadialGradient? = null
    private var innerMaskShader: RadialGradient? = null
    private var waveShaderA: LinearGradient? = null
    private var waveShaderB: LinearGradient? = null
    private var ringSweepShader: SweepGradient? = null
    private var outerArcShader: SweepGradient? = null
    private var dividerShader: LinearGradient? = null
    private var eqBarShader: LinearGradient? = null
    private var shimmerShader: LinearGradient? = null
    private var progressShader: LinearGradient? = null
    private var sparkShader: RadialGradient? = null

    // Reusable paints
    private val nebulaPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val innerMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val motePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val waveGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val waveMidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val waveCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val outerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val ringGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val ringCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eqPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val eqGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val aomGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        letterSpacing = 0.14f
        color = Color.argb(140, 175, 70, 255)
    }
    private val aomTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        letterSpacing = 0.14f
        color = Color.WHITE
    }
    private val aomShimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        letterSpacing = 0.14f
    }
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        letterSpacing = 0.42f
        color = Color.rgb(224, 210, 255)
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(46, 255, 255, 255)
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    init {
        setBackgroundColor(Color.BLACK)
        isClickable = true
        isFocusable = true

        val palette = intArrayOf(
            Color.rgb(168, 85, 247),   // Violet
            Color.rgb(236, 72, 153),   // Magenta
            Color.rgb(0, 229, 255),    // Cyan
            Color.rgb(235, 225, 255)   // Soft white
        )
        val rng = Random(4207)
        for (i in 0 until MOTE_COUNT) {
            moteX[i] = rng.nextFloat()
            moteY[i] = rng.nextFloat()
            moteSpeed[i] = 0.018f + rng.nextFloat() * 0.038f
            moteDrift[i] = (rng.nextFloat() - 0.5f) * 0.016f
            motePhase[i] = rng.nextFloat() * (PI.toFloat() * 2f)
            moteRadiusScale[i] = 0.0014f + rng.nextFloat() * 0.0024f
            moteColor[i] = palette[i % palette.size]
        }
    }

    /**
     * Jumps immediately to the fully illuminated hero frame so the screen behind
     * the first-run system permission dialog looks sleek and finished instead of black.
     */
    fun showWaitingHeroFrame(progress: Float = 0.35f) {
        waitingForPermission = true
        if (animTimeSec < HERO_FRAME_SEC) {
            animTimeSec = HERO_FRAME_SEC
        }
        progressFraction = progress.coerceIn(0f, 0.95f)
        invalidate()
    }

    fun setPermissionResolved(targetRemainingSec: Float) {
        waitingForPermission = false
        progressTargetSec = (animTimeSec + targetRemainingSec).coerceAtLeast(animTimeSec + 0.4f)
        if (animTimeSec < HERO_FRAME_SEC) {
            animTimeSec = HERO_FRAME_SEC
        }
        invalidate()
    }

    fun setProgressTarget(totalDurationSec: Float) {
        progressTargetSec = totalDurationSec.coerceAtLeast(0.5f)
    }

    fun startAnimation() {
        if (isRunning) return
        isRunning = true
        lastTickMs = SystemClock.elapsedRealtime()
        if (animator == null) {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 1000L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    if (!isRunning) return@addUpdateListener
                    val now = SystemClock.elapsedRealtime()
                    val dt = ((now - lastTickMs) / 1000f).coerceIn(0f, 0.05f)
                    lastTickMs = now
                    animTimeSec += dt
                    if (!waitingForPermission) {
                        progressFraction = (animTimeSec / progressTargetSec).coerceIn(0f, 1f)
                    }
                    invalidate()
                }
            }
        }
        animator?.let {
            if (it.isPaused) it.resume() else it.start()
        }
    }

    fun pauseAnimation() {
        isRunning = false
        animator?.pause()
    }

    fun stopAnimation() {
        isRunning = false
        animator?.cancel()
        animator = null
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        viewW = w.toFloat()
        viewH = h.toFloat()
        unit = min(viewW, viewH)
        cx = viewW * 0.5f
        cy = viewH * 0.445f
        ringRadius = unit * 0.205f

        ringBounds.set(cx - ringRadius, cy - ringRadius, cx + ringRadius, cy + ringRadius)
        val outerR = ringRadius * 1.105f
        outerRingBounds.set(cx - outerR, cy - outerR, cx + outerR, cy + outerR)

        eqCenterY = cy - ringRadius * 0.31f
        eqMaxHeight = ringRadius * 0.26f
        eqBarWidth = unit * 0.0078f
        eqBarGap = unit * 0.023f

        val aomTextSize = ringRadius * 0.54f
        aomTextPaint.textSize = aomTextSize
        aomGlowPaint.textSize = aomTextSize
        aomShimmerPaint.textSize = aomTextSize
        aomGlowPaint.setShadowLayer(unit * 0.028f, 0f, 0f, Color.argb(210, 168, 70, 255))
        aomTextWidth = aomTextPaint.measureText("AoM")
        aomCenterY = cy + ringRadius * 0.21f
        val fm = aomTextPaint.fontMetrics
        aomBaselineOffset = -(fm.ascent + fm.descent) * 0.5f

        dividerY = cy + ringRadius * 1.24f
        dividerHalfMax = unit * 0.17f

        subtitlePaint.textSize = unit * 0.025f
        subtitlePaint.setShadowLayer(unit * 0.012f, 0f, 0f, Color.argb(160, 168, 85, 247))
        subtitleY = cy + ringRadius * 1.44f

        progressY = cy + ringRadius * 1.60f
        progressHalfW = unit * 0.13f
        progressH = (unit * 0.0036f).coerceAtLeast(3f)

        // Build all reusable shaders
        nebulaShaderA = RadialGradient(
            cx - ringRadius * 0.32f, cy - ringRadius * 0.12f, unit * 0.56f,
            intArrayOf(
                Color.argb(95, 138, 43, 226),
                Color.argb(38, 88, 28, 135),
                Color.argb(0, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        nebulaShaderB = RadialGradient(
            cx + ringRadius * 0.34f, cy + ringRadius * 0.16f, unit * 0.52f,
            intArrayOf(
                Color.argb(72, 236, 72, 153),
                Color.argb(24, 0, 229, 255),
                Color.argb(0, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        innerMaskShader = RadialGradient(
            cx, cy, ringRadius * 0.99f,
            intArrayOf(
                Color.argb(195, 0, 0, 0),
                Color.argb(135, 2, 0, 8),
                Color.argb(0, 0, 0, 0)
            ),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        waveShaderA = LinearGradient(
            0f, 0f, viewW, 0f,
            intArrayOf(
                Color.argb(0, 124, 58, 237),
                Color.argb(215, 155, 65, 255),
                Color.argb(245, 236, 72, 153),
                Color.argb(225, 0, 229, 255),
                Color.argb(0, 0, 229, 255)
            ),
            floatArrayOf(0f, 0.22f, 0.50f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        waveShaderB = LinearGradient(
            0f, 0f, viewW, 0f,
            intArrayOf(
                Color.argb(0, 0, 229, 255),
                Color.argb(200, 0, 210, 255),
                Color.argb(220, 124, 58, 237),
                Color.argb(210, 236, 72, 153),
                Color.argb(0, 236, 72, 153)
            ),
            floatArrayOf(0f, 0.24f, 0.52f, 0.76f, 1f),
            Shader.TileMode.CLAMP
        )
        ringSweepShader = SweepGradient(
            cx, cy,
            intArrayOf(
                Color.rgb(0, 229, 255),
                Color.rgb(139, 92, 246),
                Color.rgb(236, 72, 153),
                Color.rgb(168, 85, 247),
                Color.rgb(0, 229, 255)
            ),
            floatArrayOf(0f, 0.25f, 0.52f, 0.78f, 1f)
        )
        outerArcShader = SweepGradient(
            cx, cy,
            intArrayOf(
                Color.argb(0, 0, 229, 255),
                Color.argb(120, 0, 229, 255),
                Color.argb(0, 139, 92, 246),
                Color.argb(115, 236, 72, 153),
                Color.argb(0, 0, 229, 255)
            ),
            floatArrayOf(0f, 0.14f, 0.42f, 0.72f, 1f)
        )
        dividerShader = LinearGradient(
            cx - dividerHalfMax, dividerY, cx + dividerHalfMax, dividerY,
            intArrayOf(
                Color.argb(0, 168, 85, 247),
                Color.argb(210, 0, 229, 255),
                Color.argb(245, 240, 230, 255),
                Color.argb(210, 236, 72, 153),
                Color.argb(0, 168, 85, 247)
            ),
            floatArrayOf(0f, 0.26f, 0.50f, 0.74f, 1f),
            Shader.TileMode.CLAMP
        )
        eqBarShader = LinearGradient(
            0f, eqCenterY - eqMaxHeight * 0.55f, 0f, eqCenterY + eqMaxHeight * 0.55f,
            intArrayOf(
                Color.rgb(0, 245, 212),
                Color.rgb(255, 255, 255),
                Color.rgb(192, 132, 252)
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        val bandHalf = aomTextWidth * 0.30f
        shimmerShader = LinearGradient(
            -bandHalf, -bandHalf * 0.5f, bandHalf, bandHalf * 0.5f,
            intArrayOf(
                Color.argb(0, 255, 255, 255),
                Color.argb(170, 0, 245, 255),
                Color.argb(255, 255, 255, 255),
                Color.argb(165, 236, 72, 153),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, 0.32f, 0.50f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        progressShader = LinearGradient(
            cx - progressHalfW, progressY, cx + progressHalfW, progressY,
            intArrayOf(
                Color.rgb(124, 58, 237),
                Color.rgb(236, 72, 153),
                Color.rgb(0, 229, 255)
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        sparkShader = RadialGradient(
            0f, 0f, unit * 0.032f,
            intArrayOf(
                Color.argb(255, 255, 255, 255),
                Color.argb(200, 0, 245, 255),
                Color.argb(85, 168, 85, 247),
                Color.argb(0, 168, 85, 247)
            ),
            floatArrayOf(0f, 0.22f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        innerMaskPaint.shader = innerMaskShader
        dividerPaint.shader = dividerShader
        dividerPaint.strokeWidth = (unit * 0.0022f).coerceAtLeast(1.8f)
        eqPaint.shader = eqBarShader
        eqPaint.strokeWidth = eqBarWidth
        eqGlowPaint.shader = eqBarShader
        eqGlowPaint.strokeWidth = eqBarWidth * 2.5f
        progressPaint.shader = progressShader
        sparkPaint.shader = sparkShader
        aomShimmerPaint.shader = shimmerShader
    }

    override fun onDraw(canvas: Canvas) {
        // 1. Pure OLED black void
        canvas.drawColor(Color.BLACK)
        if (viewW <= 0f || viewH <= 0f) return

        val t = animTimeSec
        val introBloom = easeOutCubic(norm(t, 0f, 0.70f))
        val breath = 0.86f + 0.14f * sin(t * 2.3f)

        // 2. Soft ambient violet & magenta nebula blooms (edges fade cleanly to #000000)
        nebulaShaderA?.let {
            nebulaPaint.shader = it
            nebulaPaint.alpha = (255f * introBloom * breath).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, unit * 0.65f, nebulaPaint)
        }
        nebulaShaderB?.let {
            nebulaPaint.shader = it
            nebulaPaint.alpha = (255f * introBloom * (0.85f + 0.15f * cos(t * 1.9f))).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, unit * 0.62f, nebulaPaint)
        }

        // 3. Drifting atmospheric stardust motes
        val moteFade = easeOutCubic(norm(t, 0.1f, 0.8f))
        for (i in 0 until MOTE_COUNT) {
            var ny = (moteY[i] - t * moteSpeed[i]) % 1f
            if (ny < 0f) ny += 1f
            var nx = (moteX[i] + sin(t * 0.8f + motePhase[i]) * 0.015f + t * moteDrift[i]) % 1f
            if (nx < 0f) nx += 1f
            val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 3.1f + motePhase[i] * 2.1f))
            val alpha = (145f * moteFade * twinkle).toInt().coerceIn(0, 255)
            if (alpha > 4) {
                val c = moteColor[i]
                motePaint.color = Color.argb(alpha, Color.red(c), Color.green(c), Color.blue(c))
                canvas.drawCircle(nx * viewW, ny * viewH, unit * moteRadiusScale[i], motePaint)
            }
        }

        // 4. Dual sweeping aurora wave ribbons emerging from OLED black
        val waveReveal = easeOutCubic(norm(t, 0.05f, 0.90f))
        if (waveReveal > 0.01f) {
            buildWavePath(wavePathA, t, amp = ringRadius * 0.24f * waveReveal, freq = 2.15f, speed = 1.65f, phaseOffset = 0f, yOffset = ringRadius * 0.06f)
            buildWavePath(wavePathB, t, amp = ringRadius * 0.19f * waveReveal, freq = 2.85f, speed = -1.25f, phaseOffset = 1.7f, yOffset = -ringRadius * 0.08f)

            drawRibbon(canvas, wavePathA, waveShaderA, waveReveal * 0.92f, scale = 1.0f)
            drawRibbon(canvas, wavePathB, waveShaderB, waveReveal * 0.72f, scale = 0.82f)
        }

        // 5. Harmonic concentric pulse ripples
        drawRipple(canvas, t, startSec = 0.88f, durationSec = 1.15f, maxScale = 1.72f, colorRgb = Color.rgb(168, 85, 247))
        drawRipple(canvas, t, startSec = 1.78f, durationSec = 1.15f, maxScale = 1.65f, colorRgb = Color.rgb(0, 229, 255))

        // 6. Subtle darkened OLED glass disc inside the ring for crisp text contrast
        innerMaskPaint.alpha = (255f * introBloom).toInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy, ringRadius * 0.99f, innerMaskPaint)

        // 7. Faint counter-rotating outer orbital arcs
        val outerFade = easeOutCubic(norm(t, 0.35f, 1.05f))
        if (outerFade > 0.01f) {
            outerArcShader?.let { shader ->
                gradientMatrix.setRotate(-t * 28f, cx, cy)
                shader.setLocalMatrix(gradientMatrix)
                outerRingPaint.shader = shader
                outerRingPaint.strokeWidth = (unit * 0.0020f).coerceAtLeast(1.5f)
                outerRingPaint.alpha = (180f * outerFade).toInt().coerceIn(0, 255)
                canvas.drawArc(outerRingBounds, 0f, 360f, false, outerRingPaint)
            }
        }

        // 8. Main circular aura ring with drawing sweep + bright orbiting spark tip
        val arcProgress = easeOutCubic(norm(t, 0.12f, 1.02f))
        if (arcProgress > 0.005f) {
            val sweepAngle = 360f * arcProgress
            val ringRot = t * 44f - 90f
            ringSweepShader?.let { shader ->
                gradientMatrix.setRotate(ringRot, cx, cy)
                shader.setLocalMatrix(gradientMatrix)
                ringGlowPaint.shader = shader
                ringCorePaint.shader = shader
            }

            // Outer bloom stroke
            ringGlowPaint.strokeWidth = unit * 0.018f
            ringGlowPaint.alpha = (52f * (0.85f + 0.15f * sin(t * 2.8f))).toInt().coerceIn(0, 255)
            canvas.drawArc(ringBounds, -90f, sweepAngle, false, ringGlowPaint)

            // Mid glow stroke
            ringGlowPaint.strokeWidth = unit * 0.0085f
            ringGlowPaint.alpha = 115
            canvas.drawArc(ringBounds, -90f, sweepAngle, false, ringGlowPaint)

            // Crisp razor core stroke
            ringCorePaint.strokeWidth = (unit * 0.0038f).coerceAtLeast(2.6f)
            ringCorePaint.alpha = 250
            canvas.drawArc(ringBounds, -90f, sweepAngle, false, ringCorePaint)

            // Leading spark riding the drawing tip (or gently orbiting after closure)
            val sparkAngleDeg = if (arcProgress < 0.999f) {
                -90f + sweepAngle
            } else {
                -90f + (t - 1.02f) * 68f
            }
            val sparkRad = sparkAngleDeg * (PI / 180.0)
            val sx = cx + (cos(sparkRad) * ringRadius).toFloat()
            val sy = cy + (sin(sparkRad) * ringRadius).toFloat()
            val sparkAlpha = if (arcProgress < 0.999f) 255 else (195f + 45f * sin(t * 5.0f)).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.translate(sx, sy)
            sparkPaint.alpha = sparkAlpha
            canvas.drawCircle(0f, 0f, unit * 0.032f, sparkPaint)
            canvas.restore()
        }

        // 9. Five harmonic equalizer bars above AoM
        val eqReveal = easeOutCubic(norm(t, 0.25f, 0.85f))
        if (eqReveal > 0.01f) {
            val totalBarsW = (EQ_BAR_COUNT - 1) * eqBarGap
            val startX = cx - totalBarsW * 0.5f
            eqGlowPaint.alpha = (85f * eqReveal).toInt().coerceIn(0, 255)
            eqPaint.alpha = (242f * eqReveal).toInt().coerceIn(0, 255)
            for (i in 0 until EQ_BAR_COUNT) {
                val x = startX + i * eqBarGap
                val wave = 0.58f + 0.42f * sin(t * (4.1f + i * 0.55f) + eqPhases[i])
                val halfH = eqMaxHeight * 0.5f * eqWeights[i] * wave * eqReveal
                canvas.drawLine(x, eqCenterY - halfH, x, eqCenterY + halfH, eqGlowPaint)
                canvas.drawLine(x, eqCenterY - halfH, x, eqCenterY + halfH, eqPaint)
            }
        }

        // 10. Crisp AoM monogram with scale-in + neon violet bloom + specular shimmer sweep
        val aomReveal = easeOutCubic(norm(t, 0.08f, 0.65f))
        if (aomReveal > 0.01f) {
            val aomScale = 0.90f + 0.10f * aomReveal
            val drawY = aomCenterY + aomBaselineOffset
            canvas.save()
            canvas.scale(aomScale, aomScale, cx, aomCenterY)

            aomGlowPaint.alpha = (180f * aomReveal * breath).toInt().coerceIn(0, 255)
            canvas.drawText("AoM", cx, drawY, aomGlowPaint)

            aomTextPaint.alpha = (255f * aomReveal).toInt().coerceIn(0, 255)
            canvas.drawText("AoM", cx, drawY, aomTextPaint)

            // Diagonal light sheen across the glyphs (intro sweep + soft echo / idle sweep)
            val sheen1 = norm(t, INTRO_SHIMMER_START, INTRO_SHIMMER_END)
            val sheen2 = norm(t, ECHO_SHIMMER_START, ECHO_SHIMMER_END)
            val activeSheen = when {
                t in INTRO_SHIMMER_START..INTRO_SHIMMER_END -> sheen1
                t in ECHO_SHIMMER_START..ECHO_SHIMMER_END -> sheen2
                waitingForPermission -> ((t * 0.45f) % 1f)
                else -> -1f
            }
            if (activeSheen in 0f..1f) {
                val sweepPos = (activeSheen * 2f - 1f) * (aomTextWidth * 0.85f)
                shimmerMatrix.setTranslate(cx + sweepPos, aomCenterY)
                shimmerShader?.setLocalMatrix(shimmerMatrix)
                val envelope = sin(activeSheen * PI.toFloat()).coerceIn(0f, 1f)
                aomShimmerPaint.alpha = (235f * envelope * aomReveal).toInt().coerceIn(0, 255)
                canvas.drawText("AoM", cx, drawY, aomShimmerPaint)
            }
            canvas.restore()
        }

        // 11. Expanding gradient hairline divider
        val divProgress = easeOutCubic(norm(t, 0.48f, 1.02f))
        if (divProgress > 0.01f) {
            val half = dividerHalfMax * divProgress
            dividerPaint.alpha = (230f * divProgress).toInt().coerceIn(0, 255)
            canvas.drawLine(cx - half, dividerY, cx + half, dividerY, dividerPaint)
        }

        // 12. Subtitle drifting gently into position
        val subReveal = easeOutCubic(norm(t, 0.56f, 1.12f))
        if (subReveal > 0.01f) {
            val slideUp = (1f - subReveal) * (unit * 0.018f)
            subtitlePaint.alpha = (218f * subReveal).toInt().coerceIn(0, 255)
            canvas.drawText("AURORA VISUALISER", cx, subtitleY + slideUp, subtitlePaint)
        }

        // 13. Ultra-minimal OLED progress shimmer track
        val trackReveal = easeOutCubic(norm(t, 0.60f, 1.05f))
        if (trackReveal > 0.01f) {
            val halfR = progressH * 0.5f
            progressRect.set(cx - progressHalfW, progressY - halfR, cx + progressHalfW, progressY + halfR)
            trackPaint.alpha = (55f * trackReveal).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(progressRect, halfR, halfR, trackPaint)

            if (waitingForPermission) {
                // Gentle oscillating sweep while awaiting user permission
                val segW = progressHalfW * 0.72f
                val travel = (progressHalfW - segW * 0.5f) * sin(t * 2.4f)
                val sx = cx + travel
                progressRect.set(sx - segW * 0.5f, progressY - halfR, sx + segW * 0.5f, progressY + halfR)
                progressPaint.alpha = (215f * trackReveal).toInt().coerceIn(0, 255)
                canvas.drawRoundRect(progressRect, halfR, halfR, progressPaint)
            } else {
                val fillW = (progressHalfW * 2f) * progressFraction.coerceIn(0.02f, 1f)
                val left = cx - progressHalfW
                progressRect.set(left, progressY - halfR, left + fillW, progressY + halfR)
                progressPaint.alpha = (235f * trackReveal).toInt().coerceIn(0, 255)
                canvas.drawRoundRect(progressRect, halfR, halfR, progressPaint)
                canvas.save()
                canvas.translate(left + fillW, progressY)
                canvas.scale(0.48f, 0.48f)
                sparkPaint.alpha = (215f * trackReveal).toInt().coerceIn(0, 255)
                canvas.drawCircle(0f, 0f, unit * 0.032f, sparkPaint)
                canvas.restore()
            }
        }
    }

    private fun buildWavePath(
        path: Path,
        t: Float,
        amp: Float,
        freq: Float,
        speed: Float,
        phaseOffset: Float,
        yOffset: Float
    ) {
        path.rewind()
        val dx = viewW / WAVE_SEGMENTS
        for (i in 0..WAVE_SEGMENTS) {
            val u = i.toFloat() / WAVE_SEGMENTS
            val env = sin(u * PI.toFloat()).coerceAtLeast(0f).pow(1.45f)
            val y = cy + yOffset +
                sin(u * PI.toFloat() * freq + t * speed + phaseOffset) * amp * env +
                sin(u * PI.toFloat() * (freq * 1.9f) - t * speed * 0.75f + phaseOffset) * (amp * 0.34f) * env
            val x = i * dx
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
    }

    private fun drawRibbon(
        canvas: Canvas,
        path: Path,
        shader: LinearGradient?,
        alphaScale: Float,
        scale: Float
    ) {
        if (shader == null) return
        waveGlowPaint.shader = shader
        waveMidPaint.shader = shader
        waveCorePaint.shader = shader

        waveGlowPaint.strokeWidth = unit * 0.036f * scale
        waveGlowPaint.alpha = (38f * alphaScale).toInt().coerceIn(0, 255)
        canvas.drawPath(path, waveGlowPaint)

        waveMidPaint.strokeWidth = unit * 0.011f * scale
        waveMidPaint.alpha = (95f * alphaScale).toInt().coerceIn(0, 255)
        canvas.drawPath(path, waveMidPaint)

        waveCorePaint.strokeWidth = (unit * 0.0026f * scale).coerceAtLeast(1.8f)
        waveCorePaint.alpha = (210f * alphaScale).toInt().coerceIn(0, 255)
        canvas.drawPath(path, waveCorePaint)
    }

    private fun drawRipple(
        canvas: Canvas,
        t: Float,
        startSec: Float,
        durationSec: Float,
        maxScale: Float,
        colorRgb: Int
    ) {
        val p = norm(t, startSec, startSec + durationSec)
        if (p <= 0f || p >= 1f) return
        val eased = easeOutCubic(p)
        val radius = ringRadius * (1.0f + (maxScale - 1.0f) * eased)
        val alpha = (115f * (1f - eased).pow(1.4f)).toInt().coerceIn(0, 255)
        if (alpha <= 2) return
        ripplePaint.color = Color.argb(alpha, Color.red(colorRgb), Color.green(colorRgb), Color.blue(colorRgb))
        ripplePaint.strokeWidth = (unit * (0.0040f * (1f - eased * 0.5f))).coerceAtLeast(1.5f)
        canvas.drawCircle(cx, cy, radius, ripplePaint)
    }

    private fun norm(value: Float, start: Float, end: Float): Float {
        if (end <= start) return 1f
        return ((value - start) / (end - start)).coerceIn(0f, 1f)
    }

    private fun easeOutCubic(x: Float): Float {
        val inv = 1f - x.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }
}
