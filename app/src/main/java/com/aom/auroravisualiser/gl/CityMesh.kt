package com.aom.auroravisualiser.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.hypot
import kotlin.random.Random

/**
 * Hand-framed urban block geometry + outer skyline ring for Neon City v29.
 * Vertex format: 10 floats per vertex
 *   (x, y, z, u, v, shadeR, shadeG, shadeB, roadVis, zoneId)
 */
internal class CityMesh {

    companion object {
        const val FLOATS_PER_VERTEX = 10
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4

        const val MAT_SOLID = 0
        const val MAT_GROUND = 1
        const val MAT_SLAB = 2
        const val MAT_TOWER = 3
        const val MAT_DARK = 4
        const val MAT_LANDMARK = 5
        const val MAT_OFFICE_BAND = 6
        const val MAT_RESI_WARM = 7
        const val MAT_BRUTALIST = 8
        const val MAT_GLASS_DIAG = 9
        const val MAT_RETAIL_LOW = 10
        const val MAT_COUNT = 11
    }

    data class DrawRange(val mat: Int, val offset: Int, val count: Int)
    data class PointSprite(
        val x: Float,
        val y: Float,
        val z: Float,
        val size: Float,
        val kind: Float,   // 0=warm lamp, 1=cool lamp, 2.0/2.5=traffic signal, 3=rooftop beacon
        val phase: Float
    )

    private class Building(
        val x0: Float,
        val z0: Float,
        val x1: Float,
        val z1: Float,
        val h: Float,
        val mat: Int
    )

    var vboId = 0
        private set
    val ranges = ArrayList<DrawRange>(MAT_COUNT)
    val pointSprites = ArrayList<PointSprite>(256)
    val signalBulbOffsets = IntArray(4)

    private fun pushVert(
        dst: ArrayList<Float>,
        x: Float, y: Float, z: Float,
        u: Float, v: Float,
        r: Float, g: Float, b: Float, a: Float,
        zone: Float
    ) {
        dst.add(x); dst.add(y); dst.add(z)
        dst.add(u); dst.add(v)
        dst.add(r); dst.add(g); dst.add(b); dst.add(a)
        dst.add(zone)
    }

    private fun addQuad(
        dst: ArrayList<Float>,
        x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
        r: Float, g: Float, b: Float, a: Float,
        zone: Float
    ) {
        pushVert(dst, x0, y0, z0, u0, v0, r, g, b, a, zone)
        pushVert(dst, x1, y1, z1, u1, v1, r, g, b, a, zone)
        pushVert(dst, x2, y2, z2, u2, v2, r, g, b, a, zone)
        pushVert(dst, x0, y0, z0, u0, v0, r, g, b, a, zone)
        pushVert(dst, x2, y2, z2, u2, v2, r, g, b, a, zone)
        pushVert(dst, x3, y3, z3, u3, v3, r, g, b, a, zone)
    }

    private fun addBox(
        dst: ArrayList<Float>,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        r: Float, g: Float, b: Float, a: Float,
        zone: Float
    ) {
        val roofR = r * 0.78f; val roofG = g * 0.78f; val roofB = b * 0.78f
        addQuad(dst, x0,y1,z0,0f,0f, x1,y1,z0,1f,0f, x1,y1,z1,1f,1f, x0,y1,z1,0f,1f, roofR,roofG,roofB,a, zone)
        addQuad(dst, x0,y0,z1,0f,0f, x1,y0,z1,1f,0f, x1,y1,z1,1f,1f, x0,y1,z1,0f,1f, r,g,b,a, zone)
        addQuad(dst, x1,y0,z0,0f,0f, x0,y0,z0,1f,0f, x0,y1,z0,1f,1f, x1,y1,z0,0f,1f, r*0.86f,g*0.86f,b*0.86f,a, zone)
        addQuad(dst, x1,y0,z1,0f,0f, x1,y0,z0,1f,0f, x1,y1,z0,1f,1f, x1,y1,z1,0f,1f, r*0.92f,g*0.92f,b*0.92f,a, zone)
        addQuad(dst, x0,y0,z0,0f,0f, x0,y0,z1,1f,0f, x0,y1,z1,1f,1f, x0,y1,z0,0f,1f, r*0.80f,g*0.80f,b*0.80f,a, zone)
    }

