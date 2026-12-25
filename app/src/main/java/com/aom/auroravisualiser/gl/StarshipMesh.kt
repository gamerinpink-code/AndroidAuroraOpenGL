package com.aom.auroravisualiser.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.*

/**
 * Procedural OpenGL ES 3.0 3D Intrepid-class (USS Voyager-inspired) starship mesh
 * + additive curved warp trail ribbons + depth-occluded navigation beacons and exhaust flares.
 *
 * Rest pose keeps the variable-geometry pylons horizontal (0 deg); STARSHIP_VERTEX_SHADER,
 * WARP_TRAIL_VERTEX_SHADER, and BEACON_VERTEX_SHADER pivot the pylons upward around hinge
 * H = (+/-0.23, -0.02) and rigidly translate the compact nacelles along the exact hinge arc.
 *
 * Coordinate convention (right-handed, matching chase camera):
 *   +Z = forward (bow), +Y = up (dorsal), +X = port (left from rear chase camera).
 */
class StarshipMesh {

    companion object {
        // Shared variable-geometry nacelle hinge constants (mirrored identically in Presets.kt shaders)
        const val NACELLE_HINGE_X = 0.23f
        const val NACELLE_HINGE_Y = -0.02f
        const val NACELLE_ATTACH_X = 0.66f

        // Hull vertex layout: pos(3) + normal(3) + partId(1) = 7 floats (28 bytes)
        private const val HULL_FLOATS = 7
        private const val HULL_STRIDE = HULL_FLOATS * 4

        // Warp trail ribbon layout: anchor(3) + params(4) + style(4) = 11 floats (44 bytes)
        private const val TRAIL_FLOATS = 11
        private const val TRAIL_STRIDE = TRAIL_FLOATS * 4
        private const val TRAIL_SEGMENTS = 12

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
        val verts = ArrayList<Float>(5400 * HULL_FLOATS)
        val inds = ArrayList<Short>(9400 * 3)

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

        val pi = PI.toFloat()
        val twoPi = pi * 2f

        // 0. Primary elongated Intrepid-class arrowhead/teardrop saucer (z = -0.24 .. +1.64)
        // Mirrors saucerHalfW(z) inside STARSHIP_FRAGMENT_SHADER so windows & phasers hug the exact rim.
        val saucerSteps = 22
        val saucerSeg = 32
        val saucerRings = List(saucerSteps) { k ->
            val u = k.toFloat() / (saucerSteps - 1)
            val z = -0.24f + u * 1.88f
            val hw = if (u < 0.34f) {
                val s = u / 0.34f
                (0.25f + 0.44f * sin(s * pi * 0.5f).pow(0.72f)).coerceAtLeast(0.025f)
            } else {
                val s = (u - 0.34f) / 0.66f
                (0.69f * max(0f, 1f - s.pow(1.92f)).pow(0.50f)).coerceAtLeast(0.025f)
            }
            val thEnv = max(0f, sin(u.coerceIn(0f, 1f).pow(0.78f) * pi))
            val hTop = 0.014f + 0.095f * thEnv.pow(0.72f)
            val hBot = 0.012f + 0.072f * thEnv.pow(0.74f)
            val cy = 0.228f - 0.020f * (1f - u) * (1f - u) + 0.012f * sin(u * pi)
            List(saucerSeg) { j ->
                val (sx, sy0) = superellipse((j.toFloat() / saucerSeg) * twoPi, hw, 1f, 2.30f)
                val y = cy + if (sy0 >= 0f) sy0 * hTop else sy0 * hBot
                Vec3(sx, y, z)
            }
        }
        addLoft(saucerRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 0f)

        // 1. Sleek elongated teardrop dorsal command deck + forward bridge crown dome
        val deckSteps = 18
        val deckSeg = 24
        val deckRings = List(deckSteps) { k ->
            val u = k.toFloat() / (deckSteps - 1)
            val z = -0.32f + u * 1.18f
            val tEnv = max(0f, sin(u * pi))
            val hw = 0.068f + 0.215f * tEnv.pow(0.72f) * (1f - 0.16f * u)
            val hh = 0.020f + 0.048f * tEnv.pow(0.65f)
            val cy = 0.292f - 0.026f * (1f - u).pow(1.6f) + 0.015f * sin(u * pi)
            List(deckSeg) { j ->
                val (sx, sy0) = superellipse((j.toFloat() / deckSeg) * twoPi, hw, hh, 2.6f)
                val sy = if (sy0 >= 0f) sy0 else sy0 * 0.65f
                Vec3(sx, cy + sy, z)
            }
        }
        addLoft(deckRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 1f)
        addEllipsoid(0f, 0.348f, 0.44f, 0.095f, 0.036f, 0.155f, 20, 10, 1f, yPow = 0.90f)

        // 2. Twin aft saucer-shoulder impulse engine housings (gunmetal pods; glowing rear slit only)
        val impulseSlices = listOf(
            floatArrayOf(-0.345f, 0.118f, 0.030f, 0.328f, 0.228f),
            floatArrayOf(-0.220f, 0.132f, 0.036f, 0.345f, 0.236f),
            floatArrayOf(-0.080f, 0.112f, 0.028f, 0.352f, 0.230f)
        )
        for (mirror in listOf(false, true)) {
            val rings = impulseSlices.map { s ->
                List(16) { j ->
                    val (px, py) = superellipse((j / 16f) * twoPi, s[1], s[2], 3.6f)
                    Vec3(s[3] + px, s[4] + py, s[0])
                }
            }
            addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 2f, mirrorX = mirror)
        }

