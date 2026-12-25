package com.aom.auroravisualiser.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.opengl.GLES30
import android.opengl.GLUtils
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object StarshipDecalAtlas {

    const val ATLAS_WIDTH = 2048
    const val ATLAS_HEIGHT = 2048
    const val BAND_WIDTH = 1024f
    const val BAND_HEIGHT = 640f
    const val BAND_STRIDE = 682f

    fun createAtlasTexture(): Int {
        val bitmap = Bitmap.createBitmap(ATLAS_WIDTH, ATLAS_HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        val boldCond = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        val boldSans = Typeface.create("sans-serif", Typeface.BOLD)

        canvas.save()
        drawVoyagerBand(canvas, 0f, boldCond, boldSans)
        canvas.restore()

        canvas.save()
        canvas.translate(BAND_WIDTH, 0f)
        drawEnterpriseTosBand(canvas, 0f, boldCond, boldSans)
        canvas.restore()

        canvas.save()
        drawEnterpriseDBand(canvas, BAND_STRIDE, boldCond, boldSans)
        canvas.restore()

        canvas.save()
        canvas.translate(BAND_WIDTH, 0f)
        drawDiscoveryBand(canvas, BAND_STRIDE, boldCond, boldSans)
        canvas.restore()

        val texIds = IntArray(1)
        GLES30.glGenTextures(1, texIds, 0)
        val texId = texIds[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        bitmap.recycle()
        return texId
    }

    private fun makeTextPaint(typeface: Typeface, size: Float, color: Int, letterSpacing: Float = 0.08f): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            textSize = size
            this.color = color
            this.letterSpacing = letterSpacing
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
        }
    }

    private fun makeOutlinePaint(typeface: Typeface, size: Float, color: Int, strokeW: Float, letterSpacing: Float = 0.08f): Paint {
        return Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            textSize = size
            this.color = color
            this.letterSpacing = letterSpacing
            style = Paint.Style.STROKE
            strokeWidth = strokeW
            strokeJoin = Paint.Join.ROUND
            textAlign = Paint.Align.CENTER
        }
    }

    private fun drawTextWithSoftEdge(
        canvas: Canvas,
        text: String,
        cx: Float,
        baselineY: Float,
        fillPaint: Paint,
        edgePaint: Paint?
    ) {
        if (edgePaint != null) {
            canvas.drawText(text, cx, baselineY, edgePaint)
        }
        canvas.drawText(text, cx, baselineY, fillPaint)
    }

    private fun drawCurvedText(
        canvas: Canvas,
        text: String,
        path: Path,
        fillPaint: Paint,
        edgePaint: Paint? = null,
        vOffset: Float = 0f
    ) {
        if (edgePaint != null) {
            canvas.drawTextOnPath(text, path, 0f, vOffset, edgePaint)
        }
        canvas.drawTextOnPath(text, path, 0f, vOffset, fillPaint)
    }

    private fun makeArcPath(cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Float, sweepDeg: Float): Path {
        return Path().apply {
            addArc(RectF(cx - rx, cy - ry, cx + rx, cy + ry), startDeg, sweepDeg)
        }
    }

    private fun drawVoyagerBand(canvas: Canvas, topY: Float, boldCond: Typeface, boldSans: Typeface) {
        val darkInk = Color.argb(242, 22, 28, 38)
        val lightRim = Color.argb(190, 220, 232, 245)
        val accentRed = Color.argb(230, 178, 42, 34)
        val accentSlate = Color.argb(215, 70, 96, 128)

        val dCx = 256f
        val dCy = topY + 256f
        canvas.save()
        canvas.clipRect(0f, topY, 512f, topY + 512f)

        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        stripePaint.color = accentSlate
        stripePaint.strokeWidth = 5f
        canvas.drawArc(RectF(dCx - 178f, dCy - 208f, dCx + 178f, dCy + 190f), 198f, 144f, false, stripePaint)
        stripePaint.color = accentRed
        stripePaint.strokeWidth = 3.5f
        canvas.drawArc(RectF(dCx - 188f, dCy - 216f, dCx + 188f, dCy + 200f), 205f, 130f, false, stripePaint)

        stripePaint.color = Color.argb(165, 38, 48, 62)
        stripePaint.strokeWidth = 2.5f
        canvas.drawLine(dCx - 165f, dCy + 20f, dCx - 115f, dCy - 145f, stripePaint)
        canvas.drawLine(dCx + 165f, dCy + 20f, dCx + 115f, dCy - 145f, stripePaint)

        val nameArc = makeArcPath(dCx, dCy - 8f, 138f, 165f, 206f, 128f)
        drawCurvedText(
            canvas, "U.S.S. VOYAGER", nameArc,
            makeTextPaint(boldCond, 30f, darkInk, 0.14f),
            makeOutlinePaint(boldCond, 30f, lightRim, 3.2f, 0.14f),
            vOffset = 0f
        )

        val regArc = makeArcPath(dCx, dCy + 18f, 126f, 132f, 212f, 116f)
        drawCurvedText(
            canvas, "NCC-74656", regArc,
            makeTextPaint(boldSans, 34f, darkInk, 0.12f),
            makeOutlinePaint(boldSans, 34f, lightRim, 3.4f, 0.12f),
            vOffset = 0f
        )

        val flankFill = makeTextPaint(boldCond, 19f, darkInk, 0.10f)
        val flankEdge = makeOutlinePaint(boldCond, 19f, lightRim, 2.2f, 0.10f)
        canvas.save()
        canvas.rotate(-72f, dCx - 142f, dCy + 68f)
        drawTextWithSoftEdge(canvas, "NCC-74656", dCx - 142f, dCy + 74f, flankFill, flankEdge)
        canvas.restore()
        canvas.save()
        canvas.rotate(72f, dCx + 142f, dCy + 68f)
        drawTextWithSoftEdge(canvas, "NCC-74656", dCx + 142f, dCy + 74f, flankFill, flankEdge)
        canvas.restore()
        canvas.restore()

        val vCx = 768f
        val vCy = topY + 256f
        canvas.save()
        canvas.clipRect(512f, topY, 1024f, topY + 512f)
        stripePaint.color = accentSlate
        stripePaint.strokeWidth = 4f
        canvas.drawArc(RectF(vCx - 165f, vCy - 185f, vCx + 165f, vCy + 175f), 205f, 130f, false, stripePaint)
        drawTextWithSoftEdge(
            canvas, "NCC-74656", vCx, vCy - 62f,
            makeTextPaint(boldSans, 40f, darkInk, 0.11f),
            makeOutlinePaint(boldSans, 40f, lightRim, 3.6f, 0.11f)
        )
        drawTextWithSoftEdge(
            canvas, "U.S.S. VOYAGER", vCx, vCy + 106f,
            makeTextPaint(boldCond, 24f, darkInk, 0.14f),
            makeOutlinePaint(boldCond, 24f, lightRim, 2.6f, 0.14f)
        )
        canvas.restore()

        drawSideStrip(
            canvas, topY + 512f,
            shipName = "U.S.S. VOYAGER",
            registry = "NCC-74656",
            stripePrimary = accentRed,
            stripeSecondary = accentSlate,
            ink = darkInk,
            rim = lightRim,
            boldCond = boldCond,
            boldSans = boldSans
        )
    }

    private fun drawEnterpriseTosBand(canvas: Canvas, topY: Float, boldCond: Typeface, boldSans: Typeface) {
        val tosInk = Color.argb(245, 16, 18, 22)
        val tosRim = Color.argb(185, 228, 234, 240)
        val tosRed = Color.argb(235, 194, 34, 26)
        val tosCharcoal = Color.argb(220, 48, 52, 60)

        val dCx = 256f
        val dCy = topY + 256f
        canvas.save()
        canvas.clipRect(0f, topY, 512f, topY + 512f)

        val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
        }
        stripe.color = tosCharcoal
        stripe.strokeWidth = 3f
        canvas.drawCircle(dCx, dCy, 222f, stripe)
        stripe.color = tosRed
        stripe.strokeWidth = 5f
        canvas.drawArc(RectF(dCx - 208f, dCy - 208f, dCx + 208f, dCy + 208f), 192f, 156f, false, stripe)
        canvas.drawArc(RectF(dCx - 208f, dCy - 208f, dCx + 208f, dCy + 208f), 26f, 128f, false, stripe)

        stripe.color = Color.argb(150, 32, 36, 44)
        stripe.strokeWidth = 2.2f
        for (deg in 0 until 360 step 30) {
            val rad = deg * (PI / 180.0)
            canvas.drawLine(
                dCx + (cos(rad) * 140.0).toFloat(), dCy + (sin(rad) * 140.0).toFloat(),
                dCx + (cos(rad) * 204.0).toFloat(), dCy + (sin(rad) * 204.0).toFloat(),
                stripe
            )
        }

        val nameArc = makeArcPath(dCx, dCy, 174f, 174f, 200f, 140f)
        drawCurvedText(
            canvas, "U.S.S. ENTERPRISE", nameArc,
            makeTextPaint(boldCond, 32f, tosInk, 0.12f),
            makeOutlinePaint(boldCond, 32f, tosRim, 3.0f, 0.12f)
        )

        drawTextWithSoftEdge(
            canvas, "NCC-1701", dCx, dCy - 92f,
            makeTextPaint(boldSans, 48f, tosInk, 0.08f),
            makeOutlinePaint(boldSans, 48f, tosRim, 3.8f, 0.08f)
        )

        val aftArc = makeArcPath(dCx, dCy, 160f, 160f, 142f, -104f)
        drawCurvedText(
            canvas, "NCC-1701", aftArc,
            makeTextPaint(boldCond, 24f, tosInk, 0.12f),
            makeOutlinePaint(boldCond, 24f, tosRim, 2.5f, 0.12f)
        )
        canvas.restore()

        val vCx = 768f
        val vCy = topY + 256f
        canvas.save()
        canvas.clipRect(512f, topY, 1024f, topY + 512f)
        stripe.color = tosCharcoal
        stripe.strokeWidth = 3f
        canvas.drawCircle(vCx, vCy, 212f, stripe)
        drawTextWithSoftEdge(
            canvas, "NCC-1701", vCx, vCy - 68f,
            makeTextPaint(boldSans, 46f, tosInk, 0.09f),
            makeOutlinePaint(boldSans, 46f, tosRim, 3.6f, 0.09f)
        )
        drawTextWithSoftEdge(
            canvas, "U.S.S. ENTERPRISE", vCx, vCy + 114f,
            makeTextPaint(boldCond, 26f, tosInk, 0.12f),
            makeOutlinePaint(boldCond, 26f, tosRim, 2.6f, 0.12f)
        )
        canvas.restore()

        drawSideStrip(
            canvas, topY + 512f,
            shipName = "U.S.S. ENTERPRISE",
            registry = "NCC-1701",
            stripePrimary = tosRed,
            stripeSecondary = Color.argb(235, 224, 156, 36),
            ink = tosInk,
            rim = tosRim,
            boldCond = boldCond,
            boldSans = boldSans
        )
    }

    private fun drawEnterpriseDBand(canvas: Canvas, topY: Float, boldCond: Typeface, boldSans: Typeface) {
        val dInk = Color.argb(242, 20, 24, 34)
        val dRim = Color.argb(195, 226, 232, 244)
        val dBurgundy = Color.argb(235, 168, 32, 42)
        val dBlue = Color.argb(220, 56, 98, 154)

        val dCx = 256f
        val dCy = topY + 256f
        canvas.save()
        canvas.clipRect(0f, topY, 512f, topY + 512f)

        val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
        stripe.color = dBurgundy
        stripe.strokeWidth = 6f
        canvas.drawOval(RectF(dCx - 224f, dCy - 200f, dCx + 224f, dCy + 200f), stripe)
        stripe.color = dBlue
        stripe.strokeWidth = 3f
        canvas.drawOval(RectF(dCx - 210f, dCy - 186f, dCx + 210f, dCy + 186f), stripe)

        val nameArc = makeArcPath(dCx, dCy + 6f, 186f, 166f, 202f, 136f)
        drawCurvedText(
            canvas, "U.S.S. ENTERPRISE", nameArc,
            makeTextPaint(boldCond, 30f, dInk, 0.14f),
            makeOutlinePaint(boldCond, 30f, dRim, 3.0f, 0.14f)
        )

        drawTextWithSoftEdge(
            canvas, "NCC-1701-D", dCx, dCy - 86f,
            makeTextPaint(boldSans, 44f, dInk, 0.08f),
            makeOutlinePaint(boldSans, 44f, dRim, 3.8f, 0.08f)
        )

        stripe.color = dBurgundy
        stripe.strokeWidth = 4f
        canvas.drawLine(dCx - 170f, dCy + 104f, dCx - 78f, dCy + 148f, stripe)
        canvas.drawLine(dCx + 170f, dCy + 104f, dCx + 78f, dCy + 148f, stripe)
        canvas.restore()

        val vCx = 768f
        val vCy = topY + 256f
        canvas.save()
        canvas.clipRect(512f, topY, 1024f, topY + 512f)
        stripe.color = dBlue
        stripe.strokeWidth = 4f
        canvas.drawOval(RectF(vCx - 210f, vCy - 186f, vCx + 210f, vCy + 186f), stripe)
        drawTextWithSoftEdge(
            canvas, "NCC-1701-D", vCx, vCy - 60f,
            makeTextPaint(boldSans, 42f, dInk, 0.09f),
            makeOutlinePaint(boldSans, 42f, dRim, 3.6f, 0.09f)
        )
        drawTextWithSoftEdge(
            canvas, "U.S.S. ENTERPRISE", vCx, vCy + 108f,
            makeTextPaint(boldCond, 24f, dInk, 0.14f),
            makeOutlinePaint(boldCond, 24f, dRim, 2.5f, 0.14f)
        )
        canvas.restore()

        drawSideStrip(
            canvas, topY + 512f,
            shipName = "U.S.S. ENTERPRISE",
            registry = "NCC-1701-D",
            stripePrimary = dBurgundy,
            stripeSecondary = dBlue,
            ink = dInk,
            rim = dRim,
            boldCond = boldCond,
            boldSans = boldSans
        )
    }

    private fun drawDiscoveryBand(canvas: Canvas, topY: Float, boldCond: Typeface, boldSans: Typeface) {
        val dInk = Color.argb(245, 18, 22, 30)
        val dRim = Color.argb(200, 224, 234, 246)
        val dCopper = Color.argb(235, 198, 128, 62)
        val dCyan = Color.argb(225, 56, 186, 238)

        val dCx = 256f
        val dCy = topY + 256f
        canvas.save()
        canvas.clipRect(0f, topY, 512f, topY + 512f)

        val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.BUTT
        }
        stripe.color = dCopper
        stripe.strokeWidth = 5f
        canvas.drawCircle(dCx, dCy, 236f, stripe)
        stripe.color = dCyan
        stripe.strokeWidth = 3f
        canvas.drawCircle(dCx, dCy, 180f, stripe)

        val nameArc = makeArcPath(dCx, dCy, 212f, 212f, 204f, 132f)
        drawCurvedText(
            canvas, "U.S.S. DISCOVERY", nameArc,
            makeTextPaint(boldCond, 24f, dInk, 0.14f),
            makeOutlinePaint(boldCond, 24f, dRim, 2.8f, 0.14f)
        )

        val aftArc = makeArcPath(dCx, dCy, 206f, 206f, 128f, -76f)
        drawCurvedText(
            canvas, "NCC-1031", aftArc,
            makeTextPaint(boldSans, 22f, dInk, 0.12f),
            makeOutlinePaint(boldSans, 22f, dRim, 2.6f, 0.12f)
        )

        val flankFill = makeTextPaint(boldCond, 18f, dInk, 0.10f)
        val flankEdge = makeOutlinePaint(boldCond, 18f, dRim, 2.2f, 0.10f)
        canvas.save()
        canvas.rotate(-90f, dCx - 206f, dCy)
        drawTextWithSoftEdge(canvas, "NCC-1031", dCx - 206f, dCy + 6f, flankFill, flankEdge)
        canvas.restore()
        canvas.save()
        canvas.rotate(90f, dCx + 206f, dCy)
        drawTextWithSoftEdge(canvas, "NCC-1031", dCx + 206f, dCy + 6f, flankFill, flankEdge)
        canvas.restore()
        canvas.restore()

        val vCx = 768f
        val vCy = topY + 256f
        canvas.save()
        canvas.clipRect(512f, topY, 1024f, topY + 512f)
        stripe.color = dCopper
        stripe.strokeWidth = 4f
        canvas.drawCircle(vCx, vCy, 234f, stripe)
        stripe.color = dCyan
        stripe.strokeWidth = 3f
        canvas.drawCircle(vCx, vCy, 182f, stripe)
        val vNameArc = makeArcPath(vCx, vCy, 210f, 210f, 208f, 124f)
        drawCurvedText(
            canvas, "NCC-1031", vNameArc,
            makeTextPaint(boldSans, 24f, dInk, 0.12f),
            makeOutlinePaint(boldSans, 24f, dRim, 2.8f, 0.12f)
        )
        val vAftArc = makeArcPath(vCx, vCy, 206f, 206f, 134f, -88f)
        drawCurvedText(
            canvas, "U.S.S. DISCOVERY", vAftArc,
            makeTextPaint(boldCond, 20f, dInk, 0.12f),
            makeOutlinePaint(boldCond, 20f, dRim, 2.4f, 0.12f)
        )
        canvas.restore()

        drawSideStrip(
            canvas, topY + 512f,
            shipName = "U.S.S. DISCOVERY",
            registry = "NCC-1031",
            stripePrimary = dCopper,
            stripeSecondary = dCyan,
            ink = dInk,
            rim = dRim,
            boldCond = boldCond,
            boldSans = boldSans
        )
    }

    private fun drawSideStrip(
        canvas: Canvas,
        stripTop: Float,
        shipName: String,
        registry: String,
        stripePrimary: Int,
        stripeSecondary: Int,
        ink: Int,
        rim: Int,
        boldCond: Typeface,
        boldSans: Typeface
    ) {
        canvas.save()
        canvas.clipRect(0f, stripTop, 1024f, stripTop + 128f)

        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, stripTop, 1024f, stripTop,
                intArrayOf(Color.TRANSPARENT, stripePrimary, stripePrimary, Color.TRANSPARENT),
                floatArrayOf(0.02f, 0.14f, 0.86f, 0.98f),
                Shader.TileMode.CLAMP
            )
            style = Paint.Style.FILL
        }
        val barPath = Path().apply {
            moveTo(28f, stripTop + 86f)
            lineTo(996f, stripTop + 86f)
            lineTo(968f, stripTop + 102f)
            lineTo(56f, stripTop + 102f)
            close()
        }
        canvas.drawPath(barPath, barPaint)

        val subBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = stripeSecondary
            style = Paint.Style.FILL
        }
        canvas.drawRect(86f, stripTop + 106f, 938f, stripTop + 113f, subBarPaint)

        val label = "$shipName   $registry"
        drawTextWithSoftEdge(
            canvas, label, 512f, stripTop + 70f,
            makeTextPaint(boldSans, 48f, ink, 0.08f),
            makeOutlinePaint(boldSans, 48f, rim, 4.0f, 0.08f)
        )
        canvas.restore()
    }
}
