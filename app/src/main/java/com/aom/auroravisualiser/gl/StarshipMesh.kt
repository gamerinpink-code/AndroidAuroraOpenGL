package com.aom.auroravisualiser.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.*

/**
 * Procedural OpenGL ES 3.0 3D Starfleet-inspired starship mesh + additive warp trail ribbons
 * + depth-occluded navigation beacons and nacelle exhaust flares.
 *
 * Coordinate convention (right-handed, matching chase camera):
 *   +Z = forward (bow), +Y = up (dorsal), +X = port (left from rear chase camera).
 */
class StarshipMesh {

    companion object {
        // Hull vertex layout: pos(3) + normal(3) + partId(1) = 7 floats (28 bytes)
        private const val HULL_FLOATS = 7
        private const val HULL_STRIDE = HULL_FLOATS * 4

        // Warp trail ribbon layout: anchor(3) + params(4) + style(4) = 11 floats (44 bytes)
        private const val TRAIL_FLOATS = 11
        private const val TRAIL_STRIDE = TRAIL_FLOATS * 4
        private const val TRAIL_SEGMENTS = 14

        // Beacon/flare quad layout: center(3) + corner(2) + meta(2) = 7 floats (28 bytes)
        private const val BEACON_FLOATS = 7
        private const val BEACON_STRIDE = BEACON_FLOATS * 4
    }

    private data class Vec3(val x: Float, val y: Float, val z: Float)

    private var hullVbo = 0
    private var hullIbo = 0
    private var hullIndexCount = 0

    private var trailVbo = 0
    private var trailIbo = 0
    private var trailIndexCount = 0

    private var beaconVbo = 0
    private var beaconIbo = 0
    private var beaconIndexCount = 0

    fun init() {
        buildHullBuffers()
        buildTrailBuffers()
        buildBeaconBuffers()
    }

