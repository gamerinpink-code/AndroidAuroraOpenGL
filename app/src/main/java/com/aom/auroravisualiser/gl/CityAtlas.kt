package com.aom.auroravisualiser.gl

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural offscreen Canvas texture generator for Neon City v32.
 * Uses raw ByteBuffer RGBA8 uploads (never GLUtils.texImage2D) so alpha channels
 * store unpremultiplied wetness / mask data faithfully.
 *
 * Orientation:
 *  - Building facades upload with flipY = true so v = 0 maps to ground (Canvas bottom)
 *    and v = 1 maps to roofline (Canvas top).
 *  - Ground road texture uploads with flipY = false so v = 0 maps to ROAD_MIN_Z (-88)
 *    and v = 1 maps to ROAD_MAX_Z (+48).
 */
internal object CityAtlas {

    const val ROAD_MIN_X = -68f
    const val ROAD_MAX_X = 68f
    const val ROAD_MIN_Z = -88f
    const val ROAD_MAX_Z = 48f

    const val MAIN_HALF_W = 9.6f
    const val CROSS_HALF_W = 6.8f
    const val MAIN_SIDEWALK_W = 2.6f
    const val CROSS_SIDEWALK_W = 2.4f
    const val MAIN_BUILD_CLEAR_X = 13.4f
    const val CROSS_BUILD_CLEAR_Z = 10.2f

    val MAIN_LANES_OUT = floatArrayOf(-7.9f, -5.0f, -2.2f)
    val MAIN_LANES_IN = floatArrayOf(2.2f, 5.0f, 7.9f)
    val CROSS_LANES_E = floatArrayOf(-4.8f, -2.0f)
    val CROSS_LANES_W = floatArrayOf(2.0f, 4.8f)

    class Textures(
        val roadTex: Int,
        val slabTex: Int,
        val towerTex: Int,
        val darkTex: Int,
        val landmarkTex: Int,
        val officeBandTex: Int,
        val resiWarmTex: Int,
        val brutalistTex: Int,
        val glassDiagTex: Int,
        val retailLowTex: Int
    )

    fun createAll(): Textures = Textures(
        roadTex = buildRoadMasterTexture(1024),
        slabTex = buildSlabFacade(512, 512),
        towerTex = buildTowerFacade(512, 512),
        darkTex = buildDarkFacade(256, 256),
        landmarkTex = buildLandmarkFacade(512, 256),
        officeBandTex = buildOfficeBandFacade(512, 512),
        resiWarmTex = buildResiWarmFacade(512, 512),
        brutalistTex = buildBrutalistFacade(256, 256),
        glassDiagTex = buildGlassDiagFacade(512, 512),
        retailLowTex = buildRetailLowFacade(512, 256)
    )

