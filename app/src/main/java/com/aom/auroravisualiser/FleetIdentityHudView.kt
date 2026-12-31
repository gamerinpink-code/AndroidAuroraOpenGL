package com.aom.auroravisualiser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View

/**
 * Compact LCARS fleet identifier. The five silhouettes are independently drawn from
 * published Star Trek orthographic/LCARS blueprint references, simplified for legibility
 * at HUD size rather than reusing one generic saucer-and-nacelle icon.
 */
class FleetIdentityHudView(
    context: Context,
    private val desiredWidth: Int,
    private val desiredHeight: Int
) : View(context) {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(235, 3, 8, 18) }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.25f; color = Color.rgb(65, 190, 220)
    }
    private val hull = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.55f; strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND; color = Color.rgb(135, 222, 246)
    }
    private val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 0.65f; color = Color.argb(190, 75, 151, 187)
    }
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 164, 83) }
    private val accentLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 0.85f; color = Color.rgb(255, 164, 83)
    }
    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(241, 248, 255); textSize = 14f
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(189, 145, 255); textSize = 9.5f
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val micro = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(105, 190, 215); textSize = 7f
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 135, 80) }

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
        canvas.scale(width / 380f, height / 112f)

        canvas.drawRoundRect(RectF(0.7f, 0.7f, 379.3f, 111.3f), 11f, 11f, bg)
        canvas.drawRoundRect(RectF(0.7f, 0.7f, 379.3f, 111.3f), 11f, 11f, border)
        canvas.drawRoundRect(RectF(7f, 7f, 17f, 105f), 4f, 4f, accent)
        canvas.drawRoundRect(RectF(23f, 7f, 372f, 22f), 5f, 5f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(18, 29, 45) })
        canvas.drawText("STARFLEET  /  VESSEL IDENTIFICATION", 31f, 17.5f, micro)
        canvas.drawText(shipName, 27f, 41f, title)
        canvas.drawText("$registry   /   $shipClass", 28f, 53f, sub)
        canvas.drawLine(27f, 59f, 365f, 59f, detail)

        // Small, class-specific side elevation. Its footprint is intentionally restrained.
        canvas.save()
        canvas.translate(0f, -3f)
        when {
            shipClass.contains("INTREPID") -> drawIntrepid(canvas)
            shipClass.contains("CONSTITUTION") -> drawConstitution(canvas)
            shipClass.contains("GALAXY") -> drawGalaxy(canvas)
            shipClass.contains("CROSSFIELD") -> drawCrossfield(canvas)
            shipClass.contains("NX") -> drawNx(canvas)
            else -> drawIntrepid(canvas)
        }
        canvas.restore()

        canvas.drawLine(27f, 91f, 365f, 91f, detail)
        for (x in 27..365 step 21) canvas.drawLine(x.toFloat(), 89f, x.toFloat(), 93f, detail)
        canvas.drawText("SIDE ELEVATION", 28f, 103f, micro)
        canvas.drawText("FLEET DATABASE  /  TAP TO CYCLE", 239f, 103f, micro)
        canvas.restoreToCount(save)
    }

    private fun path(canvas: Canvas, vararg xy: Float) {
        val p = Path()
        p.moveTo(xy[0], xy[1])
        var i = 2
        while (i + 1 < xy.size) { p.lineTo(xy[i], xy[i + 1]); i += 2 }
        p.close()
        canvas.drawPath(p, hull)
    }

    private fun nacelle(canvas: Canvas, x1: Float, y: Float, x2: Float, h: Float = 4.5f) {
        val r = RectF(x1, y, x2, y + h)
        canvas.drawRoundRect(r, 2.2f, 2.2f, hull)
        canvas.drawLine(x1 + 5f, y + h / 2f, x2 - 5f, y + h / 2f, detail)
        canvas.drawLine(x1 + 3f, y + 1f, x1 + 3f, y + h - 1f, accentLine)
        canvas.drawCircle(x1 + 3f, y + h / 2f, 1.5f, glow)
    }

    private fun drawIntrepid(c: Canvas) {
        // Voyager: flattened forward saucer, compact aft engineering body, articulated nacelles.
        c.drawPath(Path().apply {
            moveTo(35f, 72f); cubicTo(48f, 64f, 83f, 62f, 112f, 67f)
            lineTo(133f, 71f); cubicTo(115f, 77f, 67f, 79f, 35f, 74f); close()
        }, hull)
        c.drawLine(45f, 71f, 124f, 71f, detail)
        c.drawCircle(82f, 64.5f, 1.5f, accent)
        path(c, 123f, 70f, 154f, 70f, 177f, 74f, 162f, 79f, 128f, 76f)
        path(c, 148f, 70f, 164f, 63f, 188f, 63f, 178f, 72f)
        path(c, 148f, 77f, 164f, 84f, 188f, 84f, 178f, 78f)
        nacelle(c, 184f, 61f, 350f, 4.5f)
        nacelle(c, 184f, 82f, 350f, 4.5f)
        c.drawLine(165f, 65f, 187f, 62f, detail)
        c.drawLine(165f, 82f, 187f, 84f, detail)
    }

    private fun drawConstitution(c: Canvas) {
        // Constitution: classic saucer/neck/secondary hull with two long parallel nacelles.
        c.drawPath(Path().apply {
            moveTo(35f, 71f); cubicTo(44f, 62f, 80f, 60f, 111f, 66f)
            cubicTo(123f, 69f, 126f, 73f, 113f, 76f)
            cubicTo(80f, 81f, 46f, 77f, 35f, 73f); close()
        }, hull)
        c.drawLine(43f, 70f, 116f, 70f, detail)
        c.drawCircle(81f, 62.5f, 1.6f, accent)
        path(c, 112f, 70f, 145f, 70f, 158f, 74f, 143f, 77f, 114f, 75f)
        path(c, 143f, 73f, 165f, 68f, 208f, 70f, 226f, 74f, 207f, 79f, 165f, 79f)
        c.drawLine(162f, 73f, 219f, 74f, detail)
        path(c, 139f, 70f, 161f, 60f, 175f, 60f, 164f, 72f)
        path(c, 139f, 77f, 161f, 86f, 175f, 86f, 164f, 78f)
        nacelle(c, 166f, 59f, 350f, 4.5f)
        nacelle(c, 166f, 84f, 350f, 4.5f)
    }

    private fun drawGalaxy(c: Canvas) {
        // Galaxy: broad, gently domed saucer; long neck and deep engineering hull.
        c.drawPath(Path().apply {
            moveTo(31f, 71f); cubicTo(43f, 59f, 92f, 57f, 134f, 64f)
            cubicTo(151f, 67f, 160f, 71f, 145f, 76f)
            cubicTo(105f, 83f, 49f, 79f, 31f, 73f); close()
        }, hull)
        c.drawLine(42f, 70f, 149f, 70f, detail)
        c.drawCircle(93f, 60f, 1.7f, accent)
        path(c, 141f, 71f, 177f, 71f, 194f, 77f, 176f, 81f, 145f, 76f)
        path(c, 174f, 73f, 203f, 68f, 245f, 70f, 268f, 75f, 244f, 82f, 203f, 82f, 178f, 78f)
        c.drawLine(194f, 76f, 258f, 76f, detail)
        path(c, 172f, 72f, 197f, 59f, 212f, 59f, 198f, 74f)
        path(c, 172f, 79f, 197f, 88f, 212f, 88f, 198f, 81f)
        nacelle(c, 197f, 58f, 350f, 4.5f)
        nacelle(c, 197f, 86f, 350f, 4.5f)
    }

    private fun drawCrossfield(c: Canvas) {
        // Crossfield/Discovery: unusually wide forward disc, long paired nacelles on swept pylons.
        c.drawPath(Path().apply {
            moveTo(32f, 71f); cubicTo(45f, 61f, 87f, 59f, 124f, 66f)
            lineTo(143f, 71f); cubicTo(123f, 78f, 68f, 80f, 32f, 74f); close()
        }, hull)
        c.drawLine(43f, 71f, 133f, 71f, detail)
        c.drawCircle(88f, 62.5f, 1.6f, accent)
        path(c, 130f, 70f, 164f, 69f, 195f, 75f, 176f, 80f, 140f, 76f)
        path(c, 153f, 69f, 184f, 59f, 205f, 59f, 193f, 70f)
        path(c, 153f, 77f, 184f, 88f, 205f, 88f, 193f, 80f)
        nacelle(c, 198f, 57f, 350f, 4.5f)
        nacelle(c, 198f, 87f, 350f, 4.5f)
        c.drawLine(178f, 65f, 201f, 59f, detail)
        c.drawLine(178f, 83f, 201f, 87f, detail)
    }

    private fun drawNx(c: Canvas) {
        // NX-01: continuous forward hull, raised bridge dome, compact engineering section.
        c.drawPath(Path().apply {
            moveTo(31f, 73f); lineTo(49f, 67f); cubicTo(91f, 62f, 137f, 66f, 176f, 72f)
            lineTo(207f, 75f); lineTo(190f, 81f); lineTo(139f, 83f); lineTo(76f, 79f); close()
        }, hull)
        c.drawLine(43f, 73f, 198f, 76f, detail)
        c.drawPath(Path().apply {
            moveTo(94f, 68f); lineTo(109f, 61f); lineTo(127f, 61f)
            lineTo(145f, 70f); lineTo(128f, 74f); close()
        }, hull)
        c.drawCircle(116f, 60.5f, 1.4f, accent)
        path(c, 142f, 72f, 164f, 69f, 187f, 73f, 169f, 78f, 145f, 77f)
        path(c, 144f, 70f, 165f, 59f, 181f, 59f, 169f, 72f)
        path(c, 144f, 79f, 165f, 88f, 181f, 88f, 169f, 80f)
        nacelle(c, 169f, 57f, 350f, 4.5f)
        nacelle(c, 169f, 87f, 350f, 4.5f)
    }
}