    fun drawHull() {
        if (hullVbo == 0 || hullIbo == 0 || hullIndexCount == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, hullVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, hullIbo)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, HULL_STRIDE, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, HULL_STRIDE, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, HULL_STRIDE, 6 * 4)

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, hullIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    fun drawTrails() {
        if (trailVbo == 0 || trailIbo == 0 || trailIndexCount == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, trailVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, trailIbo)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, TRAIL_STRIDE, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, TRAIL_STRIDE, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, TRAIL_STRIDE, 7 * 4)

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, trailIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    fun drawBeacons() {
        if (beaconVbo == 0 || beaconIbo == 0 || beaconIndexCount == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, beaconVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, beaconIbo)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, BEACON_STRIDE, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, BEACON_STRIDE, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, BEACON_STRIDE, 5 * 4)

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, beaconIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun buildHullBuffers() {
        val verts = ArrayList<Float>(4500 * HULL_FLOATS)
        val inds = ArrayList<Short>(7500 * 3)

        fun addVert(p: Vec3, n: Vec3, partId: Float): Int {
            val len = sqrt(n.x * n.x + n.y * n.y + n.z * n.z)
            val nx = if (len > 1e-6f) n.x / len else 0f
            val ny = if (len > 1e-6f) n.y / len else 1f
            val nz = if (len > 1e-6f) n.z / len else 0f
            val idx = verts.size / HULL_FLOATS
            verts.add(p.x); verts.add(p.y); verts.add(p.z)
            verts.add(nx); verts.add(ny); verts.add(nz)
            verts.add(partId)
            return idx
        }

        fun addTri(a: Int, b: Int, c: Int) {
            inds.add(a.toShort())
            inds.add(b.toShort())
            inds.add(c.toShort())
        }

        fun addQuad(a: Int, b: Int, c: Int, d: Int) {
            addTri(a, b, c)
            addTri(a, c, d)
        }

        fun superellipse(a: Float, rx: Float, ry: Float, expP: Float): Pair<Float, Float> {
            val ca = cos(a)
            val sa = sin(a)
            val p = 2f / expP
            val x = abs(ca).pow(p) * (if (ca >= 0f) rx else -rx)
            val y = abs(sa).pow(p) * (if (sa >= 0f) ry else -ry)
            return x to y
        }

        fun cross(a: Vec3, b: Vec3) = Vec3(
            a.y * b.z - a.z * b.y,
            a.z * b.x - a.x * b.z,
            a.x * b.y - a.y * b.x
        )

        fun sub(a: Vec3, b: Vec3) = Vec3(a.x - b.x, a.y - b.y, a.z - b.z)
        fun add(a: Vec3, b: Vec3) = Vec3(a.x + b.x, a.y + b.y, a.z + b.z)
        fun mul(a: Vec3, s: Float) = Vec3(a.x * s, a.y * s, a.z * s)
        fun norm(a: Vec3): Vec3 {
            val l = sqrt(a.x * a.x + a.y * a.y + a.z * a.z)
            return if (l > 1e-6f) Vec3(a.x / l, a.y / l, a.z / l) else Vec3(0f, 1f, 0f)
        }

        fun addEllipsoid(
            cx: Float, cy: Float, cz: Float,
            rx: Float, ry: Float, rz: Float,
            segLon: Int, segLat: Int,
            partId: Float,
            yPow: Float = 1f
        ) {
            val grid = Array(segLat + 1) { IntArray(segLon) }
            val pi = PI.toFloat()
            for (i in 0..segLat) {
                val phi = -pi * 0.5f + (i.toFloat() / segLat) * pi
                val sp = sin(phi)
                val cp = max(cos(phi), 0f)
                val yOff = abs(sp).pow(yPow) * (if (sp >= 0f) ry else -ry)
                for (j in 0 until segLon) {
                    val th = (j.toFloat() / segLon) * pi * 2f
                    val st = sin(th)
                    val ct = cos(th)
                    val p = Vec3(cx + rx * cp * st, cy + yOff, cz + rz * cp * ct)
                    val n = Vec3((st * cp) / rx, sp / ry, (ct * cp) / rz)
                    grid[i][j] = addVert(p, n, partId)
                }
            }
            for (i in 0 until segLat) {
                for (j in 0 until segLon) {
                    val jn = (j + 1) % segLon
                    val a = grid[i][j]
                    val b = grid[i][jn]
                    val c = grid[i + 1][jn]
                    val d = grid[i + 1][j]
                    when (i) {
                        0 -> addTri(a, c, d)
                        segLat - 1 -> addTri(a, b, c)
                        else -> addQuad(a, b, c, d)
                    }
                }
            }
        }

        fun addLoft(
            rings: List<List<Vec3>>,
            capStartDir: Vec3?,
            capEndDir: Vec3?,
            partId: Float,
            mirrorX: Boolean = false
        ) {
            val rCount = rings.size
            val mCount = rings[0].size
            val proc = rings.map { ring ->
                if (mirrorX) ring.map { Vec3(-it.x, it.y, it.z) } else ring
            }
            val startDir = if (capStartDir != null && mirrorX) Vec3(-capStartDir.x, capStartDir.y, capStartDir.z) else capStartDir
            val endDir = if (capEndDir != null && mirrorX) Vec3(-capEndDir.x, capEndDir.y, capEndDir.z) else capEndDir

            val vnx = Array(rCount) { FloatArray(mCount) }
            val vny = Array(rCount) { FloatArray(mCount) }
            val vnz = Array(rCount) { FloatArray(mCount) }

            for (r in 0 until rCount - 1) {
                for (j in 0 until mCount) {
                    val jn = (j + 1) % mCount
                    val a = proc[r][j]
                    val b = proc[r][jn]
                    val c = proc[r + 1][jn]
                    val d = proc[r + 1][j]
                    val fn1: Vec3
                    val fn2: Vec3
                    if (!mirrorX) {
                        fn1 = cross(sub(b, a), sub(c, a))
                        fn2 = cross(sub(c, a), sub(d, a))
                    } else {
                        fn1 = cross(sub(d, a), sub(c, a))
                        fn2 = cross(sub(c, a), sub(b, a))
                    }
                    vnx[r][j] += fn1.x + fn2.x; vny[r][j] += fn1.y + fn2.y; vnz[r][j] += fn1.z + fn2.z
                    vnx[r][jn] += fn1.x; vny[r][jn] += fn1.y; vnz[r][jn] += fn1.z
                    vnx[r + 1][jn] += fn1.x + fn2.x; vny[r + 1][jn] += fn1.y + fn2.y; vnz[r + 1][jn] += fn1.z + fn2.z
                    vnx[r + 1][j] += fn2.x; vny[r + 1][j] += fn2.y; vnz[r + 1][j] += fn2.z
                }
            }

            val base = verts.size / HULL_FLOATS
            for (r in 0 until rCount) {
                for (j in 0 until mCount) {
                    addVert(proc[r][j], Vec3(vnx[r][j], vny[r][j], vnz[r][j]), partId)
                }
            }

            for (r in 0 until rCount - 1) {
                for (j in 0 until mCount) {
                    val jn = (j + 1) % mCount
                    val a = base + r * mCount + j
                    val b = base + r * mCount + jn
                    val c = base + (r + 1) * mCount + jn
                    val d = base + (r + 1) * mCount + j
                    if (!mirrorX) addQuad(a, b, c, d) else addQuad(a, d, c, b)
                }
            }

            if (startDir != null) {
                var sx = 0f; var sy = 0f; var sz = 0f
                for (p in proc[0]) { sx += p.x; sy += p.y; sz += p.z }
                val ci = addVert(Vec3(sx / mCount, sy / mCount, sz / mCount), startDir, partId)
                val ringIdx = IntArray(mCount) { j -> addVert(proc[0][j], startDir, partId) }
                for (j in 0 until mCount) {
                    val jn = (j + 1) % mCount
                    if (!mirrorX) addTri(ci, ringIdx[jn], ringIdx[j]) else addTri(ci, ringIdx[j], ringIdx[jn])
                }
            }

            if (endDir != null) {
                val last = proc[rCount - 1]
                var sx = 0f; var sy = 0f; var sz = 0f
                for (p in last) { sx += p.x; sy += p.y; sz += p.z }
                val ci = addVert(Vec3(sx / mCount, sy / mCount, sz / mCount), endDir, partId)
                val ringIdx = IntArray(mCount) { j -> addVert(last[j], endDir, partId) }
                for (j in 0 until mCount) {
                    val jn = (j + 1) % mCount
                    if (!mirrorX) addTri(ci, ringIdx[j], ringIdx[jn]) else addTri(ci, ringIdx[jn], ringIdx[j])
                }
            }
        }

        val twoPi = PI.toFloat() * 2f

        // 0. Primary elongated oval saucer hull
        addEllipsoid(0f, 0.22f, 0.58f, 0.78f, 0.114f, 0.96f, 48, 18, 0f, yPow = 0.86f)

        // 1. Dorsal superstructure deck + bridge crown dome
        addEllipsoid(0f, 0.295f, 0.44f, 0.30f, 0.072f, 0.44f, 28, 12, 1f, yPow = 0.90f)
        addEllipsoid(0f, 0.358f, 0.48f, 0.098f, 0.036f, 0.118f, 20, 10, 1f, yPow = 0.92f)

        // 2. Twin aft impulse thruster pods flanking saucer stern
        val impulseSlices = listOf(
            floatArrayOf(-0.345f, 0.118f, 0.030f, 0.205f, 0.255f),
            floatArrayOf(-0.320f, 0.128f, 0.036f, 0.205f, 0.255f),
            floatArrayOf(-0.080f, 0.145f, 0.044f, 0.195f, 0.252f)
        )
        for (mirror in listOf(false, true)) {
            val rings = impulseSlices.map { s ->
                List(16) { j ->
                    val (px, py) = superellipse((j / 16f) * twoPi, s[1], s[2], 3.2f)
                    Vec3(s[3] + px, s[4] + py, s[0])
                }
            }
            addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 2f, mirrorX = mirror)
        }

