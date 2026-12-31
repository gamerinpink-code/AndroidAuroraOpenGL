package com.aom.auroravisualiser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/** Compact, high-contrast LCARS fleet identification panel with class-specific vector silhouettes. */
class FleetIdentityHudView(
    context: Context,
    private val desiredWidth: Int,
    private val desiredHeight: Int
) : View(context) {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(232, 3, 8, 20) }
    private val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = Color.rgb(66, 205, 238) }
    private val cyan = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.75f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.rgb(105, 232, 255); setShadowLayer(3f, 0f, 0f, Color.argb(150, 35, 190, 255)) }
    private val dimCyan = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.85f; color = Color.argb(180, 67, 159, 190) }
    private val orange = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 160, 72) }
    private val orangeLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 170, 82); style = Paint.Style.STROKE; strokeWidth = 1.1f }
    private val whiteText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(239, 248, 255); textSize = 13.2f; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD); letterSpacingCompat() }
    private val headerText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(15, 24, 38); textSize = 8.2f; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    private val classText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(183, 132, 255); textSize = 9.4f; typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD) }
    private val tinyText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(116, 207, 230); textSize = 7.2f; typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val nacelleGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 113, 76); style = Paint.Style.FILL }
    private var shipName = "U.S.S. VOYAGER"
    private var registry = "NCC-74656"
    private var shipClass = "INTREPID-CLASS"

    fun setShipIdentity(name: String, registry: String, shipClass: String) {
        shipName = name.uppercase()
        this.registry = registry.uppercase()
        this.shipClass = shipClass.uppercase().replace(" CLASS", "-CLASS")
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(resolveSize(desiredWidth, widthMeasureSpec), resolveSize(desiredHeight, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        canvas.scale(width / 380f, height / 150f)
        canvas.drawRoundRect(RectF(1f, 1f, 379f, 149f), 15f, 15f, bg)
        canvas.drawRoundRect(RectF(1f, 1f, 379f, 149f), 15f, 15f, panel)

        // LCARS rail and a dark title strip keep the heading readable on every palette.
        canvas.drawRoundRect(RectF(8f, 8f, 24f, 142f), 7f, 7f, orange)
        canvas.drawRoundRect(RectF(29f, 8f, 371f, 25f), 6f, 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 28, 45) })
        canvas.drawRoundRect(RectF(29f, 8f, 35f, 25f), 3f, 3f, orange)
        canvas.drawText("STARFLEET  /  UNITED FEDERATION OF PLANETS", 43f, 19.5f, tinyText)
        canvas.drawText("VESSEL IDENTIFICATION", 285f, 19.5f, classText)

        canvas.drawText(shipName, 38f, 48f, whiteText)
        canvas.drawText("$registry   /   $shipClass", 39f, 62f, classText)
        canvas.drawLine(38f, 68f, 360f, 68f, dimCyan)

        drawShipSideProfile(canvas)

        canvas.drawLine(38f, 133f, 360f, 133f, dimCyan)
        canvas.drawLine(38f, 123f, 38f, 129f, orangeLine)
        canvas.drawLine(360f, 123f, 360f, 129f, orangeLine)
        canvas.drawText("ORTHOGRAPHIC SIDE ELEVATION  /  FLEET DATABASE", 39f, 145f, tinyText)
        canvas.drawText("TAP TO CYCLE VESSEL", 264f, 145f, tinyText)
        canvas.restoreToCount(save)
    }

    private fun drawShipSideProfile(canvas: Canvas) {
        when {
            shipClass.contains("INTREPID") -> drawIntrepidProfile(canvas)
            shipClass.contains("CONSTITUTION") -> drawConstitutionProfile(canvas)
            shipClass.contains("GALAXY") -> drawGalaxyProfile(canvas)
            shipClass.contains("CROSSFIELD") -> drawCrossfieldProfile(canvas)
            shipClass.contains("NX") -> drawNxProfile(canvas)
            else -> drawIntrepidProfile(canvas)
        }
        // Registration baseline and scale ticks.
        canvas.drawLine(38f, 130f, 360f, 130f, dimCyan)
        for (x in 38..360 step 16) canvas.drawLine(x.toFloat(), 128f, x.toFloat(), 132f, dimCyan)
    }

    private fun drawIntrepidProfile(canvas: Canvas) {
        val primary = Path().apply {
            moveTo(43f, 96f); cubicTo(58f, 82f, 108f, 79f, 158f, 90f)
            lineTo(181f, 96f); cubicTo(150f, 105f, 85f, 107f, 43f, 99f); close()
        }
        canvas.drawPath(primary, cyan)
        canvas.drawLine(55f, 95f, 164f, 95f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(145f, 98f); lineTo(190f, 98f); lineTo(224f, 105f)
            lineTo(259f, 105f); lineTo(282f, 111f); lineTo(242f, 116f)
            lineTo(190f, 110f); lineTo(160f, 104f); close()
        }, cyan)
        canvas.drawLine(190f, 107f, 270f, 109f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(158f, 91f); lineTo(187f, 78f); lineTo(214f, 78f)
            lineTo(201f, 96f); lineTo(180f, 100f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(160f, 103f); lineTo(190f, 117f); lineTo(214f, 117f)
            lineTo(201f, 104f); lineTo(181f, 100f); close()
        }, cyan)
        drawNacelle(canvas, RectF(198f, 75f, 350f, 83f), true)
        drawNacelle(canvas, RectF(198f, 114f, 350f, 122f), false)
        canvas.drawLine(49f, 89f, 49f, 101f, orangeLine)
    }

    private fun drawConstitutionProfile(canvas: Canvas) {
        val saucer = Path().apply {
            moveTo(43f, 96f); cubicTo(52f, 81f, 101f, 78f, 143f, 88f)
            cubicTo(160f, 92f, 168f, 97f, 151f, 103f)
            cubicTo(111f, 111f, 62f, 106f, 43f, 100f); close()
        }
        canvas.drawPath(saucer, cyan)
        canvas.drawLine(52f, 95f, 153f, 95f, dimCyan)
        canvas.drawCircle(101f, 83f, 2.5f, orange)
        canvas.drawPath(Path().apply {
            moveTo(151f, 96f); lineTo(190f, 96f); lineTo(211f, 102f)
            lineTo(190f, 108f); lineTo(155f, 103f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(187f, 100f); lineTo(221f, 94f); lineTo(285f, 97f)
            lineTo(314f, 103f); lineTo(288f, 110f); lineTo(223f, 112f)
            lineTo(190f, 106f); close()
        }, cyan)
        canvas.drawLine(215f, 104f, 304f, 104f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(188f, 96f); lineTo(216f, 79f); lineTo(235f, 79f); lineTo(218f, 101f)
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(188f, 106f); lineTo(216f, 120f); lineTo(235f, 120f); lineTo(218f, 108f)
        }, cyan)
        drawNacelle(canvas, RectF(218f, 75f, 351f, 83f), true)
        drawNacelle(canvas, RectF(218f, 116f, 351f, 124f), false)
    }

    private fun drawGalaxyProfile(canvas: Canvas) {
        // Broad Galaxy-class saucer and deep secondary hull are deliberately dominant.
        val saucer = Path().apply {
            moveTo(41f, 97f); cubicTo(50f, 78f, 111f, 74f, 171f, 86f)
            cubicTo(190f, 90f, 201f, 97f, 184f, 104f)
            cubicTo(137f, 115f, 62f, 109f, 41f, 100f); close()
        }
        canvas.drawPath(saucer, cyan)
        canvas.drawLine(51f, 96f, 185f, 96f, dimCyan)
        canvas.drawCircle(115f, 80f, 2.8f, orange)
        canvas.drawPath(Path().apply {
            moveTo(167f, 98f); lineTo(209f, 98f); lineTo(226f, 106f)
            lineTo(209f, 114f); lineTo(175f, 108f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(201f, 99f); lineTo(237f, 94f); lineTo(301f, 97f)
            lineTo(330f, 104f); lineTo(301f, 113f); lineTo(239f, 115f)
            lineTo(210f, 108f); close()
        }, cyan)
        canvas.drawLine(225f, 105f, 320f, 105f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(207f, 99f); lineTo(239f, 78f); lineTo(259f, 78f); lineTo(238f, 101f)
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(207f, 108f); lineTo(239f, 123f); lineTo(259f, 123f); lineTo(238f, 111f)
        }, cyan)
        drawNacelle(canvas, RectF(240f, 74f, 354f, 82f), true)
        drawNacelle(canvas, RectF(240f, 118f, 354f, 126f), false)
    }

    private fun drawCrossfieldProfile(canvas: Canvas) {
        // Crossfield's long paired nacelles and angular pylons distinguish it from the other fleet.
        val saucer = Path().apply {
            moveTo(42f, 97f); cubicTo(52f, 84f, 100f, 80f, 143f, 89f)
            lineTo(164f, 97f); cubicTo(143f, 106f, 81f, 108f, 42f, 100f); close()
        }
        canvas.drawPath(saucer, cyan)
        canvas.drawLine(53f, 97f, 155f, 97f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(145f, 98f); lineTo(185f, 95f); lineTo(219f, 101f)
            lineTo(255f, 105f); lineTo(237f, 111f); lineTo(191f, 110f)
            lineTo(159f, 105f); close()
        }, cyan)
        canvas.drawLine(179f, 104f, 246f, 106f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(158f, 94f); lineTo(194f, 77f); lineTo(220f, 77f)
            lineTo(207f, 87f); lineTo(184f, 101f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(158f, 105f); lineTo(194f, 123f); lineTo(220f, 123f)
            lineTo(207f, 113f); lineTo(184f, 101f); close()
        }, cyan)
        drawNacelle(canvas, RectF(203f, 73f, 355f, 81f), true)
        drawNacelle(canvas, RectF(203f, 119f, 355f, 127f), false)
    }

    private fun drawNxProfile(canvas: Canvas) {
        // NX-01 has a continuous forward hull, not a detached saucer.
        val primary = Path().apply {
            moveTo(42f, 100f); lineTo(67f, 90f); cubicTo(111f, 83f, 162f, 88f, 205f, 96f)
            lineTo(248f, 101f); lineTo(226f, 109f); lineTo(158f, 112f); lineTo(91f, 107f); close()
        }
        canvas.drawPath(primary, cyan)
        canvas.drawLine(57f, 99f, 230f, 103f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(103f, 96f); lineTo(132f, 82f); lineTo(164f, 82f)
            lineTo(184f, 98f); lineTo(159f, 104f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(115f, 106f); lineTo(142f, 120f); lineTo(169f, 120f)
            lineTo(186f, 108f); lineTo(160f, 104f); close()
        }, cyan)
        drawNacelle(canvas, RectF(150f, 76f, 350f, 83f), true)
        drawNacelle(canvas, RectF(150f, 117f, 350f, 124f), false)
        canvas.drawLine(48f, 94f, 48f, 106f, orangeLine)
    }

    private fun drawNacelle(canvas: Canvas, rect: RectF, upper: Boolean) {
        canvas.drawRoundRect(rect, 4f, 4f, cyan)
        val cy = rect.centerY()
        canvas.drawLine(rect.left + 9f, cy, rect.right - 9f, cy, dimCyan)
        canvas.drawLine(rect.left + 4f, rect.top + 1.5f, rect.left + 4f, rect.bottom - 1.5f, orangeLine)
        canvas.drawLine(rect.right - 5f, rect.top + 1.5f, rect.right - 5f, rect.bottom - 1.5f, orangeLine)
        canvas.drawCircle(rect.left + 4f, cy, 2.2f, nacelleGlow)
    }

    private fun Paint.letterSpacingCompat() {
        // Paint has no letter-spacing property; retained as a named style hook for consistency.
    }
}