    private fun addTri(
        dst: ArrayList<Float>,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        r: Float, g: Float, b: Float, a: Float,
        zone: Float
    ) {
        pushVert(dst, x0, y0, z0, 0f, 0f, r, g, b, a, zone)
        pushVert(dst, x1, y1, z1, 1f, 0f, r, g, b, a, zone)
        pushVert(dst, x2, y2, z2, 0.5f, 1f, r, g, b, a, zone)
    }

    private fun overlapsAny(
        x0: Float, z0: Float, x1: Float, z1: Float,
        pad: Float,
        placed: List<Building>
    ): Boolean {
        for (e in placed) {
            if (x1 + pad > e.x0 && x0 - pad < e.x1 && z1 + pad > e.z0 && z0 - pad < e.z1) {
                return true
            }
        }
        return false
    }

    fun init() {
        ranges.clear()
        pointSprites.clear()

        val lists = Array(MAT_COUNT) { ArrayList<Float>(1024) }
        val rng = Random(2909)

        // Outer urban ground plane extending to the horizon
        addQuad(
            lists[MAT_SOLID],
            -260f, -0.05f, -290f, 0f, 0f,
             260f, -0.05f, -290f, 1f, 0f,
             260f, -0.05f,  150f, 1f, 1f,
            -260f, -0.05f,  150f, 0f, 1f,
            0.03f, 0.00f, 0.00f, 1.0f, 0.0f
        )

        // Distant main boulevard & cross-street extensions past the master road texture
        addQuad(
            lists[MAT_SOLID],
            -CityAtlas.MAIN_HALF_W, -0.015f, -270f, 0f, 0f,
             CityAtlas.MAIN_HALF_W, -0.015f, -270f, 1f, 0f,
             CityAtlas.MAIN_HALF_W, -0.015f, CityAtlas.ROAD_MIN_Z, 1f, 1f,
            -CityAtlas.MAIN_HALF_W, -0.015f, CityAtlas.ROAD_MIN_Z, 0f, 1f,
            0.12f, 0.04f, 0.05f, 1.0f, 0.25f
        )
        addQuad(
            lists[MAT_SOLID],
            -CityAtlas.MAIN_HALF_W, -0.015f, CityAtlas.ROAD_MAX_Z, 0f, 0f,
             CityAtlas.MAIN_HALF_W, -0.015f, CityAtlas.ROAD_MAX_Z, 1f, 0f,
             CityAtlas.MAIN_HALF_W, -0.015f, 76f, 1f, 1f,
            -CityAtlas.MAIN_HALF_W, -0.015f, 76f, 0f, 1f,
            0.12f, 0.04f, 0.05f, 1.0f, 0.25f
        )
        addQuad(
            lists[MAT_SOLID],
            -220f, -0.015f, -CityAtlas.CROSS_HALF_W, 0f, 0f,
            CityAtlas.ROAD_MIN_X, -0.015f, -CityAtlas.CROSS_HALF_W, 1f, 0f,
            CityAtlas.ROAD_MIN_X, -0.015f,  CityAtlas.CROSS_HALF_W, 1f, 1f,
            -220f, -0.015f,  CityAtlas.CROSS_HALF_W, 0f, 1f,
            0.10f, 0.03f, 0.04f, 1.0f, 0.25f
        )
        addQuad(
            lists[MAT_SOLID],
            CityAtlas.ROAD_MAX_X, -0.015f, -CityAtlas.CROSS_HALF_W, 0f, 0f,
             220f, -0.015f, -CityAtlas.CROSS_HALF_W, 1f, 0f,
             220f, -0.015f,  CityAtlas.CROSS_HALF_W, 1f, 1f,
            CityAtlas.ROAD_MAX_X, -0.015f,  CityAtlas.CROSS_HALF_W, 0f, 1f,
            0.10f, 0.03f, 0.04f, 1.0f, 0.25f
        )

        // Detailed textured intersection & boulevard master ground plane
        addQuad(
            lists[MAT_GROUND],
            CityAtlas.ROAD_MIN_X, 0f, CityAtlas.ROAD_MIN_Z, 0f, 0f,
            CityAtlas.ROAD_MAX_X, 0f, CityAtlas.ROAD_MIN_Z, 1f, 0f,
            CityAtlas.ROAD_MAX_X, 0f, CityAtlas.ROAD_MAX_Z, 1f, 1f,
            CityAtlas.ROAD_MIN_X, 0f, CityAtlas.ROAD_MAX_Z, 0f, 1f,
            1.0f, 1.0f, 1.0f, 1.0f, 0.25f
        )

        // Construction hoarding fence bordering bottom-left vacant lot
        addBox(lists[MAT_SOLID], -12.15f, 0f, 11.2f, -11.75f, 2.2f, 42.5f, 0.16f, 0.01f, 0.02f, 0.0f, 0.15f)
        addBox(lists[MAT_SOLID], -51.5f, 0f, 11.2f, -12.15f, 2.2f, 11.6f, 0.14f, 0.01f, 0.01f, 0.0f, 0.15f)

        // Streetlight poles + point-sprite glow halos
        val mainLampZ = floatArrayOf(-76f, -60f, -44f, -28f, -13f, 13f, 27f, 41f)
        for (i in mainLampZ.indices) {
            val z = mainLampZ[i]
            val warmFirst = (i and 1) == 0
            for (sx in floatArrayOf(-10.1f, 10.1f)) {
                addBox(lists[MAT_SOLID], sx - 0.11f, 0f, z - 0.11f, sx + 0.11f, 5.4f, z + 0.11f, 0.16f, 0.02f, 0.02f, 0.0f, 0.1f)
                val kind = if ((sx < 0f) == warmFirst) 0f else 1f
                pointSprites.add(PointSprite(sx, 5.55f, z, 20f, kind, i * 0.71f))
            }
        }
        val crossLampX = floatArrayOf(-56f, -40f, -24f, 24f, 40f, 56f)
        for (i in crossLampX.indices) {
            val x = crossLampX[i]
            for (sz in floatArrayOf(-7.7f, 7.7f)) {
                addBox(lists[MAT_SOLID], x - 0.11f, 0f, sz - 0.11f, x + 0.11f, 4.9f, sz + 0.11f, 0.16f, 0.02f, 0.02f, 0.0f, 0.1f)
                val kind = if ((i and 1) == 0) 1f else 0f
                pointSprites.add(PointSprite(x, 5.05f, sz, 18f, kind, i * 0.53f + sz * 0.2f))
            }
        }

        // Corner traffic signal poles + sprites (0..1 = Main N/S, 2..3 = Cross E/W)
        val corners = arrayOf(
            floatArrayOf(-10.6f, 10.6f, 0f),
            floatArrayOf(10.6f, -10.6f, 0f),
            floatArrayOf(-12.6f, -7.8f, 1f),
            floatArrayOf(12.6f, 7.8f, 1f)
        )
        for (ci in corners.indices) {
            val cx = corners[ci][0]; val cz = corners[ci][1]; val isCross = corners[ci][2] > 0.5f
            addBox(lists[MAT_SOLID], cx - 0.13f, 0f, cz - 0.13f, cx + 0.13f, 4.5f, cz + 0.13f, 0.22f, 0.02f, 0.02f, 0.0f, 0.1f)
            signalBulbOffsets[ci] = pointSprites.size
            pointSprites.add(PointSprite(cx, 4.65f, cz, 11.5f, if (isCross) 2.5f else 2.0f, ci.toFloat()))
        }

        // Avenue street tree canopies (roadVis = 0.30 so traffic peeks softly through foliage)
        for (tz in floatArrayOf(-68f, -52f, -36f, -20f, 20f, 34f)) {
            for (tx in floatArrayOf(-11.4f, 11.4f)) {
                addBox(lists[MAT_SOLID], tx - 1.05f, 1.8f, tz - 1.05f, tx + 1.05f, 3.6f, tz + 1.05f, 0.04f, 0.01f, 0.00f, 0.30f, 0.45f)
            }
        }

        // Hand-framed city core blocks matching aerial 3/4 diagonal corridor view.
        // (20.5, 14.0, 31.5, 26.5) trimmed to height 8.8f so right cross-street stays clearly visible.
        val buildings = ArrayList<Building>(160)
        fun addB(x0: Float, z0: Float, x1: Float, z1: Float, h: Float, mat: Int) {
            buildings.add(Building(x0, z0, x1, z1, h, mat))
        }

        // Q2 foreground-left dark low blocks flanking vacant lot
        addB(-48.0f, 12.0f, -37.0f, 26.0f, 11.0f, MAT_DARK)
        addB(-56.0f, 27.0f, -40.0f, 42.0f, 13.0f, MAT_DARK)

        // Q1 foreground-right dark commercial & mixed-use retail podium blocks
        addB(20.5f, 14.0f, 31.5f, 26.5f, 8.8f, MAT_RETAIL_LOW)
        addB(32.5f, 14.5f, 42.5f, 26.5f, 10.0f, MAT_DARK)
        addB(17.5f, 28.0f, 29.5f, 40.5f, 13.0f, MAT_RETAIL_LOW)
        addB(43.5f, 13.0f, 58.0f, 27.0f, 11.5f, MAT_DARK)

        // Q3 upper-left corner heritage arched landmark + varied architectural towers
        addB(-26.5f, -24.5f, -13.8f, -10.8f, 6.2f, MAT_LANDMARK)
        addB(-41.0f, -25.0f, -28.0f, -11.5f, 12.0f, MAT_RETAIL_LOW)
        addB(-57.0f, -26.5f, -42.5f, -11.2f, 20.0f, MAT_OFFICE_BAND)
        addB(-76.0f, -28.0f, -59.0f, -11.2f, 27.0f, MAT_GLASS_DIAG)
        addB(-29.0f, -42.0f, -14.0f, -27.5f, 21.5f, MAT_RESI_WARM)
        addB(-46.0f, -41.0f, -31.5f, -28.0f, 24.5f, MAT_BRUTALIST)
        addB(-27.0f, -64.0f, -14.0f, -45.0f, 27.5f, MAT_SLAB)
        addB(-45.0f, -62.0f, -30.5f, -45.0f, 32.0f, MAT_GLASS_DIAG)
        addB(-27.0f, -88.0f, -14.0f, -67.0f, 33.5f, MAT_RESI_WARM)
        addB(-46.0f, -86.0f, -31.0f, -66.0f, 39.0f, MAT_TOWER)

        // Q4 upper-right corridor varied slabs, office bands & escalating skyscrapers
        addB(17.5f, -34.0f, 28.0f, -11.5f, 15.0f, MAT_OFFICE_BAND)
        addB(17.5f, -60.0f, 28.0f, -37.0f, 20.0f, MAT_RESI_WARM)
        addB(17.5f, -86.0f, 28.5f, -63.0f, 25.0f, MAT_BRUTALIST)
        addB(17.5f, -112.0f, 28.5f, -89.0f, 30.0f, MAT_OFFICE_BAND)
        addB(30.5f, -29.0f, 54.0f, -11.0f, 22.5f, MAT_SLAB)
        addB(56.0f, -28.0f, 76.0f, -11.0f, 25.5f, MAT_RESI_WARM)
        addB(30.5f, -52.0f, 50.0f, -33.5f, 29.0f, MAT_OFFICE_BAND)
        addB(53.0f, -50.0f, 74.0f, -32.0f, 35.0f, MAT_GLASS_DIAG)
        addB(31.0f, -76.0f, 51.0f, -56.0f, 36.0f, MAT_TOWER)
        addB(54.5f, -76.0f, 75.5f, -55.0f, 41.0f, MAT_GLASS_DIAG)

        // Procedural skyline filler blocks reaching deep toward horizon
        for (attempt in 0 until 700) {
            if (buildings.size >= 150) break
            val cx = -185f + rng.nextFloat() * 370f
            val cz = -235f + rng.nextFloat() * 270f
            if (cx > -54f && cx < -12f && cz > 10f && cz < 45f) continue
            if (cx > 12f && cz > 40f) continue
            val w = 10f + rng.nextFloat() * 14f
            val d = 10f + rng.nextFloat() * 14f
            val x0 = cx - w * 0.5f; val x1 = cx + w * 0.5f
            val z0 = cz - d * 0.5f; val z1 = cz + d * 0.5f
            if (x1 > -CityAtlas.MAIN_BUILD_CLEAR_X && x0 < CityAtlas.MAIN_BUILD_CLEAR_X) continue
            if (z1 > -CityAtlas.CROSS_BUILD_CLEAR_Z && z0 < CityAtlas.CROSS_BUILD_CLEAR_Z) continue
            if (overlapsAny(x0, z0, x1, z1, 2.2f, buildings)) continue

            val dist = hypot(cx, cz)
            val baseH = (12f + (dist / 160f) * 28f).coerceIn(12f, 44f)
            val h = (baseH * (0.70f + rng.nextFloat() * 0.72f)).coerceIn(9f, 58f)
            val mRoll = rng.nextFloat()
            val mat = when {
                cz > 8f -> if (mRoll < 0.42f) MAT_RETAIL_LOW else MAT_DARK
                mRoll < 0.16f -> MAT_TOWER
                mRoll < 0.34f -> MAT_OFFICE_BAND
                mRoll < 0.52f -> MAT_RESI_WARM
                mRoll < 0.66f -> MAT_BRUTALIST
                mRoll < 0.80f -> MAT_GLASS_DIAG
                else -> MAT_SLAB
            }
            addB(x0, z0, x1, z1, h, mat)
        }

        // Emit building facades, rooftop parapets, mechanical penthouses & aviation beacons
        for ((idx, b) in buildings.withIndex()) {
            val dst = lists[b.mat]
            val bw = b.x1 - b.x0
            val bd = b.z1 - b.z0
            val zone = ((idx * 0.37f) % 1.0f)

            val uTileW = when (b.mat) {
                MAT_LANDMARK -> 1.0f
                MAT_RETAIL_LOW -> (bw / 14f).coerceAtLeast(1f)
                MAT_TOWER, MAT_GLASS_DIAG -> (bw / 15f).coerceAtLeast(1f)
                MAT_DARK, MAT_BRUTALIST -> (bw / 11f).coerceAtLeast(1f)
                else -> (bw / 16f).coerceAtLeast(1f)
            }
            val uTileD = when (b.mat) {
                MAT_LANDMARK -> 1.0f
                MAT_RETAIL_LOW -> (bd / 14f).coerceAtLeast(1f)
                MAT_TOWER, MAT_GLASS_DIAG -> (bd / 15f).coerceAtLeast(1f)
                MAT_DARK, MAT_BRUTALIST -> (bd / 11f).coerceAtLeast(1f)
                else -> (bd / 16f).coerceAtLeast(1f)
            }
            val vScale = when (b.mat) {
                MAT_LANDMARK, MAT_RETAIL_LOW -> 1.0f
                else -> (b.h / 18f).coerceIn(0.8f, 3.2f)
            }

            // Facade depth: per-building variation + darken walls facing away from horizon glow (-Z / -X)
            val baseTone = when (b.mat) {
                MAT_DARK -> 0.72f
                MAT_BRUTALIST -> 0.86f
                else -> 0.92f + ((idx * 17) % 10) * 0.016f
            }
            addQuad(dst, b.x0,0f,b.z1,0f,0f, b.x1,0f,b.z1,uTileW,0f, b.x1,b.h,b.z1,uTileW,vScale, b.x0,b.h,b.z1,0f,vScale, baseTone,baseTone,baseTone,0f, zone)
            addQuad(dst, b.x1,0f,b.z0,0f,0f, b.x0,0f,b.z0,uTileW,0f, b.x0,b.h,b.z0,uTileW,vScale, b.x1,b.h,b.z0,0f,vScale, baseTone*0.72f,baseTone*0.72f,baseTone*0.74f,0f, zone)
            addQuad(dst, b.x1,0f,b.z1,0f,0f, b.x1,0f,b.z0,uTileD,0f, b.x1,b.h,b.z0,uTileD,vScale, b.x1,b.h,b.z1,0f,vScale, baseTone*0.92f,baseTone*0.92f,baseTone*0.92f,0f, zone)
            addQuad(dst, b.x0,0f,b.z0,0f,0f, b.x0,0f,b.z1,uTileD,0f, b.x0,b.h,b.z1,uTileD,vScale, b.x0,b.h,b.z0,0f,vScale, baseTone*0.74f,baseTone*0.74f,baseTone*0.76f,0f, zone)

            // Recessed ground-floor lobby plinth band on taller buildings
            if (b.h >= 12f && b.mat != MAT_LANDMARK && b.mat != MAT_RETAIL_LOW) {
                val plinthH = 2.1f
                val bandTone = if (b.mat == MAT_OFFICE_BAND || b.mat == MAT_GLASS_DIAG) 0.14f else 0.09f
                val warmHint = if (b.mat == MAT_RESI_WARM) 0.08f else 0.02f
                val coolHint = if (b.mat == MAT_GLASS_DIAG || b.mat == MAT_OFFICE_BAND) 0.06f else 0.01f
                addBox(
                    lists[MAT_SOLID],
                    b.x0 - 0.14f, plinthH - 0.22f, b.z0 - 0.14f,
                    b.x1 + 0.14f, plinthH, b.z1 + 0.14f,
                    bandTone, coolHint, warmHint, 0f, zone
                )
            }

            // Base roof slab
            val roofR = if (b.mat == MAT_LANDMARK) 0.19f else 0.085f
            val roofB = if (b.mat == MAT_LANDMARK) 0.09f else 0.00f
            addQuad(
                lists[MAT_SOLID],
                b.x0, b.h, b.z0, 0f, 0f,
                b.x1, b.h, b.z0, 1f, 0f,
                b.x1, b.h, b.z1, 1f, 1f,
                b.x0, b.h, b.z1, 0f, 1f,
                roofR, 0.005f, roofB, 0f, zone
            )

            // Varied roof profiles alternating per building ID (flat parapet / setback / pitched / props)
            val profile = if (b.mat == MAT_LANDMARK || b.h < 10f) 0 else (idx % 4)
            val pH = 0.55f
            var topY = b.h

            when (profile) {
                1 -> {
                    // Stepped upper setback tier with matching facade material
                    val insetX = bw * 0.18f
                    val insetZ = bd * 0.18f
                    val tierH = (b.h * 0.16f).coerceIn(2.6f, 6.2f)
                    if (bw - insetX * 2f >= 4f && bd - insetZ * 2f >= 4f) {
                        val sx0 = b.x0 + insetX; val sx1 = b.x1 - insetX
                        val sz0 = b.z0 + insetZ; val sz1 = b.z1 - insetZ
                        val tv = (tierH / 18f).coerceIn(0.25f, 1.0f)
                        addQuad(dst, sx0,b.h,sz1,0f,0f, sx1,b.h,sz1,uTileW*0.64f,0f, sx1,b.h+tierH,sz1,uTileW*0.64f,tv, sx0,b.h+tierH,sz1,0f,tv, baseTone*0.95f,baseTone*0.95f,baseTone*0.95f,0f, zone)
                        addQuad(dst, sx1,b.h,sz0,0f,0f, sx0,b.h,sz0,uTileW*0.64f,0f, sx0,b.h+tierH,sz0,uTileW*0.64f,tv, sx1,b.h+tierH,sz0,0f,tv, baseTone*0.72f,baseTone*0.72f,baseTone*0.72f,0f, zone)
                        addQuad(dst, sx1,b.h,sz1,0f,0f, sx1,b.h,sz0,uTileD*0.64f,0f, sx1,b.h+tierH,sz0,uTileD*0.64f,tv, sx1,b.h+tierH,sz1,0f,tv, baseTone*0.88f,baseTone*0.88f,baseTone*0.88f,0f, zone)
                        addQuad(dst, sx0,b.h,sz0,0f,0f, sx0,b.h,sz1,uTileD*0.64f,0f, sx0,b.h+tierH,sz1,uTileD*0.64f,tv, sx0,b.h+tierH,sz0,0f,tv, baseTone*0.74f,baseTone*0.74f,baseTone*0.74f,0f, zone)
                        topY = b.h + tierH
                        addQuad(lists[MAT_SOLID], sx0,topY,sz0,0f,0f, sx1,topY,sz0,1f,0f, sx1,topY,sz1,1f,1f, sx0,topY,sz1,0f,1f, 0.095f,0.008f,0.01f,0f, zone)
                        addBox(lists[MAT_SOLID], sx0,topY,sz0, sx1,topY+pH,sz0+0.35f, 0.14f,0.01f,0.01f,0f, zone)
                        addBox(lists[MAT_SOLID], sx0,topY,sz1-0.35f, sx1,topY+pH,sz1, 0.14f,0.01f,0.01f,0f, zone)
                    }
                    // Lower terrace parapet
                    addBox(lists[MAT_SOLID], b.x0, b.h, b.z0, b.x1, b.h + 0.45f, b.z0 + 0.40f, 0.14f, 0.01f, 0.01f, 0f, zone)
                    addBox(lists[MAT_SOLID], b.x0, b.h, b.z1 - 0.40f, b.x1, b.h + 0.45f, b.z1, 0.14f, 0.01f, 0.01f, 0f, zone)
                }
                2 -> {
                    // Pitched / slanted architectural crown roof
                    val ridgeY = b.h + (minOf(bw, bd) * 0.22f).coerceIn(1.6f, 4.2f)
                    val mx = (b.x0 + b.x1) * 0.5f
                    addQuad(lists[MAT_SOLID], b.x0,b.h,b.z0,0f,0f, mx,ridgeY,b.z0,1f,0f, mx,ridgeY,b.z1,1f,1f, b.x0,b.h,b.z1,0f,1f, 0.11f,0.01f,0.01f,0f, zone)
                    addQuad(lists[MAT_SOLID], mx,ridgeY,b.z0,0f,0f, b.x1,b.h,b.z0,1f,0f, b.x1,b.h,b.z1,1f,1f, mx,ridgeY,b.z1,0f,1f, 0.15f,0.012f,0.015f,0f, zone)
                    addTri(lists[MAT_SOLID], b.x0,b.h,b.z1, b.x1,b.h,b.z1, mx,ridgeY,b.z1, 0.13f,0.01f,0.01f,0f, zone)
                    addTri(lists[MAT_SOLID], b.x1,b.h,b.z0, b.x0,b.h,b.z0, mx,ridgeY,b.z0, 0.09f,0.008f,0.01f,0f, zone)
                    topY = ridgeY
                }
                else -> {
                    // Classic flat parapet walls
                    addBox(lists[MAT_SOLID], b.x0, b.h, b.z0, b.x1, b.h + pH, b.z0 + 0.45f, 0.14f, 0.01f, 0.01f, 0f, zone)
                    addBox(lists[MAT_SOLID], b.x0, b.h, b.z1 - 0.45f, b.x1, b.h + pH, b.z1, 0.14f, 0.01f, 0.01f, 0f, zone)
                    addBox(lists[MAT_SOLID], b.x0, b.h, b.z0, b.x0 + 0.45f, b.h + pH, b.z1, 0.12f, 0.01f, 0.01f, 0f, zone)
                    addBox(lists[MAT_SOLID], b.x1 - 0.45f, b.h, b.z0, b.x1, b.h + pH, b.z1, 0.12f, 0.01f, 0.01f, 0f, zone)

                    // Rooftop props: elevator penthouse / HVAC boxes / water tank on stilts
                    if (b.h >= 12f && bw >= 9f && bd >= 9f) {
                        val mx = (b.x0 + b.x1) * 0.5f + (rng.nextFloat() - 0.5f) * (bw * 0.25f)
                        val mz = (b.z0 + b.z1) * 0.5f + (rng.nextFloat() - 0.5f) * (bd * 0.25f)
                        val mh = 1.6f + rng.nextFloat() * 1.4f
                        addBox(
                            lists[MAT_SOLID],
                            mx - 2.0f, b.h, mz - 1.6f,
                            mx + 2.0f, b.h + mh, mz + 1.6f,
                            0.13f, 0.01f, 0.01f, 0f, zone
                        )
                        if (profile == 3 && bw >= 11f && bd >= 11f) {
                            // Water tank on stilts near opposite roof corner
                            val tx = b.x0 + 2.6f
                            val tz = b.z1 - 2.6f
                            addBox(lists[MAT_SOLID], tx - 0.8f, b.h, tz - 0.8f, tx - 0.6f, b.h + 1.2f, tz - 0.6f, 0.12f, 0f, 0f, 0f, zone)
                            addBox(lists[MAT_SOLID], tx + 0.6f, b.h, tz - 0.8f, tx + 0.8f, b.h + 1.2f, tz - 0.6f, 0.12f, 0f, 0f, 0f, zone)
                            addBox(lists[MAT_SOLID], tx - 0.8f, b.h, tz + 0.6f, tx - 0.6f, b.h + 1.2f, tz + 0.8f, 0.12f, 0f, 0f, 0f, zone)
                            addBox(lists[MAT_SOLID], tx + 0.6f, b.h, tz + 0.6f, tx + 0.8f, b.h + 1.2f, tz + 0.8f, 0.12f, 0f, 0f, 0f, zone)
                            addBox(lists[MAT_SOLID], tx - 1.05f, b.h + 1.2f, tz - 1.05f, tx + 1.05f, b.h + 2.9f, tz + 1.05f, 0.16f, 0.01f, 0.015f, 0f, zone)
                        } else {
                            // Secondary low HVAC condenser box
                            val hx = b.x1 - 2.4f
                            val hz = b.z1 - 2.4f
                            addBox(lists[MAT_SOLID], hx - 1.1f, b.h, hz - 0.9f, hx + 1.1f, b.h + 0.85f, hz + 0.9f, 0.15f, 0.01f, 0.01f, 0f, zone)
                        }
                    }
                }
            }

            if (b.h >= 27f && b.mat != MAT_DARK && b.mat != MAT_RETAIL_LOW) {
                val bx = if (profile == 2) (b.x0 + b.x1) * 0.5f else b.x1 - 0.8f
                val bz = if (profile == 2) (b.z0 + b.z1) * 0.5f else b.z0 + 0.8f
                val mastH = 1.6f + (idx % 3) * 0.9f
                addBox(lists[MAT_SOLID], bx - 0.1f, topY, bz - 0.1f, bx + 0.1f, topY + mastH, bz + 0.1f, 0.16f, 0.0f, 0.0f, 0f, zone)
                pointSprites.add(PointSprite(bx, topY + mastH + 0.15f, bz, 12f, 3.0f, idx * 0.91f))
            }
        }

        var totalFloats = 0
        for (l in lists) totalFloats += l.size
        val packed = FloatArray(totalFloats)
        var cursorVert = 0
        var cursorFloat = 0
        for (m in 0 until MAT_COUNT) {
            val l = lists[m]
            val countVert = l.size / FLOATS_PER_VERTEX
            for (i in l.indices) packed[cursorFloat + i] = l[i]
            ranges.add(DrawRange(m, cursorVert, countVert))
            cursorVert += countVert
            cursorFloat += l.size
        }

        val buf = ByteBuffer.allocateDirect(packed.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buf.put(packed).position(0)

        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vboId = ids[0]
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, packed.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun bindAttributes() {
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, STRIDE_BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, STRIDE_BYTES, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, STRIDE_BYTES, 20)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 1, GLES30.GL_FLOAT, false, STRIDE_BYTES, 36)
    }

    fun unbindAttributes() {
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glDisableVertexAttribArray(3)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }
}