        // 3. Swept aerodynamic dorsal neck (swapped superellipse axes for CCW outward winding around +Y)
        val neckRings = List(10) { k ->
            val t = k / 9f
            val y = -0.15f + t * 0.40f
            val zc = -0.13f + t * 0.30f
            val waist = 1f - 0.16f * sin(t * PI.toFloat())
            val hx = 0.095f * waist
            val hz = (0.31f - t * 0.06f) * (0.94f + 0.06f * sin(t * PI.toFloat()))
            List(16) { j ->
                val (sz, sx) = superellipse((j / 16f) * twoPi, hz, hx, 2.8f)
                Vec3(sx, y, zc + sz)
            }
        }
        addLoft(neckRings, Vec3(0f, -1f, 0f), Vec3(0f, 1f, 0f), 3f)

        // 4. Secondary engineering hull (sleek tapered fuselage, bow cap at z = +0.42)
        val engCount = 22
        val engRings = List(engCount) { k ->
            val t = k.toFloat() / (engCount - 1)
            val z = -0.92f + t * 1.34f
            var rx = 0.042f + 0.195f * sin(t * PI.toFloat() * 0.88f).pow(0.72f)
            var ry = 0.038f + 0.132f * sin(t * PI.toFloat() * 0.88f).pow(0.75f)
            if (t > 0.78f) {
                val u = (t - 0.78f) / 0.22f
                rx *= (1f - 0.10f * u)
                ry *= (1f - 0.08f * u)
            }
            val cy = -0.20f + t * 0.025f
            List(28) { j ->
                val (sx, sy0) = superellipse((j / 28f) * twoPi, rx, ry, 2.2f)
                val sy = if (sy0 > 0f) sy0 * 0.90f else sy0
                Vec3(sx, cy + sy, z)
            }
        }
        addLoft(engRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 4f)

