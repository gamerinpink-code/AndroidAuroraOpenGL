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
 * Procedural offscreen Canvas texture generator for Neon City v29.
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

    // Shared road & building clearance geometry (single source of truth with CityMesh & NeonCityRenderer)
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

    // Left-hand drive lane centers
    val MAIN_LANES_OUT = floatArrayOf(-7.9f, -5.0f, -2.2f) // Heading -Z (away from camera)
    val MAIN_LANES_IN = floatArrayOf(2.2f, 5.0f, 7.9f)     // Heading +Z (toward camera)
    val CROSS_LANES_E = floatArrayOf(-4.8f, -2.0f)         // Heading +X (left-hand drive in -Z half)
    val CROSS_LANES_W = floatArrayOf(2.0f, 4.8f)           // Heading -X (left-hand drive in +Z half)

    class Textures(
        val roadTex: Int,
        val slabTex: Int,
        val towerTex: Int,
        val darkTex: Int,
        val landmarkTex: Int
    )

    fun createAll(): Textures = Textures(
        roadTex = buildRoadMasterTexture(1024),
        slabTex = buildSlabFacade(512, 512),
        towerTex = buildTowerFacade(512, 512),
        darkTex = buildDarkFacade(256, 256),
        landmarkTex = buildLandmarkFacade(512, 256)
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
        cv.drawColor(Color.rgb(12, 0, 0))

        val spanX = ROAD_MAX_X - ROAD_MIN_X
        val spanZ = ROAD_MAX_Z - ROAD_MIN_Z
        fun wx(x: Float): Float = (x - ROAD_MIN_X) / spanX * size
        fun wz(z: Float): Float = (z - ROAD_MIN_Z) / spanZ * size

        // Subtle urban plot asphalt & courtyard variation outside roads
        p.style = Paint.Style.FILL
        for (i in 0 until 220) {
            val rx = rng.nextFloat() * size
            val ry = rng.nextFloat() * size
            val rw = 16f + rng.nextFloat() * 72f
            val rh = 16f + rng.nextFloat() * 72f
            val v = 9 + rng.nextInt(14)
            p.color = Color.rgb(v, 0, 0)
            cv.drawRect(rx, ry, rx + rw, ry + rh, p)
        }

        // Bottom-left fenced vacant dark construction lot (matches foreground-left composition)
        p.color = Color.rgb(18, 2, 1)
        cv.drawRect(wx(-52f), wz(11.5f), wx(-12.2f), wz(43.5f), p)
        p.color = Color.rgb(42, 4, 2)
        p.strokeWidth = 2.0f
        p.style = Paint.Style.STROKE
        cv.drawRect(wx(-52f), wz(11.5f), wx(-12.2f), wz(43.5f), p)
        p.style = Paint.Style.FILL

        // Paved concrete sidewalks bordering both corridors
        p.color = Color.rgb(44, 0, 0)
        cv.drawRect(
            wx(-MAIN_HALF_W - MAIN_SIDEWALK_W), wz(ROAD_MIN_Z),
            wx(MAIN_HALF_W + MAIN_SIDEWALK_W), wz(ROAD_MAX_Z), p
        )
        cv.drawRect(
            wx(ROAD_MIN_X), wz(-CROSS_HALF_W - CROSS_SIDEWALK_W),
            wx(ROAD_MAX_X), wz(CROSS_HALF_W + CROSS_SIDEWALK_W), p
        )

        // Subtle paving slab joints along main sidewalks
        p.color = Color.rgb(28, 0, 0)
        p.strokeWidth = 1f
        var zj = ROAD_MIN_Z
        while (zj <= ROAD_MAX_Z) {
            cv.drawLine(wx(-MAIN_HALF_W - MAIN_SIDEWALK_W), wz(zj), wx(-MAIN_HALF_W), wz(zj), p)
            cv.drawLine(wx(MAIN_HALF_W), wz(zj), wx(MAIN_HALF_W + MAIN_SIDEWALK_W), wz(zj), p)
            zj += 4f
        }

        // Main asphalt road surfaces (6-lane arterial + 4-lane cross street)
        p.color = Color.rgb(30, 0, 0)
        cv.drawRect(wx(-MAIN_HALF_W), wz(ROAD_MIN_Z), wx(MAIN_HALF_W), wz(ROAD_MAX_Z), p)
        cv.drawRect(wx(ROAD_MIN_X), wz(-CROSS_HALF_W), wx(ROAD_MAX_X), wz(CROSS_HALF_W), p)

        // Subtle tire-wear tracks darkening along each lane
        p.color = Color.rgb(20, 0, 0)
        for (lx in MAIN_LANES_OUT + MAIN_LANES_IN) {
            cv.drawRect(wx(lx - 0.85f), wz(ROAD_MIN_Z), wx(lx + 0.85f), wz(-10.5f), p)
            cv.drawRect(wx(lx - 0.85f), wz(10.5f), wx(lx + 0.85f), wz(ROAD_MAX_Z), p)
        }
        for (lz in CROSS_LANES_E + CROSS_LANES_W) {
            cv.drawRect(wx(ROAD_MIN_X), wz(lz - 0.7f), wx(-12.5f), wz(lz + 0.7f), p)
            cv.drawRect(wx(12.5f), wz(lz - 0.7f), wx(ROAD_MAX_X), wz(lz + 0.7f), p)
        }

        // Curb highlight borders
        p.color = Color.rgb(92, 0, 0)
        p.strokeWidth = 2.4f
        for (sx in floatArrayOf(-MAIN_HALF_W, MAIN_HALF_W)) {
            cv.drawLine(wx(sx), wz(ROAD_MIN_Z), wx(sx), wz(-CROSS_HALF_W), p)
            cv.drawLine(wx(sx), wz(CROSS_HALF_W), wx(sx), wz(ROAD_MAX_Z), p)
        }
        for (sz in floatArrayOf(-CROSS_HALF_W, CROSS_HALF_W)) {
            cv.drawLine(wx(ROAD_MIN_X), wz(sz), wx(-MAIN_HALF_W), wz(sz), p)
            cv.drawLine(wx(MAIN_HALF_W), wz(sz), wx(ROAD_MAX_X), wz(sz), p)
        }

        // Central concrete median island with double edge lines on main boulevard
        p.color = Color.rgb(52, 0, 0)
        cv.drawRect(wx(-0.72f), wz(ROAD_MIN_Z), wx(0.72f), wz(-10.8f), p)
        cv.drawRect(wx(-0.72f), wz(10.8f), wx(0.72f), wz(ROAD_MAX_Z), p)
        p.color = Color.rgb(185, 0, 0)
        p.strokeWidth = 1.6f
        for (mx in floatArrayOf(-0.85f, 0.85f)) {
            cv.drawLine(wx(mx), wz(ROAD_MIN_Z), wx(mx), wz(-11.0f), p)
            cv.drawLine(wx(mx), wz(11.0f), wx(mx), wz(ROAD_MAX_Z), p)
        }

        // Cross-street double centerline
        p.color = Color.rgb(175, 0, 0)
        p.strokeWidth = 1.6f
        for (mz in floatArrayOf(-0.22f, 0.22f)) {
            cv.drawLine(wx(ROAD_MIN_X), wz(mz), wx(-13.2f), wz(mz), p)
            cv.drawLine(wx(13.2f), wz(mz), wx(ROAD_MAX_X), wz(mz), p)
        }

        // Dashed white lane dividers aligned cleanly between our 3+3 main lanes & 2+2 cross lanes
        p.color = Color.rgb(215, 0, 0)
        p.strokeWidth = 1.7f
        for (lx in floatArrayOf(-6.45f, -3.6f, 3.6f, 6.45f)) {
            var z = ROAD_MIN_Z + 1f
            while (z < -12.6f) {
                cv.drawLine(wx(lx), wz(z), wx(lx), wz((z + 2.4f).coerceAtMost(-12.6f)), p)
                z += 5.2f
            }
            z = 12.6f
            while (z < ROAD_MAX_Z - 1f) {
                cv.drawLine(wx(lx), wz(z), wx(lx), wz((z + 2.4f).coerceAtMost(ROAD_MAX_Z)), p)
                z += 5.2f
            }
        }
        for (lz in floatArrayOf(-3.4f, 3.4f)) {
            var x = ROAD_MIN_X + 1f
            while (x < -14.8f) {
                cv.drawLine(wx(x), wz(lz), wx((x + 2.2f).coerceAtMost(-14.8f)), wz(lz), p)
                x += 4.8f
            }
            x = 14.8f
            while (x < ROAD_MAX_X - 1f) {
                cv.drawLine(wx(x), wz(lz), wx((x + 2.2f).coerceAtMost(ROAD_MAX_X)), wz(lz), p)
                x += 4.8f
            }
        }

        // Zebra crosswalk stripes on all 4 approaches
        p.color = Color.rgb(220, 0, 0)
        p.style = Paint.Style.FILL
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

        // Left-hand drive stop bars matching NeonCityRenderer stop coordinates
        p.color = Color.rgb(245, 0, 0)
        cv.drawRect(wx(-9.4f), wz(10.9f), wx(-0.9f), wz(11.45f), p)     // Heading -Z
        cv.drawRect(wx(0.9f), wz(-11.45f), wx(9.4f), wz(-10.9f), p)     // Heading +Z
        cv.drawRect(wx(-13.45f), wz(-6.6f), wx(-12.9f), wz(-0.35f), p)  // Heading +X (west approach, -Z half)
        cv.drawRect(wx(12.9f), wz(0.35f), wx(13.45f), wz(6.6f), p)      // Heading -X (east approach, +Z half)

        // Crisp yellow box junction criss-cross hatching (warm amber channel B + base albedo R)
        val boxX0 = -9.1f
        val boxX1 = 9.1f
        val boxZ0 = -6.4f
        val boxZ1 = 6.4f
        cv.save()
        cv.clipRect(wx(boxX0), wz(boxZ0), wx(boxX1), wz(boxZ1))
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2.0f
        p.color = Color.rgb(210, 0, 145)
        var d = -26f
        while (d <= 26f) {
            cv.drawLine(wx(boxX0 + d), wz(boxZ0), wx(boxX0 + d + 13f), wz(boxZ1), p)
            cv.drawLine(wx(boxX0 + d), wz(boxZ1), wx(boxX0 + d + 13f), wz(boxZ0), p)
            d += 2.65f
        }
        cv.restore()
        p.strokeWidth = 2.6f
        p.color = Color.rgb(235, 0, 175)
        cv.drawRect(wx(boxX0), wz(boxZ0), wx(boxX1), wz(boxZ1), p)
        p.style = Paint.Style.FILL

        // Warm sodium & cool LED streetlight pools along road (additive-style layered radials)
        val lampPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun drawLampPool(x: Float, z: Float, radiusWorld: Float, cool: Int, warm: Int, roadBoost: Int) {
            val pxX = wx(x)
            val pxZ = wz(z)
            val rad = radiusWorld / spanX * size
            lampPaint.shader = RadialGradient(
                pxX, pxZ, rad,
                intArrayOf(
                    Color.argb(175, roadBoost, cool, warm),
                    Color.argb(80, roadBoost / 2, cool / 2, warm / 2),
                    Color.argb(0, 0, 0, 0)
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            cv.drawCircle(pxX, pxZ, rad, lampPaint)
        }

        // Warm intersection flood + rhythmic boulevard pools
        drawLampPool(0f, 0f, 16f, 95, 195, 65)
        var lz = -80f
        while (lz <= 40f) {
            if (abs(lz) > 8f) {
                val warmSide = ((lz.toInt() / 16) and 1) == 0
                drawLampPool(-10.2f, lz, 9.5f, if (warmSide) 55 else 155, if (warmSide) 165 else 75, 42)
                drawLampPool(10.2f, lz, 9.5f, if (warmSide) 155 else 55, if (warmSide) 75 else 165, 42)
            }
            lz += 15f
        }
        var lx = -58f
        while (lx <= 58f) {
            if (abs(lx) > 12f) {
                drawLampPool(lx, -7.8f, 8.2f, 115, 130, 38)
                drawLampPool(lx, 7.8f, 8.2f, 115, 130, 38)
            }
            lx += 16f
        }

        // Procedural wet asphalt puddle mask stored in unpremultiplied alpha channel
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
                    0.10f * sin(z * 1.15f + 2.1f)
                val interDist = hypot(x, z)
                val interDamp = (1f - interDist / 24f).coerceIn(0f, 1f) * 0.34f
                val curbDamp = if (onMain && abs(x) > MAIN_HALF_W - 2.4f) 0.25f else 0f
                val wVal = (wave * 0.58f + interDamp + curbDamp).coerceIn(0.08f, 1f)
                wetMask[py * size + pxIdx] = (wVal * 255f).toInt().coerceIn(0, 255).toByte()
            }
        }

        return uploadBitmap(bmp, repeatS = false, repeatT = false, flipY = false, alphaOverride = wetMask)
    }

    /**
     * Residential high-rise slab facade (uniform repeating floor grid so GL_REPEAT tiles seamlessly).
     * R = concrete/cladding albedo, G = cool LED window emit, B = warm tungsten window emit.
     */
    private fun buildSlabFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(2902)

        cv.drawColor(Color.rgb(42, 0, 0))

        // Vertical structural bays & precast concrete seams
        val bays = 8
        val bayW = w.toFloat() / bays
        for (b in 0 until bays) {
            val x0 = b * bayW
            p.color = Color.rgb(52 + (b % 2) * 8, 0, 0)
            cv.drawRect(x0, 0f, x0 + 5f, h.toFloat(), p)
            p.color = Color.rgb(28, 0, 0)
            cv.drawRect(x0 + bayW - 4f, 0f, x0 + bayW, h.toFloat(), p)
        }

        val floors = 16
        val floorH = h.toFloat() / floors
        for (fl in 0 until floors) {
            val y0 = fl * floorH
            // Horizontal balcony / spandrel ledge
            p.color = Color.rgb(64, 0, 0)
            cv.drawRect(0f, y0 + floorH - 4f, w.toFloat(), y0 + floorH, p)
            p.color = Color.rgb(20, 0, 0)
            cv.drawRect(0f, y0, w.toFloat(), y0 + 2.5f, p)

            for (b in 0 until bays) {
                val x0 = b * bayW + 8f
                val slotW = bayW - 16f
                val panes = 2
                val paneW = (slotW - 6f) / panes
                for (pn in 0 until panes) {
                    val px0 = x0 + pn * (paneW + 6f)
                    val py0 = y0 + 6f
                    val py1 = y0 + floorH - 8f
                    val roll = rng.nextFloat()
                    when {
                        roll < 0.08f -> {
                            val br = 185 + rng.nextInt(65)
                            p.color = Color.rgb(26, (br * 0.14f).toInt(), br)
                        }
                        roll < 0.14f -> {
                            val br = 95 + rng.nextInt(70)
                            p.color = Color.rgb(22, 8, br)
                        }
                        roll < 0.21f -> {
                            val br = 135 + rng.nextInt(95)
                            p.color = Color.rgb(24, br, (br * 0.18f).toInt())
                        }
                        roll < 0.24f -> {
                            p.color = Color.rgb(18, 42, 65)
                        }
                        else -> {
                            p.color = Color.rgb(14 + rng.nextInt(10), 4, 2)
                        }
                    }
                    cv.drawRect(px0, py0, px0 + paneW, py1, p)
                }
            }
        }

        // Occasional stair/lift core vertical glowing slits
        for (core in floatArrayOf(w * 0.25f, w * 0.75f)) {
            p.color = Color.rgb(34, 65, 110)
            cv.drawRect(core - 3f, 0f, core + 3f, h.toFloat(), p)
        }

        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    /**
     * Modern curtain-wall glass office/condo tower facade (uniform repeating floor bands).
     */
    private fun buildTowerFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(2903)

        cv.drawColor(Color.rgb(28, 0, 0))

        val floors = 20
        val cols = 12
        val fh = h.toFloat() / floors
        val cw = w.toFloat() / cols

        for (fl in 0 until floors) {
            val y0 = fl * fh
            val bandLit = rng.nextFloat() < 0.22f
            val bandCool = rng.nextFloat() < 0.62f
            for (c in 0 until cols) {
                val x0 = c * cw
                val roll = rng.nextFloat()
                val lit = if (bandLit) roll < 0.42f else roll < 0.14f
                if (lit) {
                    val br = 120 + rng.nextInt(125)
                    if (bandCool || rng.nextFloat() < 0.58f) {
                        p.color = Color.rgb(22, br, (br * 0.22f).toInt())
                    } else {
                        p.color = Color.rgb(22, (br * 0.20f).toInt(), br)
                    }
                } else {
                    p.color = Color.rgb(12 + rng.nextInt(14), 6 + rng.nextInt(6), 4)
                }
                cv.drawRect(x0 + 2f, y0 + 3f, x0 + cw - 2f, y0 + fh - 3f, p)
            }
            p.color = Color.rgb(54, 4, 2)
            cv.drawRect(0f, y0 + fh - 2.5f, w.toFloat(), y0 + fh, p)
        }

        p.color = Color.rgb(48, 3, 2)
        for (c in 0 until cols) {
            cv.drawRect(c * cw, 0f, c * cw + 2f, h.toFloat(), p)
        }

        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    /**
     * Low-rise foreground dark commercial/industrial block facade.
     */
    private fun buildDarkFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val rng = Random(2904)

        cv.drawColor(Color.rgb(22, 0, 0))
        val rows = 6
        val cols = 6
        val rh = h.toFloat() / rows
        val cw = w.toFloat() / cols

        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val x0 = c * cw + 5f
                val y0 = r * rh + 6f
                val roll = rng.nextFloat()
                when {
                    roll < 0.09f -> p.color = Color.rgb(24, 15, 165)
                    roll < 0.14f -> p.color = Color.rgb(24, 125, 25)
                    else -> p.color = Color.rgb(12 + rng.nextInt(8), 0, 0)
                }
                cv.drawRect(x0, y0, x0 + cw - 10f, y0 + rh - 12f, p)
            }
            p.color = Color.rgb(34, 0, 0)
            cv.drawRect(0f, r * rh + rh - 2.5f, w.toFloat(), r * rh + rh, p)
        }

        return uploadBitmap(bmp, repeatS = true, repeatT = true, flipY = true)
    }

    /**
     * Warm floodlit heritage landmark colonnade (arched ground portico + cornice uplight).
     * Because flipY = true, y = h maps to v = 0 (ground) and y = 0 maps to v = 1 (roofline).
     */
    private fun buildLandmarkFacade(w: Int, h: Int): Int {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        p.shader = LinearGradient(
            0f, h.toFloat(), 0f, 0f,
            intArrayOf(
                Color.rgb(165, 28, 228),
                Color.rgb(112, 16, 152),
                Color.rgb(48, 8, 52)
            ),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
        cv.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        p.color = Color.rgb(205, 42, 235)
        cv.drawRect(0f, h * 0.14f, w.toFloat(), h * 0.21f, p)
        p.color = Color.rgb(175, 24, 175)
        cv.drawRect(0f, h * 0.44f, w.toFloat(), h * 0.49f, p)

        val arches = 7
        val aw = w.toFloat() / arches
        val rect = RectF()
        for (i in 0 until arches) {
            val ax = i * aw
            val cx = ax + aw * 0.5f
            val r = aw * 0.30f
            p.color = Color.rgb(28, 12, 85)
            cv.drawRect(cx - r * 0.7f, h * 0.24f, cx + r * 0.7f, h * 0.41f, p)

            p.color = Color.rgb(26, 8, 42)
            rect.set(cx - r, h * 0.55f, cx + r, h * 0.55f + r * 2f)
            val archPath = Path()
            archPath.addArc(rect, 180f, 180f)
            archPath.lineTo(cx + r, h * 0.99f)
            archPath.lineTo(cx - r, h * 0.99f)
            archPath.close()
            cv.drawPath(archPath, p)

            if (i % 2 == 1) {
                p.color = Color.rgb(190, 48, 250)
                cv.drawCircle(cx, h * 0.76f, r * 0.36f, p)
            }

            p.color = Color.rgb(218, 45, 245)
            cv.drawRect(ax, h * 0.22f, ax + 5f, h.toFloat(), p)
        }

        return uploadBitmap(bmp, repeatS = true, repeatT = false, flipY = true)
    }
}
