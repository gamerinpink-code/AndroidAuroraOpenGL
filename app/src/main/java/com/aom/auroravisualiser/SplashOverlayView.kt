package com.aom.auroravisualiser

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Lightweight, OLED-pure splash screen for AoM Aurora Visualiser.
 * Pre-bakes ambient glow and AoM neon halo once in onSizeChanged so every
 * frame draws in ~11 cheap primitives with zero per-frame blurs or allocations.
 */
class SplashOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private companion object {
        const val HERO_FRAME_SEC = 1.00f
        const val INTRO_SHIMMER_START = 0.85f
        const val INTRO_SHIMMER_END = 1.45f
        const val HALO_BITMAP_SIZE = 256
        const val MAX_GLOW_BITMAP_WIDTH = 384f
    }

    // Timing state driven by monotonic elapsed time (pauses cleanly in onPause)
    private var animTimeSec = 0f
    private var lastTickMs = 0L
    private var animator: ValueAnimator? = null
    private var isRunning = false
    private var waitingForPermission = false
    private var progressFraction = 0f
    private var progressTargetSec = 2.65f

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
    private var sparkHaloRadius = 0f
    private var sparkCoreRadius = 0f

    // Reusable drawing primitives (no allocations in onDraw)
    private val ringBounds = RectF()
    private val haloRect = RectF()
    private val aomGlowRect = RectF()
    private val progressRect = RectF()
    private val gradientMatrix = Matrix()
    private val shimmerMatrix = Matrix()
    private val eqWeights = floatArrayOf(0.46f, 0.78f, 1.0f, 0.76f, 0.44f)
    private val eqPhases = floatArrayOf(0.0f, 1.15f, 2.35f, 3.40f, 4.65f)

    // Pre-baked static glow bitmaps (built once per size change)
    private var glowHaloBitmap: Bitmap? = null
    private var aomGlowBitmap: Bitmap? = null

    // Cached shaders
    private var ringSweepShader: SweepGradient? = null
    private var dividerShader: LinearGradient? = null
    private var eqBarShader: LinearGradient? = null
    private var shimmerShader: LinearGradient? = null
    private var progressShader: LinearGradient? = null

    // Reusable paints (zero setShadowLayer calls during animation)
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val ringGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val ringCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val sparkHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(120, 0, 235, 255)
    }
    private val sparkCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val eqPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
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
        color = Color.rgb(228, 216, 255)
    }
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(48, 255, 255, 255)
    }
    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        setBackgroundColor(Color.BLACK)
        isClickable = true
        isFocusable = true
    }

    /**
     * Jumps immediately to the illuminated hero frame behind first-run
     * system permission dialogs so the screen looks finished instead of blank.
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

    fun releaseResources() {
        recycleBitmaps()
    }

    private fun recycleBitmaps() {
        glowHaloBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        glowHaloBitmap = null
        aomGlowBitmap?.let {
            if (!it.isRecycled) it.recycle()
        }
        aomGlowBitmap = null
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
        val haloRadius = ringRadius * 1.90f
        haloRect.set(cx - haloRadius, cy - haloRadius, cx + haloRadius, cy + haloRadius)

        eqCenterY = cy - ringRadius * 0.31f
        eqMaxHeight = ringRadius * 0.26f
        eqBarWidth = (unit * 0.0078f).coerceAtLeast(3f)
        eqBarGap = unit * 0.023f

        val aomTextSize = ringRadius * 0.54f
        aomTextPaint.textSize = aomTextSize
        aomShimmerPaint.textSize = aomTextSize
        aomTextWidth = aomTextPaint.measureText("AoM")
        aomCenterY = cy + ringRadius * 0.21f
        val fm = aomTextPaint.fontMetrics
        aomBaselineOffset = -(fm.ascent + fm.descent) * 0.5f

        dividerY = cy + ringRadius * 1.24f
        dividerHalfMax = unit * 0.165f

        subtitlePaint.textSize = unit * 0.025f
        subtitleY = cy + ringRadius * 1.44f

        progressY = cy + ringRadius * 1.60f
        progressHalfW = unit * 0.13f
        progressH = (unit * 0.0036f).coerceAtLeast(3f)
        sparkHaloRadius = (unit * 0.014f).coerceAtLeast(6f)
        sparkCoreRadius = (unit * 0.0046f).coerceAtLeast(2.4f)

        // Pre-bake reusable static glow bitmaps once so onDraw stays blur-free
        recycleBitmaps()
        glowHaloBitmap = buildAmbientHaloBitmap()
        aomGlowBitmap = buildAomGlowBitmap(aomTextSize, fm.descent - fm.ascent)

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
                Color.argb(165, 0, 245, 255),
                Color.argb(250, 255, 255, 255),
                Color.argb(155, 236, 72, 153),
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

        ringGlowPaint.shader = ringSweepShader
        ringGlowPaint.strokeWidth = (unit * 0.011f).coerceAtLeast(5f)
        ringCorePaint.shader = ringSweepShader
        ringCorePaint.strokeWidth = (unit * 0.0038f).coerceAtLeast(2.6f)
        dividerPaint.shader = dividerShader
        dividerPaint.strokeWidth = (unit * 0.0022f).coerceAtLeast(1.8f)
        eqPaint.shader = eqBarShader
        eqPaint.strokeWidth = eqBarWidth
        progressPaint.shader = progressShader
        aomShimmerPaint.shader = shimmerShader
    }

    private fun buildAmbientHaloBitmap(): Bitmap? {
        return try {
            val bmp = Bitmap.createBitmap(HALO_BITMAP_SIZE, HALO_BITMAP_SIZE, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val half = HALO_BITMAP_SIZE * 0.5f
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    half, half, half,
                    intArrayOf(
                        Color.argb(88, 138, 43, 226),
                        Color.argb(38, 180, 52, 175),
                        Color.argb(12, 0, 210, 255),
                        Color.argb(0, 0, 0, 0)
                    ),
                    floatArrayOf(0f, 0.36f, 0.68f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            c.drawCircle(half, half, half, p)
            bmp
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun buildAomGlowBitmap(textSize: Float, textHeight: Float): Bitmap? {
        return try {
            val pad = unit * 0.060f
            val approxW = aomTextWidth + pad * 2f
            val approxH = textHeight + pad * 2f
            val scale = (MAX_GLOW_BITMAP_WIDTH / approxW).coerceAtMost(1f)
            val bmpW = ceil(approxW * scale).toInt().coerceAtLeast(1)
            val bmpH = ceil(approxH * scale).toInt().coerceAtLeast(1)
            val rawW = bmpW / scale
            val rawH = bmpH / scale
            aomGlowRect.set(
                cx - rawW * 0.5f,
                aomCenterY - rawH * 0.5f,
                cx + rawW * 0.5f,
                aomCenterY + rawH * 0.5f
            )

            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val blurRadius = (unit * 0.020f * scale).coerceAtLeast(2f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                typeface = aomTextPaint.typeface
                letterSpacing = aomTextPaint.letterSpacing
                this.textSize = textSize * scale
                color = Color.argb(225, 168, 70, 255)
                maskFilter = BlurMaskFilter(blurRadius, BlurMaskFilter.Blur.NORMAL)
            }
            val fm = p.fontMetrics
            val baselineOffset = -(fm.ascent + fm.descent) * 0.5f
            c.drawText("AoM", bmpW * 0.5f, bmpH * 0.5f + baselineOffset, p)
            bmp
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    override fun onDraw(canvas: Canvas) {
        // 1. Pure OLED black void
        canvas.drawColor(Color.BLACK)
        if (viewW <= 0f || viewH <= 0f) return

        val t = animTimeSec
        val introBloom = easeOutCubic(norm(t, 0f, 0.65f))
        val breath = 0.88f + 0.12f * sin(t * 2.1f)

        // 2. Single compact cached violet/magenta halo blit
        val haloBmp = glowHaloBitmap
        if (haloBmp != null && !haloBmp.isRecycled && introBloom > 0.01f) {
            bitmapPaint.alpha = (255f * introBloom * breath).toInt().coerceIn(0, 255)
            canvas.drawBitmap(haloBmp, null, haloRect, bitmapPaint)
        }

        // 3. Clean circular aura ring (2 strokes) + simple leading spark
        val arcProgress = easeOutCubic(norm(t, 0.08f, 0.96f))
        if (arcProgress > 0.005f) {
            val sweepAngle = 360f * arcProgress
            val ringRot = t * 42f - 90f
            ringSweepShader?.let { shader ->
                gradientMatrix.setRotate(ringRot, cx, cy)
                shader.setLocalMatrix(gradientMatrix)
            }

            ringGlowPaint.alpha = (72f * breath).toInt().coerceIn(0, 255)
            canvas.drawArc(ringBounds, -90f, sweepAngle, false, ringGlowPaint)

            ringCorePaint.alpha = 250
            canvas.drawArc(ringBounds, -90f, sweepAngle, false, ringCorePaint)

            val sparkAngleDeg = if (arcProgress < 0.999f) {
                -90f + sweepAngle
            } else {
                -90f + (t - 0.96f) * 64f
            }
            val sparkRad = sparkAngleDeg * (PI / 180.0)
            val sx = cx + (cos(sparkRad) * ringRadius).toFloat()
            val sy = cy + (sin(sparkRad) * ringRadius).toFloat()
            val sparkAlpha = if (arcProgress < 0.999f) 1f else 0.78f + 0.22f * sin(t * 4.5f)
            sparkHaloPaint.alpha = (118f * sparkAlpha).toInt().coerceIn(0, 255)
            sparkCorePaint.alpha = (245f * sparkAlpha).toInt().coerceIn(0, 255)
            canvas.drawCircle(sx, sy, sparkHaloRadius, sparkHaloPaint)
            canvas.drawCircle(sx, sy, sparkCoreRadius, sparkCorePaint)
        }

        // 4. Five crisp harmonic equalizer bars above AoM (single pass)
        val eqReveal = easeOutCubic(norm(t, 0.20f, 0.78f))
        if (eqReveal > 0.01f) {
            val totalBarsW = (eqWeights.size - 1) * eqBarGap
            val startX = cx - totalBarsW * 0.5f
            eqPaint.alpha = (242f * eqReveal).toInt().coerceIn(0, 255)
            for (i in eqWeights.indices) {
                val x = startX + i * eqBarGap
                val wave = 0.58f + 0.42f * sin(t * (3.9f + i * 0.5f) + eqPhases[i])
                val halfH = eqMaxHeight * 0.5f * eqWeights[i] * wave * eqReveal
                canvas.drawLine(x, eqCenterY - halfH, x, eqCenterY + halfH, eqPaint)
            }
        }

        // 5. Crisp AoM monogram with pre-baked neon halo + single intro shimmer sweep
        val aomReveal = easeOutCubic(norm(t, 0.06f, 0.60f))
        if (aomReveal > 0.01f) {
            val drawY = aomCenterY + aomBaselineOffset
            val needsScale = aomReveal < 0.999f
            if (needsScale) {
                val aomScale = 0.93f + 0.07f * aomReveal
                canvas.save()
                canvas.scale(aomScale, aomScale, cx, aomCenterY)
            }

            val glowBmp = aomGlowBitmap
            if (glowBmp != null && !glowBmp.isRecycled) {
                bitmapPaint.alpha = (190f * aomReveal * breath).toInt().coerceIn(0, 255)
                canvas.drawBitmap(glowBmp, null, aomGlowRect, bitmapPaint)
            }

            aomTextPaint.alpha = (255f * aomReveal).toInt().coerceIn(0, 255)
            canvas.drawText("AoM", cx, drawY, aomTextPaint)

            val activeSheen = when {
                t in INTRO_SHIMMER_START..INTRO_SHIMMER_END -> norm(t, INTRO_SHIMMER_START, INTRO_SHIMMER_END)
                waitingForPermission -> ((t * 0.42f) % 1f)
                else -> -1f
            }
            if (activeSheen in 0f..1f) {
                val sweepPos = (activeSheen * 2f - 1f) * (aomTextWidth * 0.85f)
                shimmerMatrix.setTranslate(cx + sweepPos, aomCenterY)
                shimmerShader?.setLocalMatrix(shimmerMatrix)
                val envelope = sin(activeSheen * PI.toFloat()).coerceIn(0f, 1f)
                aomShimmerPaint.alpha = (225f * envelope * aomReveal).toInt().coerceIn(0, 255)
                canvas.drawText("AoM", cx, drawY, aomShimmerPaint)
            }

            if (needsScale) {
                canvas.restore()
            }
        }

        // 6. Expanding gradient hairline divider
        val divProgress = easeOutCubic(norm(t, 0.42f, 0.92f))
        if (divProgress > 0.01f) {
            val half = dividerHalfMax * divProgress
            dividerPaint.alpha = (228f * divProgress).toInt().coerceIn(0, 255)
            canvas.drawLine(cx - half, dividerY, cx + half, dividerY, dividerPaint)
        }

        // 7. Crisp subtitle (no shadow blur)
        val subReveal = easeOutCubic(norm(t, 0.48f, 0.98f))
        if (subReveal > 0.01f) {
            subtitlePaint.alpha = (222f * subReveal).toInt().coerceIn(0, 255)
            canvas.drawText("AURORA VISUALISER", cx, subtitleY, subtitlePaint)
        }

        // 8. Minimal OLED progress track
        val trackReveal = easeOutCubic(norm(t, 0.52f, 0.94f))
        if (trackReveal > 0.01f) {
            val halfR = progressH * 0.5f
            progressRect.set(cx - progressHalfW, progressY - halfR, cx + progressHalfW, progressY + halfR)
            trackPaint.alpha = (55f * trackReveal).toInt().coerceIn(0, 255)
            canvas.drawRoundRect(progressRect, halfR, halfR, trackPaint)

            if (waitingForPermission) {
                val segW = progressHalfW * 0.72f
                val travel = (progressHalfW - segW * 0.5f) * sin(t * 2.3f)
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
                sparkCorePaint.alpha = (220f * trackReveal).toInt().coerceIn(0, 255)
                canvas.drawCircle(left + fillW, progressY, progressH * 1.15f, sparkCorePaint)
            }
        }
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