        // 5. Forward glowing deflector dish seated cleanly proud of engineering hull front cap (z = 0.424..0.448)
        val defCx = 0f
        val defCy = -0.175f
        val defBaseZ = 0.424f
        val defRx = 0.140f
        val defRy = 0.095f
        val defRingsN = 5
        val defSeg = 24
        val defCenter = addVert(Vec3(defCx, defCy, defBaseZ + 0.024f), Vec3(0f, 0f, 1f), 5f)
        val defGrid = Array(defRingsN) { rIdx ->
            val rf = (rIdx + 1f) / defRingsN
            val zDish = defBaseZ + 0.024f * (1f - rf * rf)
            IntArray(defSeg) { j ->
                val a = (j.toFloat() / defSeg) * twoPi
                val ca = cos(a)
                val sa = sin(a)
                addVert(
                    Vec3(defCx + ca * defRx * rf, defCy + sa * defRy * rf, zDish),
                    Vec3(ca * rf * 0.35f, sa * rf * 0.35f, 1f),
                    5f
                )
            }
        }
        for (j in 0 until defSeg) {
            val jn = (j + 1) % defSeg
            addTri(defCenter, defGrid[0][j], defGrid[0][jn])
        }
        for (r in 0 until defRingsN - 1) {
            for (j in 0 until defSeg) {
                val jn = (j + 1) % defSeg
                addQuad(defGrid[r][j], defGrid[r + 1][j], defGrid[r + 1][jn], defGrid[r][jn])
            }
        }

