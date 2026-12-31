package com.aom.auroravisualiser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View

/**
 * Compact LCARS fleet identifier.
 *
 * Each class is rendered from its own Android VectorDrawable asset. The assets are
 * original, simplified side-elevation interpretations guided by published profile
 * references; no blueprint sheet or third-party raster artwork is bundled.
 */
class FleetIdentityHudView(
    context: Context,
    private val desiredWidth: Int,
    private val desiredHeight: Int
) : View(context) {

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(238, 3, 8, 18)
    }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f
        color = Color.rgb(65, 190, 220)
    }
    private val headerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(18, 29, 45)
    }
    private val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(160, 75, 151, 187)
        strokeWidth = 0.65f
    }
    private val orangeRail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 164, 83)
    }
    private val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(241, 248, 255)
        textSize = 15.5f
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(189, 145, 255)
        textSize = 9.3f
        typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }
    private val micro = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(105, 190, 215)
        textSize = 7f
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }

    private var shipName = "U.S.S. VOYAGER"
    private var registry = "NCC-74656"
    private var shipClass = "INTREPID-CLASS"
    private var profileDrawable: Drawable? =
        context.getDrawable(R.drawable.fleet_profile_intrepid)?.mutate()

    fun setShipIdentity(name: String, registry: String, shipClass: String) {
        this.shipName = name.uppercase()
        this.registry = registry.uppercase()
        this.shipClass = shipClass.uppercase().replace(" CLASS", "-CLASS")
        val profileId = when {
            this.shipClass.contains("INTREPID") -> R.drawable.fleet_profile_intrepid
            this.shipClass.contains("CONSTITUTION") -> R.drawable.fleet_profile_constitution
            this.shipClass.contains("GALAXY") -> R.drawable.fleet_profile_galaxy
            this.shipClass.contains("CROSSFIELD") -> R.drawable.fleet_profile_crossfield
            this.shipClass.contains("NX") -> R.drawable.fleet_profile_nx
            else -> 0
        }
        profileDrawable = if (profileId != 0) context.getDrawable(profileId)?.mutate() else null
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(desiredWidth, widthMeasureSpec),
            resolveSize(desiredHeight, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        canvas.scale(width / 380f, height / 112f)

        canvas.drawRoundRect(RectF(0.7f, 0.7f, 379.3f, 111.3f), 10f, 10f, bg)
        canvas.drawRoundRect(RectF(0.7f, 0.7f, 379.3f, 111.3f), 10f, 10f, border)

        // LCARS identity rail and restrained top information band.
        canvas.drawRoundRect(RectF(7f, 7f, 17f, 105f), 4f, 4f, orangeRail)
        canvas.drawRoundRect(RectF(23f, 7f, 372f, 22f), 5f, 5f, headerBg)
        canvas.drawText("STARFLEET  /  VESSEL IDENTIFICATION", 31f, 17.5f, micro)

        // Ship name and registry remain anchored at the upper-left of the panel.
        canvas.drawText(shipName, 27f, 42f, title)
        canvas.drawText("$registry   /   $shipClass", 28f, 54f, sub)
        canvas.drawLine(27f, 58f, 365f, 58f, divider)

        // Dedicated class artwork: the profile is an asset, not a text glyph or a
        // shared generic drawing. One true side elevation is shown per vessel class.
        profileDrawable?.let { drawable ->
            drawable.setBounds(24, 60, 366, 99)
            drawable.draw(canvas)
        } ?: canvas.drawText("CLASS PROFILE UNAVAILABLE", 28f, 83f, micro)

        canvas.drawLine(27f, 102f, 365f, 102f, divider)
        canvas.drawText("SIDE ELEVATION", 28f, 109f, micro)
        canvas.drawText("FLEET DATABASE", 300f, 109f, micro)

        canvas.restoreToCount(save)
    }
}
