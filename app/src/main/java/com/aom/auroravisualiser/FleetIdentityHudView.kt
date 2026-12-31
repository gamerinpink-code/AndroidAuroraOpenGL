package com.aom.auroravisualiser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Compact LCARS-inspired fleet identity panel with a drawn orthographic starship side profile. */
class FleetIdentityHudView(
    context: Context,
    private val desiredWidth: Int,
    private val desiredHeight: Int
) : View(context) {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(218, 4, 10, 25) }
    private val panel = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.35f; color = Color.rgb(70, 205, 235) }
    private val cyan = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.55f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.rgb(105, 229, 255) }
    private val dimCyan = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.8f; color = Color.argb(170, 67, 159, 190) }
    private val orange = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 158, 76) }
    private val whiteText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(225, 245, 250); textSize = 11f; typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD); letterSpacing = 0.06f }
    private val titleText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 174, 91); textSize = 8f; typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD); letterSpacing = 0.12f }
    private val tinyText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(105, 205, 225); textSize = 6.5f; typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL); letterSpacing = 0.08f }
    private var shipName = "USS VOYAGER"
    private var registry = "NCC-74656"
    private var shipClass = "INTREPID CLASS"

    fun setShipIdentity(name: String, registry: String, shipClass: String) {
        shipName = name.uppercase()
        this.registry = registry.uppercase()
        this.shipClass = shipClass.uppercase()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(resolveSize(desiredWidth, widthMeasureSpec), resolveSize(desiredHeight, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        canvas.scale(width / 320f, height / 126f)
        val bounds = RectF(0.8f, 0.8f, 319.2f, 125.2f)
        canvas.drawRoundRect(bounds, 13f, 13f, bg)
        canvas.drawRoundRect(bounds, 13f, 13f, panel)
        canvas.drawRoundRect(RectF(8f, 8f, 22f, 118f), 6f, 6f, orange)
        canvas.drawRoundRect(RectF(25f, 8f, 312f, 21f), 5f, 5f, orange)
        canvas.drawText("STARFLEET  /  UNITED FEDERATION OF PLANETS", 33f, 17.5f, titleText)
        canvas.drawText(shipName, 33f, 39f, whiteText)
        canvas.drawText(registry + "   |   " + shipClass, 33f, 52f, tinyText)
        canvas.drawLine(33f, 59f, 306f, 59f, dimCyan)
        drawShipSideProfile(canvas)
        canvas.drawText("ORTHOGRAPHIC SIDE ELEVATION", 33f, 111f, tinyText)
        canvas.drawText("TAP PANEL  /  SELECT VESSEL", 190f, 119f, titleText)
        canvas.restoreToCount(save)
    }

    private fun drawShipSideProfile(canvas: Canvas) {
        // Side elevation: saucer at left, dorsal neck, engineering hull and twin nacelles.
        val saucer = Path().apply {
            moveTo(38f, 77f); cubicTo(47f, 68f, 78f, 67f, 100f, 73f)
            cubicTo(108f, 75f, 111f, 79f, 104f, 82f)
            cubicTo(82f, 87f, 51f, 86f, 38f, 80f); close()
        }
        canvas.drawPath(saucer, cyan)
        canvas.drawLine(42f, 77f, 101f, 77f, dimCyan)
        canvas.drawLine(55f, 73f, 68f, 70f, dimCyan)
        canvas.drawLine(69f, 70f, 80f, 73f, dimCyan)
        val neck = Path().apply { moveTo(91f, 78f); lineTo(124f, 78f); lineTo(139f, 83f); lineTo(124f, 87f); lineTo(99f, 83f) }
        canvas.drawPath(neck, cyan)
        val hull = Path().apply {
            moveTo(119f, 79f); lineTo(151f, 77f); lineTo(178f, 80f)
            lineTo(194f, 84f); lineTo(179f, 89f); lineTo(145f, 90f)
            lineTo(124f, 86f); close()
        }
        canvas.drawPath(hull, cyan)
        canvas.drawLine(132f, 83f, 182f, 84f, dimCyan)
        canvas.drawRoundRect(RectF(112f, 65f, 245f, 72f), 3f, 3f, cyan)
        canvas.drawRoundRect(RectF(112f, 96f, 245f, 103f), 3f, 3f, cyan)
        canvas.drawLine(119f, 68.5f, 239f, 68.5f, dimCyan)
        canvas.drawLine(119f, 99.5f, 239f, 99.5f, dimCyan)
        canvas.drawRoundRect(RectF(226f, 65f, 245f, 72f), 3f, 3f, orange)
        canvas.drawRoundRect(RectF(226f, 96f, 245f, 103f), 3f, 3f, orange)
        val upperPylon = Path().apply { moveTo(145f, 79f); lineTo(161f, 72f); lineTo(173f, 72f); lineTo(166f, 82f) }
        val lowerPylon = Path().apply { moveTo(145f, 88f); lineTo(161f, 96f); lineTo(173f, 96f); lineTo(166f, 87f) }
        canvas.drawPath(upperPylon, cyan); canvas.drawPath(lowerPylon, cyan)
        canvas.drawLine(178f, 82f, 190f, 84f, orange)
        canvas.drawLine(42f, 75f, 42f, 82f, orange)
        canvas.drawCircle(190f, 84f, 2f, orange)
        canvas.drawLine(32f, 107f, 253f, 107f, dimCyan)
        canvas.drawLine(253f, 107f, 253f, 64f, dimCyan)
        canvas.drawLine(253f, 64f, 306f, 64f, dimCyan)
    }
}
