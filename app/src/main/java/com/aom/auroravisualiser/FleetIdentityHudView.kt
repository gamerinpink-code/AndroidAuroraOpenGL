package com.aom.auroravisualiser

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.view.View
import kotlin.math.min

/**
 * Compact LCARS fleet identifier with class-specific technical side profiles.
 * The profile artwork is fitted by its intrinsic aspect ratio so the ship geometry
 * is never stretched to fill the HUD.
 */
class FleetIdentityHudView(
    context: Context,
    private val desiredWidth: Int,
    private val desiredHeight: Int
) : View(context) {

    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(242, 3, 8, 18)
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
    private val profileBed = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(34, 72, 166, 205)
        strokeWidth = 0.45f
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(46, 45, 165, 255)
        style = Paint.Style.FILL
    }
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 105, 190, 215)
        strokeWidth = 0.7f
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

        // Recessed engineering-display bed, subtle depth grid and scale ticks.
        val profileArea = RectF(25f, 60f, 366f, 100f)
        profileBed.shader = LinearGradient(
            profileArea.left, profileArea.top, profileArea.left, profileArea.bottom,
            intArrayOf(Color.rgb(8, 28, 48), Color.rgb(4, 12, 25), Color.rgb(9, 23, 39)),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(profileArea, 3f, 3f, profileBed)
        profileBed.shader = null
        for (x in 39..351 step 20) {
            canvas.drawLine(x.toFloat(), 62f, x.toFloat(), 98f, grid)
        }
        for (y in 68..94 step 13) {
            canvas.drawLine(27f, y.toFloat(), 364f, y.toFloat(), grid)
        }
        for (x in 42..350 step 34) {
            canvas.drawLine(x.toFloat(), 96f, x.toFloat(), 99f, guide)
        }
        canvas.drawRoundRect(RectF(26f, 61f, 365f, 99f), 2f, 2f, glow)

        // Draw a faint displaced hull pass for dimensional separation, then the
        // crisp cyan technical linework. Intrinsic dimensions preserve ship shape.
        profileDrawable?.let { drawable ->
            val intrinsicW = drawable.intrinsicWidth.coerceAtLeast(1).toFloat()
            val intrinsicH = drawable.intrinsicHeight.coerceAtLeast(1).toFloat()
            val availableW = 334f
            val availableH = 36f
            val fit = min(availableW / intrinsicW, availableH / intrinsicH)
            val drawW = intrinsicW * fit
            val drawH = intrinsicH * fit
            val left = 195f - drawW / 2f
            val top = 79.5f - drawH / 2f

            val profileSave = canvas.save()
            canvas.translate(left, top + 1.25f)
            canvas.scale(fit, fit)
            drawable.alpha = 72
            drawable.setBounds(0, 0, intrinsicW.toInt(), intrinsicH.toInt())
            drawable.draw(canvas)
            canvas.restoreToCount(profileSave)

            val crispSave = canvas.save()
            canvas.translate(left, top)
            canvas.scale(fit, fit)
            drawable.alpha = 255
            drawable.setBounds(0, 0, intrinsicW.toInt(), intrinsicH.toInt())
            drawable.draw(canvas)
            canvas.restoreToCount(crispSave)
        } ?: canvas.drawText("CLASS PROFILE UNAVAILABLE", 28f, 83f, micro)

        canvas.drawLine(27f, 102f, 365f, 102f, divider)
        canvas.drawText("SIDE ELEVATION", 28f, 109f, micro)
        canvas.drawText("FLEET DATABASE", 300f, 109f, micro)

        canvas.restoreToCount(save)
    }
}