        // 3. Neckless continuous blended dorsal spine (fuses saucer directly to secondary engineering hull)
        val spineSteps = 16
        val spineRings = List(spineSteps) { k ->
            val u = k.toFloat() / (spineSteps - 1)
            val z = -0.82f + u * 1.30f
            val hw = 0.090f + 0.185f * sin((u * 0.90f + 0.10f).coerceAtMost(1f) * pi * 0.72f).pow(0.78f)
            val yTop = 0.082f + 0.195f * u.pow(0.70f)
            val yBot = -0.095f + 0.045f * u.pow(0.85f)
            val cy = 0.5f * (yTop + yBot)
            val hh = max(0.042f, 0.5f * (yTop - yBot))
            List(22) { j ->
                val (sx, sy) = superellipse((j / 22f) * twoPi, hw, hh, 2.5f)
                Vec3(sx, cy + sy, z)
            }
        }
        addLoft(spineRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 3f)

        // 4. Secondary engineering hull (wide teardrop front tapering up to beveled shuttlebay fantail)
        val engSteps = 16
        val engSeg = 22
        val engRings = List(engSteps) { k ->
            val u = k.toFloat() / (engSteps - 1)
            val z = -1.08f + u * 1.56f
            val rx = if (u < 0.70f) {
                val s = u / 0.70f
                0.130f + 0.185f * s.pow(0.62f)
            } else {
                val s = (u - 0.70f) / 0.30f
                0.315f * (1f - 0.32f * s.pow(1.35f))
            }
            var yBot = -0.015f - 0.195f * sin((u * 1.03f).coerceAtMost(1f) * pi * 0.76f).pow(0.70f)
            if (u > 0.78f) {
                yBot += 0.024f * ((u - 0.78f) / 0.22f)
            }
            val yTop = 0.085f + 0.055f * u.pow(0.55f)
            val cy = 0.5f * (yTop + yBot)
            val hh = max(0.036f, 0.5f * (yTop - yBot))
            List(engSeg) { j ->
                val (sx0, sy0) = superellipse((j.toFloat() / engSeg) * twoPi, rx, hh, 2.65f)
                val sx = if (sy0 < 0f) sx0 * (1f - 0.15f * (-sy0 / hh)) else sx0
                Vec3(sx, cy + sy0, z)
            }
        }
        addLoft(engRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 4f)