    private fun uploadBitmap(
        bmp: Bitmap,
        repeatS: Boolean,
        repeatT: Boolean,
        flipY: Boolean,
        alphaOverride: ByteArray? = null
    ): Int {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        bmp.recycle()

        val raw = ByteArray(w * h * 4)
        for (y in 0 until h) {
            val srcY = if (flipY) (h - 1 - y) else y
            val srcRow = srcY * w
            val dstRow = y * w
            for (x in 0 until w) {
                val c = px[srcRow + x]
                val di = (dstRow + x) * 4
                raw[di] = ((c ushr 16) and 0xFF).toByte()
                raw[di + 1] = ((c ushr 8) and 0xFF).toByte()
                raw[di + 2] = (c and 0xFF).toByte()
                raw[di + 3] = alphaOverride?.get(srcRow + x) ?: 0.toByte()
            }
        }

        val buf = ByteBuffer.allocateDirect(raw.size).order(ByteOrder.nativeOrder())
        buf.put(raw).position(0)

        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val tex = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S,
            if (repeatS) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        )
        GLES30.glTexParameteri(
            GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T,
            if (repeatT) GLES30.GL_REPEAT else GLES30.GL_CLAMP_TO_EDGE
        )
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, w, h, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf
        )
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return tex
    }

    private fun buildRoadMasterTexture(size: Int): Int {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(2901)

        // R = asphalt/marking albedo, G = cool lamp bounce, B = warm lamp bounce
        cv.drawColor(Color.rgb(10, 0, 0))

        val spanX = ROAD_MAX_X - ROAD_MIN_X
        val spanZ = ROAD_MAX_Z - ROAD_MIN_Z
        fun wx(x: Float): Float = (x - ROAD_MIN_X) / spanX * size
        fun wz(z: Float): Float = (z - ROAD_MIN_Z) / spanZ * size

        p.style = Paint.Style.FILL
        for (i in 0 until 260) {
            val rx = rng.nextFloat() * size
            val ry = rng.nextFloat() * size
            val rw = 14f + rng.nextFloat() * 68f
            val rh = 14f + rng.nextFloat() * 68f
            p.color = Color.rgb(8 + rng.nextInt(12), 0, 0)
            cv.drawRect(rx, ry, rx + rw, ry + rh, p)
        }

        // Bottom-left fenced vacant dark construction lot
        p.color = Color.rgb(16, 2, 1)
        cv.drawRect(wx(-52f), wz(11.5f), wx(-12.2f), wz(43.5f), p)
        p.color = Color.rgb(46, 5, 3)
        p.strokeWidth = 2.0f
        p.style = Paint.Style.STROKE
        cv.drawRect(wx(-52f), wz(11.5f), wx(-12.2f), wz(43.5f), p)
        p.style = Paint.Style.FILL

        // Paved concrete sidewalks
        p.color = Color.rgb(48, 2, 1)
        cv.drawRect(
            wx(-MAIN_HALF_W - MAIN_SIDEWALK_W), wz(ROAD_MIN_Z),
            wx(MAIN_HALF_W + MAIN_SIDEWALK_W), wz(ROAD_MAX_Z), p
        )
        cv.drawRect(
            wx(ROAD_MIN_X), wz(-CROSS_HALF_W - CROSS_SIDEWALK_W),
            wx(ROAD_MAX_X), wz(CROSS_HALF_W + CROSS_SIDEWALK_W), p
        )

        p.color = Color.rgb(26, 0, 0)
        p.strokeWidth = 1f
        var zj = ROAD_MIN_Z
        while (zj <= ROAD_MAX_Z) {
            cv.drawLine(wx(-MAIN_HALF_W - MAIN_SIDEWALK_W), wz(zj), wx(-MAIN_HALF_W), wz(zj), p)
            cv.drawLine(wx(MAIN_HALF_W), wz(zj), wx(MAIN_HALF_W + MAIN_SIDEWALK_W), wz(zj), p)
            zj += 3.5f
        }

        // Asphalt road surfaces
        p.color = Color.rgb(28, 0, 0)
        cv.drawRect(wx(-MAIN_HALF_W), wz(ROAD_MIN_Z), wx(MAIN_HALF_W), wz(ROAD_MAX_Z), p)
        cv.drawRect(wx(ROAD_MIN_X), wz(-CROSS_HALF_W), wx(ROAD_MAX_X), wz(CROSS_HALF_W), p)

        // Fine asphalt aggregate grain
        for (i in 0 until 2800) {
            val onMain = rng.nextBoolean()
            val gx = if (onMain) {
                wx(-MAIN_HALF_W + rng.nextFloat() * MAIN_HALF_W * 2f)
            } else {
                wx(ROAD_MIN_X + rng.nextFloat() * spanX)
            }
            val gz = if (onMain) {
                wz(ROAD_MIN_Z + rng.nextFloat() * spanZ)
            } else {
                wz(-CROSS_HALF_W + rng.nextFloat() * CROSS_HALF_W * 2f)
            }
            val v = 18 + rng.nextInt(26)
            p.color = Color.rgb(v, 0, 0)
            cv.drawRect(gx, gz, gx + 1.8f, gz + 1.8f, p)
        }

        // Tire-wear tracks
        p.color = Color.rgb(18, 0, 0)
        for (lx in MAIN_LANES_OUT + MAIN_LANES_IN) {
            cv.drawRect(wx(lx - 0.9f), wz(ROAD_MIN_Z), wx(lx + 0.9f), wz(-10.5f), p)
            cv.drawRect(wx(lx - 0.9f), wz(10.5f), wx(lx + 0.9f), wz(ROAD_MAX_Z), p)
        }
        for (lz in CROSS_LANES_E + CROSS_LANES_W) {
            cv.drawRect(wx(ROAD_MIN_X), wz(lz - 0.75f), wx(-12.5f), wz(lz + 0.75f), p)
            cv.drawRect(wx(12.5f), wz(lz - 0.75f), wx(ROAD_MAX_X), wz(lz + 0.75f), p)
        }

        // Utility manhole covers
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.2f
        for (mz in floatArrayOf(-54f, -34f, -18f, 18f, 34f)) {
            for (mx in floatArrayOf(-5.0f, 5.0f)) {
                p.color = Color.rgb(66, 0, 0)
                cv.drawCircle(wx(mx), wz(mz), 2.3f, p)
            }
        }
        p.style = Paint.Style.FILL

        // Curb highlight bevels
        p.color = Color.rgb(108, 4, 3)
        p.strokeWidth = 2.6f
        for (sx in floatArrayOf(-MAIN_HALF_W, MAIN_HALF_W)) {
            cv.drawLine(wx(sx), wz(ROAD_MIN_Z), wx(sx), wz(-CROSS_HALF_W), p)
            cv.drawLine(wx(sx), wz(CROSS_HALF_W), wx(sx), wz(ROAD_MAX_Z), p)
        }
        for (sz in floatArrayOf(-CROSS_HALF_W, CROSS_HALF_W)) {
            cv.drawLine(wx(ROAD_MIN_X), wz(sz), wx(-MAIN_HALF_W), wz(sz), p)
            cv.drawLine(wx(MAIN_HALF_W), wz(sz), wx(ROAD_MAX_X), wz(sz), p)
        }

        // Central concrete median island
        p.color = Color.rgb(58, 2, 2)
        cv.drawRect(wx(-0.72f), wz(ROAD_MIN_Z), wx(0.72f), wz(-10.8f), p)
        cv.drawRect(wx(-0.72f), wz(10.8f), wx(0.72f), wz(ROAD_MAX_Z), p)
        p.color = Color.rgb(195, 0, 0)
        p.strokeWidth = 1.6f
        for (mx in floatArrayOf(-0.85f, 0.85f)) {
            cv.drawLine(wx(mx), wz(ROAD_MIN_Z), wx(mx), wz(-11.0f), p)
            cv.drawLine(wx(mx), wz(11.0f), wx(mx), wz(ROAD_MAX_Z), p)
        }

        // Cross-street double centerline
        p.color = Color.rgb(180, 0, 0)
        for (mz in floatArrayOf(-0.22f, 0.22f)) {
            cv.drawLine(wx(ROAD_MIN_X), wz(mz), wx(-13.2f), wz(mz), p)
            cv.drawLine(wx(13.2f), wz(mz), wx(ROAD_MAX_X), wz(mz), p)
        }

        // Dashed lane dividers
        p.color = Color.rgb(220, 0, 0)
        p.strokeWidth = 1.8f
        for (lx in floatArrayOf(-6.45f, -3.6f, 3.6f, 6.45f)) {
            var z = ROAD_MIN_Z + 1f
            while (z < -12.6f) {
                cv.drawLine(wx(lx), wz(z), wx(lx), wz((z + 2.5f).coerceAtMost(-12.6f)), p)
                z += 5.2f
            }
            z = 12.6f
            while (z < ROAD_MAX_Z - 1f) {
                cv.drawLine(wx(lx), wz(z), wx(lx), wz((z + 2.5f).coerceAtMost(ROAD_MAX_Z)), p)
                z += 5.2f
            }
        }
        for (lz in floatArrayOf(-3.4f, 3.4f)) {
            var x = ROAD_MIN_X + 1f
            while (x < -14.8f) {
                cv.drawLine(wx(x), wz(lz), wx((x + 2.3f).coerceAtMost(-14.8f)), wz(lz), p)
                x += 4.8f
            }
            x = 14.8f
            while (x < ROAD_MAX_X - 1f) {
                cv.drawLine(wx(x), wz(lz), wx((x + 2.3f).coerceAtMost(ROAD_MAX_X)), wz(lz), p)
                x += 4.8f
            }
        }

        // Zebra crosswalks
        p.color = Color.rgb(225, 0, 0)
        var sx = -8.6f
        while (sx <= 8.6f) {
            if (abs(sx) > 1.0f) {
                cv.drawRect(wx(sx - 0.34f), wz(-10.2f), wx(sx + 0.34f), wz(-7.4f), p)
                cv.drawRect(wx(sx - 0.34f), wz(7.4f), wx(sx + 0.34f), wz(10.2f), p)
            }
            sx += 1.45f
        }
        var sz = -5.8f
        while (sz <= 5.8f) {
            if (abs(sz) > 0.7f) {
                cv.drawRect(wx(-12.4f), wz(sz - 0.32f), wx(-9.9f), wz(sz + 0.32f), p)
                cv.drawRect(wx(9.9f), wz(sz - 0.32f), wx(12.4f), wz(sz + 0.32f), p)
            }
            sz += 1.35f
        }

        // Stop lines
        p.color = Color.rgb(245, 0, 0)
        cv.drawRect(wx(-9.4f), wz(10.9f), wx(-0.9f), wz(11.45f), p)
        cv.drawRect(wx(0.9f), wz(-11.45f), wx(9.4f), wz(-10.9f), p)
        cv.drawRect(wx(-13.45f), wz(-6.6f), wx(-12.9f), wz(-0.35f), p)
        cv.drawRect(wx(12.9f), wz(0.35f), wx(13.45f), wz(6.6f), p)

        // Yellow box junction hatching
        val boxX0 = -9.1f; val boxX1 = 9.1f; val boxZ0 = -6.4f; val boxZ1 = 6.4f
        cv.save()
        cv.clipRect(wx(boxX0), wz(boxZ0), wx(boxX1), wz(boxZ1))
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.0f
        p.color = Color.rgb(210, 0, 155)
        var d = -26f
        while (d <= 26f) {
            cv.drawLine(wx(boxX0 + d), wz(boxZ0), wx(boxX0 + d + 13f), wz(boxZ1), p)
            cv.drawLine(wx(boxX0 + d), wz(boxZ1), wx(boxX0 + d + 13f), wz(boxZ0), p)
            d += 2.65f
        }
        cv.restore()
        p.strokeWidth = 2.6f
        p.color = Color.rgb(235, 0, 180)
        cv.drawRect(wx(boxX0), wz(boxZ0), wx(boxX1), wz(boxZ1), p)
        p.style = Paint.Style.FILL

        val lampPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun drawLampPool(x: Float, z: Float, radiusWorld: Float, cool: Int, warm: Int, roadBoost: Int) {
            val pxX = wx(x)
            val pxZ = wz(z)
            val rad = radiusWorld / spanX * size
            lampPaint.shader = RadialGradient(
                pxX, pxZ, rad,
                intArrayOf(
                    Color.argb(185, roadBoost, cool, warm),
                    Color.argb(85, roadBoost / 2, cool / 2, warm / 2),
                    Color.argb(0, 0, 0, 0)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            cv.drawCircle(pxX, pxZ, rad, lampPaint)
        }

        drawLampPool(0f, 0f, 17f, 105, 205, 68)
        var lz = -80f
        while (lz <= 40f) {
            if (abs(lz) > 8f) {
                val warmSide = ((lz.toInt() / 16) and 1) == 0
                drawLampPool(-10.2f, lz, 10.5f, if (warmSide) 55 else 165, if (warmSide) 175 else 75, 44)
                drawLampPool(10.2f, lz, 10.5f, if (warmSide) 165 else 55, if (warmSide) 75 else 175, 44)
            }
            lz += 15f
        }
        var lx = -58f
        while (lx <= 58f) {
            if (abs(lx) > 12f) {
                drawLampPool(lx, -7.8f, 8.8f, 125, 135, 40)
                drawLampPool(lx, 7.8f, 8.8f, 125, 135, 40)
            }
            lx += 16f
        }

        val wetMask = ByteArray(size * size)
        for (py in 0 until size) {
            val z = ROAD_MIN_Z + (py.toFloat() / size) * spanZ
            for (pxIdx in 0 until size) {
                val x = ROAD_MIN_X + (pxIdx.toFloat() / size) * spanX
                val onMain = abs(x) < MAIN_HALF_W - 0.3f
                val onCross = abs(z) < CROSS_HALF_W - 0.3f
                if (!onMain && !onCross) {
                    wetMask[py * size + pxIdx] = 0
                    continue
                }
                val wave = 0.5f +
                    0.26f * sin(x * 0.42f + z * 0.31f) +
                    0.18f * sin(x * 0.87f - z * 0.64f + 1.4f) +
                    0.12f * sin(z * 1.25f + 2.1f)
                val interDist = hypot(x, z)
                val interDamp = (1f - interDist / 24f).coerceIn(0f, 1f) * 0.36f
                val curbDamp = if (onMain && abs(x) > MAIN_HALF_W - 2.4f) 0.28f else 0f
                val wVal = (wave * 0.60f + interDamp + curbDamp).coerceIn(0.10f, 1f)
                wetMask[py * size + pxIdx] = (wVal * 255f).toInt().coerceIn(0, 255).toByte()
            }
        }

        return uploadBitmap(bmp, repeatS = false, repeatT = false, flipY = false, alphaOverride = wetMask)
    }

    private fun buildSlabFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG); val rng = Random(2902)
        cv.drawColor(Color.rgb(42, 0, 0))
        val bays = 8; val bayW = w.toFloat() / bays
        for (b in 0 until bays) {
            val x0 = b * bayW
            p.color = Color.rgb(54 + (b % 2) * 8, 0, 0); cv.drawRect(x0, 0f, x0 + 5f, h.toFloat(), p)
            p.color = Color.rgb(28, 0, 0); cv.drawRect(x0 + bayW - 4f, 0f, x0 + bayW, h.toFloat(), p)
        }
        val floors = 16; val floorH = h.toFloat() / floors
        for (fl in 0 until floors) {
            val y0 = fl * floorH
            p.color = Color.rgb(66, 0, 0); cv.drawRect(0f, y0 + floorH - 4f, w.toFloat(), y0 + floorH, p)
            p.color = Color.rgb(20, 0, 0); cv.drawRect(0f, y0, w.toFloat(), y0 + 2.5f, p)
            for (b in 0 until bays) {
                val x0 = b * bayW + 8f; val paneW = (bayW - 22f) / 2f
                for (pn in 0 until 2) {
                    val px0 = x0 + pn * (paneW + 6f)
                    val roll = rng.nextFloat()
                    p.color = when {
                        roll < 0.09f -> Color.rgb(26, 32, 195 + rng.nextInt(55))
                        roll < 0.15f -> Color.rgb(24, 10, 125 + rng.nextInt(60))
                        roll < 0.23f -> Color.rgb(26, 155 + rng.nextInt(80), 34)
                        else -> Color.rgb(14 + rng.nextInt(10), 4, 2)
                    }
                    cv.drawRect(px0, y0 + 6f, px0 + paneW, y0 + floorH - 8f, p)
                }
            }
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    private fun buildTowerFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG); val rng = Random(2903)
        cv.drawColor(Color.rgb(28, 0, 0))
        val floors = 20; val cols = 12; val fh = h.toFloat() / floors; val cw = w.toFloat() / cols
        for (fl in 0 until floors) {
            val y0 = fl * fh; val bandLit = rng.nextFloat() < 0.24f; val bandCool = rng.nextFloat() < 0.64f
            for (c in 0 until cols) {
                val x0 = c * cw; val roll = rng.nextFloat()
                val lit = if (bandLit) roll < 0.44f else roll < 0.15f
                p.color = if (lit) {
                    val br = 125 + rng.nextInt(120)
                    if (bandCool || rng.nextFloat() < 0.58f) Color.rgb(24, br, (br * 0.22f).toInt())
                    else Color.rgb(24, (br * 0.20f).toInt(), br)
                } else Color.rgb(12 + rng.nextInt(12), 6, 4)
                cv.drawRect(x0 + 2f, y0 + 3f, x0 + cw - 2f, y0 + fh - 3f, p)
            }
            p.color = Color.rgb(56, 4, 2); cv.drawRect(0f, y0 + fh - 2.5f, w.toFloat(), y0 + fh, p)
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    private fun buildDarkFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG); val rng = Random(2904)
        cv.drawColor(Color.rgb(22, 0, 0))
        val rows = 6; val cols = 6; val rh = h.toFloat() / rows; val cw = w.toFloat() / cols
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val roll = rng.nextFloat()
                p.color = when {
                    roll < 0.10f -> Color.rgb(26, 16, 175)
                    roll < 0.15f -> Color.rgb(26, 135, 28)
                    else -> Color.rgb(12 + rng.nextInt(8), 0, 0)
                }
                cv.drawRect(c * cw + 5f, r * rh + 6f, (c + 1) * cw - 5f, (r + 1) * rh - 6f, p)
            }
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    private fun buildLandmarkFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, h.toFloat(), 0f, 0f,
            intArrayOf(Color.rgb(165, 28, 228), Color.rgb(112, 16, 152), Color.rgb(48, 8, 52)),
            floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP
        )
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        val arches = 7; val aw = w.toFloat() / arches; val rect = RectF()
        for (i in 0 until arches) {
            val ax = i * aw; val cx = ax + aw * 0.5f; val r = aw * 0.30f
            p.color = Color.rgb(26, 8, 42)
            rect.set(cx - r, h * 0.55f, cx + r, h * 0.55f + r * 2f)
            val archPath = Path().apply {
                addArc(rect, 180f, 180f); lineTo(cx + r, h * 0.99f); lineTo(cx - r, h * 0.99f); close()
            }
            cv.drawPath(archPath, p)
            p.color = Color.rgb(218, 45, 245); cv.drawRect(ax, h * 0.22f, ax + 5f, h.toFloat(), p)
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = false, flipY = true)
    }

    private fun buildOfficeBandFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG); val rng = Random(2905)
        cv.drawColor(Color.rgb(34, 0, 0))
        val floors = 16; val cols = 16; val fh = h.toFloat() / floors; val cw = w.toFloat() / cols
        for (fl in 0 until floors) {
            val y0 = fl * fh; val floorLit = rng.nextFloat() < 0.36f; val floorWarm = rng.nextFloat() < 0.28f
            p.color = Color.rgb(54, 2, 1); cv.drawRect(0f, y0 + fh * 0.68f, w.toFloat(), y0 + fh, p)
            for (c in 0 until cols) {
                val roll = rng.nextFloat()
                p.color = if ((floorLit && roll < 0.62f) || roll < 0.10f) {
                    val br = 125 + rng.nextInt(115)
                    if (floorWarm) Color.rgb(24, (br * 0.18f).toInt(), br) else Color.rgb(24, br, (br * 0.24f).toInt())
                } else Color.rgb(14 + rng.nextInt(8), 6, 4)
                cv.drawRect(c * cw + 1.5f, y0 + fh * 0.15f, (c + 1) * cw - 1.5f, y0 + fh * 0.67f, p)
            }
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    private fun buildResiWarmFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG); val rng = Random(2906)
        cv.drawColor(Color.rgb(38, 0, 0))
        val floors = 14; val bays = 7; val fh = h.toFloat() / floors; val bw = w.toFloat() / bays
        for (fl in 0 until floors) {
            val y0 = fl * fh
            p.color = Color.rgb(60, 0, 2); cv.drawRect(0f, y0 + fh - 6f, w.toFloat(), y0 + fh, p)
            val clusterBias = if (fl % 4 == 1 || fl % 5 == 2) 0.38f else 0.18f
            for (b in 0 until bays) {
                val x0 = b * bw; val roll = rng.nextFloat()
                if (roll < clusterBias * 0.75f) {
                    val br = 165 + rng.nextInt(80)
                    p.color = Color.rgb(28, (br * 0.16f).toInt(), br)
                    cv.drawRect(x0 + 8f, y0 + 8f, x0 + bw - 8f, y0 + fh - 10f, p)
                } else if (roll < clusterBias) {
                    val br = 110 + rng.nextInt(80)
                    p.color = Color.rgb(22, br, (br * 0.25f).toInt())
                    cv.drawRect(x0 + 8f, y0 + 8f, x0 + bw * 0.58f, y0 + fh - 10f, p)
                }
            }
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    private fun buildBrutalistFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG); val rng = Random(2907)
        cv.drawColor(Color.rgb(48, 0, 0))
        val piers = 8; val floors = 12; val pw = w.toFloat() / piers; val fh = h.toFloat() / floors
        for (fl in 0 until floors) {
            val y0 = fl * fh
            for (pr in 0 until piers) {
                val x0 = pr * pw
                p.color = Color.rgb(56, 0, 0); cv.drawRect(x0, y0, x0 + pw * 0.36f, y0 + fh, p)
                val roll = rng.nextFloat()
                p.color = when {
                    roll < 0.15f -> Color.rgb(20, 12, 175 + rng.nextInt(55))
                    roll < 0.23f -> Color.rgb(20, 120 + rng.nextInt(65), 28)
                    else -> Color.rgb(10, 2, 2)
                }
                cv.drawRect(x0 + pw * 0.48f, y0 + 5f, x0 + pw * 0.86f, y0 + fh - 7f, p)
            }
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    private fun buildGlassDiagFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG); val rng = Random(2908)
        cv.drawColor(Color.rgb(22, 8, 4))
        val floors = 20; val cols = 10; val fh = h.toFloat() / floors; val cw = w.toFloat() / cols
        for (fl in 0 until floors) {
            val y0 = fl * fh; val bandActive = rng.nextFloat() < 0.28f
            for (c in 0 until cols) {
                val roll = rng.nextFloat()
                if ((bandActive && roll < 0.52f) || roll < 0.10f) {
                    val br = 135 + rng.nextInt(115)
                    p.color = if (rng.nextFloat() < 0.78f) Color.rgb(20, br, (br * 0.16f).toInt())
                    else Color.rgb(22, (br * 0.20f).toInt(), br)
                } else p.color = Color.rgb(14 + rng.nextInt(10), 14, 6)
                cv.drawRect(c * cw + 1.5f, y0 + 2f, (c + 1) * cw - 1.5f, y0 + fh - 2f, p)
            }
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = 5.5f; p.color = Color.rgb(66, 12, 7)
        val step = w / 4f; var x = -h.toFloat()
        while (x < w + h) {
            cv.drawLine(x, 0f, x + h * 0.5f, h.toFloat(), p)
            cv.drawLine(x + h * 0.5f, 0f, x, h.toFloat(), p)
            x += step
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    private fun buildRetailLowFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG); val rng = Random(2909)
        cv.drawColor(Color.rgb(30, 0, 0))
        val shops = 5; val sw = w.toFloat() / shops
        for (s in 0 until shops) {
            val x0 = s * sw + 8f
            p.color = if (rng.nextFloat() < 0.64f) Color.rgb(48, 44, 200 + rng.nextInt(45))
            else Color.rgb(42, 180 + rng.nextInt(45), 50)
            cv.drawRect(x0, h * 0.68f, x0 + sw - 16f, h * 0.96f, p)
        }
        return uploadBitmap(bmp, repeatS = true, repeatT = false, flipY = true)
    }
}
