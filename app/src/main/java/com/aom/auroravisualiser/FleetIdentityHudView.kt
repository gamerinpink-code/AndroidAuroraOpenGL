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
    private val whiteText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(225, 245, 250); textSize = 11f; typeface = android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD) }
    private val titleText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(255, 174, 91); textSize = 8f; typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD) }
    private val tinyText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(105, 205, 225); textSize = 6.5f; typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL) }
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
        // Forward is left, aft is right. Each profile is drawn separately from
        // class-specific orthographic references rather than reusing one generic hull.
        when {
            shipClass.contains("INTREPID") -> drawIntrepidProfile(canvas)
            shipClass.contains("CONSTITUTION") -> drawConstitutionProfile(canvas)
            shipClass.contains("GALAXY") -> drawGalaxyProfile(canvas)
            shipClass.contains("CROSSFIELD") -> drawCrossfieldProfile(canvas)
            shipClass.contains("NX") -> drawNxProfile(canvas)
            else -> drawIntrepidProfile(canvas)
        }
        canvas.drawLine(32f, 107f, 306f, 107f, dimCyan)
        canvas.drawLine(32f, 104f, 32f, 110f, orange)
        canvas.drawLine(306f, 104f, 306f, 110f, orange)
    }

    private fun drawIntrepidProfile(canvas: Canvas) {
        // Intrepid: flattened arrowhead primary hull, compact ventral engineering
        // section and swept, closely integrated nacelles.
        val primary = Path().apply {
            moveTo(37f, 80f); cubicTo(47f, 69f, 88f, 66f, 129f, 75f)
            lineTo(148f, 80f); cubicTo(125f, 87f, 76f, 89f, 37f, 82f); close()
        }
        canvas.drawPath(primary, cyan)
        canvas.drawLine(47f, 79f, 133f, 79f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(112f, 82f); lineTo(153f, 82f); lineTo(179f, 87f)
            lineTo(212f, 87f); lineTo(229f, 91f); lineTo(198f, 96f)
            lineTo(151f, 91f); lineTo(125f, 87f); close()
        }, cyan)
        canvas.drawLine(151f, 88f, 218f, 90f, dimCyan)
        // Voyager's nacelles sit high and sweep aft from the compact hull.
        canvas.drawPath(Path().apply {
            moveTo(130f, 76f); lineTo(158f, 66f); lineTo(183f, 66f)
            lineTo(171f, 80f); lineTo(155f, 84f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(132f, 88f); lineTo(158f, 98f); lineTo(183f, 98f)
            lineTo(171f, 85f); lineTo(155f, 83f); close()
        }, cyan)
        drawNacelle(canvas, RectF(169f, 64f, 286f, 71f), true)
        drawNacelle(canvas, RectF(169f, 94f, 286f, 101f), false)
        canvas.drawLine(42f, 75f, 42f, 84f, orange)
        canvas.drawLine(195f, 84f, 224f, 84f, dimCyan)
        canvas.drawCircle(224f, 84f, 1.8f, orange)
    }

    private fun drawConstitutionProfile(canvas: Canvas) {
        // Constitution: unmistakable saucer, narrow connecting neck, cigar-shaped
        // secondary hull and nacelles carried on long swept pylons.
        val saucer = Path().apply {
            moveTo(37f, 79f); cubicTo(44f, 68f, 80f, 66f, 111f, 73f)
            cubicTo(124f, 76f, 130f, 80f, 119f, 84f)
            cubicTo(91f, 90f, 52f, 87f, 37f, 82f); close()
        }
        canvas.drawPath(saucer, cyan)
        canvas.drawLine(43f, 78f, 118f, 78f, dimCyan)
        canvas.drawCircle(79f, 70.5f, 2.1f, orange)
        canvas.drawPath(Path().apply {
            moveTo(111f, 79f); lineTo(151f, 79f); lineTo(166f, 84f)
            lineTo(151f, 88f); lineTo(115f, 84f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(143f, 82f); lineTo(176f, 78f); lineTo(224f, 81f)
            lineTo(247f, 85f); lineTo(229f, 90f); lineTo(179f, 91f)
            lineTo(150f, 87f); close()
        }, cyan)
        canvas.drawLine(165f, 85f, 238f, 85f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(154f, 80f); lineTo(177f, 68f); lineTo(192f, 68f); lineTo(181f, 84f)
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(154f, 88f); lineTo(177f, 98f); lineTo(192f, 98f); lineTo(181f, 87f)
        }, cyan)
        drawNacelle(canvas, RectF(178f, 64f, 296f, 71f), true)
        drawNacelle(canvas, RectF(178f, 95f, 296f, 102f), false)
        canvas.drawCircle(246f, 85f, 2f, orange)
    }

    private fun drawGalaxyProfile(canvas: Canvas) {
        // Galaxy: very broad, deep saucer and large secondary hull with the
        // characteristic long nacelle pylons and widely separated engines.
        val saucer = Path().apply {
            moveTo(35f, 80f); cubicTo(41f, 65f, 91f, 62f, 137f, 71f)
            cubicTo(153f, 74f, 160f, 80f, 148f, 85f)
            cubicTo(110f, 94f, 54f, 89f, 35f, 83f); close()
        }
        canvas.drawPath(saucer, cyan)
        canvas.drawLine(43f, 78f, 147f, 78f, dimCyan)
        canvas.drawCircle(93f, 67f, 2.4f, orange)
        canvas.drawPath(Path().apply {
            moveTo(132f, 81f); lineTo(171f, 81f); lineTo(185f, 87f)
            lineTo(169f, 92f); lineTo(139f, 88f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(160f, 82f); lineTo(194f, 78f); lineTo(247f, 80f)
            lineTo(270f, 85f); lineTo(247f, 91f); lineTo(195f, 93f)
            lineTo(166f, 88f); close()
        }, cyan)
        canvas.drawLine(179f, 86f, 259f, 86f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(165f, 82f); lineTo(191f, 67f); lineTo(207f, 67f); lineTo(190f, 84f)
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(165f, 89f); lineTo(191f, 100f); lineTo(207f, 100f); lineTo(190f, 90f)
        }, cyan)
        drawNacelle(canvas, RectF(188f, 63f, 300f, 70f), true)
        drawNacelle(canvas, RectF(188f, 97f, 300f, 104f), false)
        canvas.drawCircle(267f, 86f, 2.1f, orange)
    }

    private fun drawCrossfieldProfile(canvas: Canvas) {
        // Crossfield: flattened, broad forward saucer and a narrow central hull;
        // the paired nacelles are long, separated and supported by angular pylons.
        val saucer = Path().apply {
            moveTo(36f, 80f); cubicTo(44f, 69f, 79f, 67f, 112f, 73f)
            lineTo(133f, 79f); cubicTo(114f, 87f, 68f, 88f, 36f, 82f); close()
        }
        canvas.drawPath(saucer, cyan)
        canvas.drawLine(43f, 79f, 126f, 79f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(113f, 80f); lineTo(147f, 78f); lineTo(177f, 83f)
            lineTo(206f, 85f); lineTo(191f, 90f); lineTo(154f, 89f)
            lineTo(126f, 86f); close()
        }, cyan)
        canvas.drawLine(141f, 84f, 199f, 86f, dimCyan)
        // Broad, angled support struts are a key Crossfield silhouette cue.
        canvas.drawPath(Path().apply {
            moveTo(126f, 78f); lineTo(158f, 65f); lineTo(180f, 65f)
            lineTo(169f, 72f); lineTo(151f, 83f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(126f, 87f); lineTo(158f, 101f); lineTo(180f, 101f)
            lineTo(169f, 94f); lineTo(151f, 84f); close()
        }, cyan)
        drawNacelle(canvas, RectF(164f, 62f, 301f, 69f), true)
        drawNacelle(canvas, RectF(164f, 97f, 301f, 104f), false)
        canvas.drawCircle(118f, 77f, 2f, orange)
    }

    private fun drawNxProfile(canvas: Canvas) {
        // NX-class: no large detached saucer. The forward hull is a long,
        // flattened wedge, with compact paired nacelles close to the hull.
        val primary = Path().apply {
            moveTo(35f, 82f); lineTo(56f, 75f); cubicTo(91f, 70f, 129f, 73f, 163f, 79f)
            lineTo(193f, 82f); lineTo(228f, 85f); lineTo(210f, 90f)
            lineTo(157f, 92f); lineTo(94f, 88f); close()
        }
        canvas.drawPath(primary, cyan)
        canvas.drawLine(51f, 81f, 211f, 85f, dimCyan)
        canvas.drawPath(Path().apply {
            moveTo(91f, 78f); lineTo(115f, 69f); lineTo(141f, 69f)
            lineTo(157f, 80f); lineTo(138f, 84f); close()
        }, cyan)
        canvas.drawPath(Path().apply {
            moveTo(100f, 87f); lineTo(122f, 96f); lineTo(145f, 96f)
            lineTo(158f, 88f); lineTo(138f, 85f); close()
        }, cyan)
        drawNacelle(canvas, RectF(122f, 65f, 267f, 71f), true)
        drawNacelle(canvas, RectF(122f, 94f, 267f, 100f), false)
        canvas.drawLine(39f, 80f, 39f, 85f, orange)
        canvas.drawCircle(214f, 85f, 1.8f, orange)
    }

    private fun drawNacelle(canvas: Canvas, rect: RectF, upper: Boolean) {
        canvas.drawRoundRect(rect, 3.2f, 3.2f, cyan)
        val cy = rect.centerY()
        canvas.drawLine(rect.left + 8f, cy, rect.right - 8f, cy, dimCyan)
        val capX = if (upper) rect.left + 4f else rect.left + 4f
        canvas.drawLine(capX, rect.top + 1.4f, capX, rect.bottom - 1.4f, orange)
        canvas.drawLine(rect.right - 5f, rect.top + 1.4f, rect.right - 5f, rect.bottom - 1.4f, orange)
    }
}