        // 5. Recessed elliptical glowing blue main deflector dish + outer bronze housing collar
        val defCx = 0f
        val defCy = -0.050f
        val defBaseZ = 0.486f
        val defRx = 0.172f
        val defRy = 0.102f
        val defRingsN = 6
        val defSeg = 28
        val defCenter = addVert(Vec3(defCx, defCy, defBaseZ + 0.016f), Vec3(0f, 0f, 1f), 5f)
        val defGrid = Array(defRingsN) { rIdx ->
            val rf = (rIdx + 1f) / defRingsN
            val zDish = defBaseZ + if (rf < 0.85f) {
                0.024f * (rf - 0.55f) * (rf - 0.55f)
            } else {
                0.020f * (1f - (rf - 0.85f) * 2.5f)
            }
            IntArray(defSeg) { j ->
                val a = (j.toFloat() / defSeg) * twoPi
                val ca = cos(a)
                val sa = sin(a)
                addVert(
                    Vec3(defCx + ca * defRx * rf, defCy + sa * defRy * rf, zDish),
                    Vec3(ca * rf * 0.25f, sa * rf * 0.25f, 1f),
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

        // 6. Twin stubby swept variable-geometry nacelle pylons (rest pose 0 deg; pivoted in vertex shader)
        val pRoot = Vec3(0.14f, NACELLE_HINGE_Y, -0.54f)
        val pTip = Vec3(NACELLE_ATTACH_X, NACELLE_HINGE_Y, -0.78f)
        val ax = norm(sub(pTip, pRoot))
        val ay = norm(cross(Vec3(0f, 0f, 1f), ax))
        val az = norm(cross(ax, ay))
        for (mirror in listOf(false, true)) {
            val rings = List(8) { k ->
                val t = k / 7f
                val center = add(mul(pRoot, 1f - t), mul(pTip, t))
                val chord = 0.215f * (1f - t) + 0.145f * t
                val thick = 0.032f * (1f - t) + 0.023f * t
                List(16) { j ->
                    val (syL, szL) = superellipse((j / 16f) * twoPi, thick, chord, 2.8f)
                    add(add(center, mul(ay, syL)), mul(az, szL))
                }
            }
            addLoft(rings, mul(ax, -1f), ax, 6f, mirrorX = mirror)
        }

        // 7. Twin compact beveled Intrepid-class warp nacelles (z = -1.36 .. -0.42, clear aft of saucer!)
        val nacelleSteps = 12
        val nacelleSeg = 18
        for (mirror in listOf(false, true)) {
            val rings = List(nacelleSteps) { k ->
                val t = k.toFloat() / (nacelleSteps - 1)
                val z = -1.36f + t * 0.94f
                var taperX = 0.70f + 0.30f * t.pow(0.50f)
                var taperY = 0.66f + 0.34f * t.pow(0.56f)
                if (t < 0.09f) {
                    val u = t / 0.09f
                    taperX *= 0.85f + 0.15f * u
                    taperY *= 0.82f + 0.18f * u
                }
                val rx = 0.092f * taperX
                val ry = 0.072f * taperY
                List(nacelleSeg) { j ->
                    val (sx0, sy) = superellipse((j.toFloat() / nacelleSeg) * twoPi, rx, ry, 4.0f)
                    val sx = if (sy > 0f) sx0 * 0.86f else sx0
                    Vec3(0.68f + sx, NACELLE_HINGE_Y + sy, z)
                }
            }
            addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 7f, mirrorX = mirror)
        }

        // 8. Twin compact front Bussard collector domes
        for (sxSign in listOf(1f, -1f)) {
            addEllipsoid(0.68f * sxSign, NACELLE_HINGE_Y, -0.43f, 0.086f, 0.068f, 0.125f, 14, 8, 8f)
        }

        // 9. Twin aft warp plasma exhaust vents (8 mm clear of aft cap at z = -1.36)
        for (sxSign in listOf(1f, -1f)) {
            val cx = 0.68f * sxSign
            val cy = NACELLE_HINGE_Y
            val cz = -1.368f
            val ci = addVert(Vec3(cx, cy, cz - 0.006f), Vec3(0f, 0f, -1f), 9f)
            val rv = IntArray(20) { j ->
                val (sx, sy) = superellipse((j / 20f) * twoPi, 0.056f, 0.040f, 3.2f)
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
            // Twin main warp nacelle plasma ribbons (shifted rigidly with nacelles via uNacelleAngle)
            TrailSpec(Vec3(0.68f, NACELLE_HINGE_Y, -1.368f), 0.058f, 1.55f, 4.0f, 0.54f, 14.0f, 0f),
            TrailSpec(Vec3(-0.68f, NACELLE_HINGE_Y, -1.368f), 0.058f, 1.55f, 4.0f, 0.54f, 14.0f, 0f),
            // Twin razor-thin outer slipstream wisps
            TrailSpec(Vec3(0.765f, NACELLE_HINGE_Y, -1.18f), 0.022f, 1.30f, 3.2f, 0.66f, 20.0f, 1f),
            TrailSpec(Vec3(-0.765f, NACELLE_HINGE_Y, -1.18f), 0.022f, 1.30f, 3.2f, 0.66f, 20.0f, 1f),
            // Twin fiery aft saucer shoulder impulse thruster plumes (fixed to saucer!)
            TrailSpec(Vec3(0.328f, 0.228f, -0.348f), 0.048f, 1.10f, 0.88f, 2.15f, 14.0f, 2f),
            TrailSpec(Vec3(-0.328f, 0.228f, -0.348f), 0.048f, 1.10f, 0.88f, 2.15f, 14.0f, 2f)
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
            Triple(Vec3(0.688f, 0.228f, 0.40f), 0.110f, 0f),
            Triple(Vec3(-0.688f, 0.228f, 0.40f), 0.110f, 1f),
            Triple(Vec3(0f, 0.390f, 0.44f), 0.105f, 2f),
            Triple(Vec3(0f, -0.205f, -0.18f), 0.105f, 2f),
            Triple(Vec3(0.68f, NACELLE_HINGE_Y, -1.375f), 0.185f, 3f),
            Triple(Vec3(-0.68f, NACELLE_HINGE_Y, -1.375f), 0.185f, 3f)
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