        // 6. Twin swept nacelle pylons (airfoil superellipse struts flush from hull to nacelles)
        val pRoot = Vec3(0.12f, -0.15f, -0.32f)
        val pTip = Vec3(0.72f, 0.24f, -0.78f)
        val ax = norm(sub(pTip, pRoot))
        val ay = norm(cross(Vec3(0f, 0f, 1f), ax))
        val az = norm(cross(ax, ay))
        for (mirror in listOf(false, true)) {
            val rings = List(8) { k ->
                val t = k / 7f
                val center = add(mul(pRoot, 1f - t), mul(pTip, t))
                val chord = 0.195f * (1f - t) + 0.132f * t
                val thick = 0.025f * (1f - t) + 0.020f * t
                List(14) { j ->
                    val (syL, szL) = superellipse((j / 14f) * twoPi, thick, chord, 2.6f)
                    add(add(center, mul(ay, syL)), mul(az, szL))
                }
            }
            addLoft(rings, mul(ax, -1f), ax, 6f, mirrorX = mirror)
        }

        // 7. Twin beveled warp nacelles
        for (mirror in listOf(false, true)) {
            val rings = List(16) { k ->
                val t = k / 15f
                val z = -1.42f + t * 1.34f
                var taper = 0.74f + 0.26f * t.pow(0.55f)
                if (t < 0.06f) taper *= (0.90f + 0.10f * (t / 0.06f))
                val rx = 0.078f * taper
                val ry = 0.090f * taper
                List(24) { j ->
                    val (sx, sy) = superellipse((j / 24f) * twoPi, rx, ry, 3.4f)
                    Vec3(0.72f + sx, 0.24f + sy, z)
                }
            }
            addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 7f, mirrorX = mirror)
        }

        // 8. Twin front Bussard collector domes
        for (sxSign in listOf(1f, -1f)) {
            addEllipsoid(0.72f * sxSign, 0.24f, -0.09f, 0.075f, 0.087f, 0.155f, 18, 10, 8f)
        }

        // 9. Twin rear warp plasma exhaust nozzles (8 mm clear of aft cap to avoid z-fighting)
        for (sxSign in listOf(1f, -1f)) {
            val cx = 0.72f * sxSign
            val cy = 0.24f
            val cz = -1.428f
            val ci = addVert(Vec3(cx, cy, cz - 0.006f), Vec3(0f, 0f, -1f), 9f)
            val rv = IntArray(20) { j ->
                val (sx, sy) = superellipse((j / 20f) * twoPi, 0.048f, 0.056f, 3.0f)
                addVert(Vec3(cx + sx, cy + sy, cz), Vec3(0f, 0f, -1f), 9f)
            }
            for (j in 0 until 20) {
                val jn = (j + 1) % 20
                addTri(ci, rv[jn], rv[j])
            }
        }

        hullIndexCount = inds.size
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        hullVbo = ids[0]
        hullIbo = ids[1]

        val vBuf: FloatBuffer = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
            .put(verts.toFloatArray()).apply { position(0) }
        val iBuf: ShortBuffer = ByteBuffer.allocateDirect(inds.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
            .put(inds.toShortArray()).apply { position(0) }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, hullVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, hullIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, inds.size * 2, iBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun buildTrailBuffers() {
        data class TrailSpec(
            val anchor: Vec3,
            val baseWidth: Float,
            val spreadScale: Float,
            val baseLen: Float,
            val fadeRate: Float,
            val surgeSpeed: Float,
            val type: Float
        )

        val specs = listOf(
            // Twin main warp nacelle plasma ribbons (tighter wake length for pulled-back chase view)
            TrailSpec(Vec3(0.72f, 0.24f, -1.428f), 0.068f, 2.15f, 4.0f, 0.56f, 18.0f, 0f),
            TrailSpec(Vec3(-0.72f, 0.24f, -1.428f), 0.068f, 2.15f, 4.0f, 0.56f, 18.0f, 0f),
            // Twin razor-thin outer slipstream wisps
            TrailSpec(Vec3(0.80f, 0.24f, -1.24f), 0.028f, 1.75f, 3.4f, 0.68f, 25.0f, 1f),
            TrailSpec(Vec3(-0.80f, 0.24f, -1.24f), 0.028f, 1.75f, 3.4f, 0.68f, 25.0f, 1f),
            // Twin fiery aft saucer impulse thruster plumes
            TrailSpec(Vec3(0.205f, 0.255f, -0.348f), 0.052f, 1.05f, 0.92f, 2.10f, 16.0f, 2f),
            TrailSpec(Vec3(-0.205f, 0.255f, -0.348f), 0.052f, 1.05f, 0.92f, 2.10f, 16.0f, 2f)
        )

        val verts = ArrayList<Float>(specs.size * (TRAIL_SEGMENTS + 1) * 2 * TRAIL_FLOATS)
        val inds = ArrayList<Short>(specs.size * TRAIL_SEGMENTS * 6)

        for (sp in specs) {
            val base = verts.size / TRAIL_FLOATS
            for (seg in 0..TRAIL_SEGMENTS) {
                val s = seg.toFloat() / TRAIL_SEGMENTS
                for (side in floatArrayOf(-1f, 1f)) {
                    verts.add(sp.anchor.x); verts.add(sp.anchor.y); verts.add(sp.anchor.z)
                    verts.add(s); verts.add(side); verts.add(sp.baseWidth); verts.add(sp.spreadScale)
                    verts.add(sp.baseLen); verts.add(sp.fadeRate); verts.add(sp.surgeSpeed); verts.add(sp.type)
                }
            }
            for (seg in 0 until TRAIL_SEGMENTS) {
                val a = base + seg * 2
                val b = a + 1
                val c = a + 2
                val d = a + 3
                inds.add(a.toShort()); inds.add(b.toShort()); inds.add(c.toShort())
                inds.add(b.toShort()); inds.add(d.toShort()); inds.add(c.toShort())
            }
        }

        trailIndexCount = inds.size
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        trailVbo = ids[0]
        trailIbo = ids[1]

        val vBuf = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
            .put(verts.toFloatArray()).apply { position(0) }
        val iBuf = ByteBuffer.allocateDirect(inds.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
            .put(inds.toShortArray()).apply { position(0) }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, trailVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, trailIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, inds.size * 2, iBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun buildBeaconBuffers() {
        // (center, size, beaconType: 0=red port nav, 1=green stbd nav, 2=white strobe, 3=nozzle flare)
        val specs = listOf(
            Triple(Vec3(0.778f, 0.225f, 0.56f), 0.115f, 0f),
            Triple(Vec3(-0.778f, 0.225f, 0.56f), 0.115f, 1f),
            Triple(Vec3(0f, 0.408f, 0.48f), 0.11f, 2f),
            Triple(Vec3(0f, -0.175f, -0.935f), 0.105f, 2f),
            Triple(Vec3(0.72f, 0.24f, -1.435f), 0.18f, 3f),
            Triple(Vec3(-0.72f, 0.24f, -1.435f), 0.18f, 3f)
        )

        val corners = arrayOf(
            floatArrayOf(-1f, -1f),
            floatArrayOf(1f, -1f),
            floatArrayOf(1f, 1f),
            floatArrayOf(-1f, 1f)
        )

        val verts = ArrayList<Float>(specs.size * 4 * BEACON_FLOATS)
        val inds = ArrayList<Short>(specs.size * 6)

        for ((center, size, type) in specs) {
            val base = verts.size / BEACON_FLOATS
            for (c in corners) {
                verts.add(center.x); verts.add(center.y); verts.add(center.z)
                verts.add(c[0]); verts.add(c[1])
                verts.add(size); verts.add(type)
            }
            inds.add(base.toShort()); inds.add((base + 1).toShort()); inds.add((base + 2).toShort())
            inds.add(base.toShort()); inds.add((base + 2).toShort()); inds.add((base + 3).toShort())
        }

        beaconIndexCount = inds.size
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        beaconVbo = ids[0]
        beaconIbo = ids[1]

        val vBuf = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
            .put(verts.toFloatArray()).apply { position(0) }
        val iBuf = ByteBuffer.allocateDirect(inds.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
            .put(inds.toShortArray()).apply { position(0) }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, beaconVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, beaconIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, inds.size * 2, iBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }
}
