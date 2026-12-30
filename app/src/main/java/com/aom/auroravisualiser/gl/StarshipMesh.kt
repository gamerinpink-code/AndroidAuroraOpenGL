package com.aom.auroravisualiser.gl

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import kotlin.math.*

class StarshipMesh {

    data class ShipSpec(
        val id: Int,
        val name: String,
        val registry: String,
        val shipClass: String,
        val camDist: Float
    )

    companion object {
        const val SHIP_VOYAGER = 0
        const val SHIP_ENTERPRISE_TOS = 1
        const val SHIP_ENTERPRISE_D = 2
        const val SHIP_DISCOVERY = 3
        const val SHIP_ENTERPRISE_NX01 = 4

        val FLEET = arrayOf(
            ShipSpec(SHIP_VOYAGER, "U.S.S. Voyager", "NCC-74656", "Intrepid-class", 5.05f),
            ShipSpec(SHIP_ENTERPRISE_TOS, "U.S.S. Enterprise", "NCC-1701", "Constitution-class", 5.38f),
            ShipSpec(SHIP_ENTERPRISE_D, "U.S.S. Enterprise-D", "NCC-1701-D", "Galaxy-class", 5.65f),
            ShipSpec(SHIP_DISCOVERY, "U.S.S. Discovery", "NCC-1031", "Crossfield-class", 6.08f),
            ShipSpec(SHIP_ENTERPRISE_NX01, "Enterprise NX-01", "NX-01", "NX-class", 5.35f)
        )
        const val SHIP_COUNT = 5

        const val NACELLE_HINGE_X = 0.23f
        const val NACELLE_HINGE_Y = -0.02f
        const val NACELLE_ATTACH_X = 0.66f

        private const val HULL_FLOATS = 7
        private const val HULL_STRIDE = HULL_FLOATS * 4

        private const val TRAIL_FLOATS = 11
        private const val TRAIL_STRIDE = TRAIL_FLOATS * 4
        private const val TRAIL_SEGMENTS = 12

        private const val BEACON_FLOATS = 7
        private const val BEACON_STRIDE = BEACON_FLOATS * 4
    }

    private data class Vec3(val x: Float, val y: Float, val z: Float)

    private data class TrailSpec(
        val anchor: Vec3,
        val baseWidth: Float,
        val spreadScale: Float,
        val baseLen: Float,
        val fadeRate: Float,
        val surgeSpeed: Float,
        val type: Float
    )

    private class ShipBuffers {
        var hullVbo = 0
        var hullIbo = 0
        var hullIndexCount = 0

        var trailVbo = 0
        var trailIbo = 0
        var trailIndexCount = 0

        var beaconVbo = 0
        var beaconIbo = 0
        var beaconIndexCount = 0
    }

    private val ships = Array(SHIP_COUNT) { ShipBuffers() }

    private class GeometryBuilder {
        val verts = ArrayList<Float>(6000 * HULL_FLOATS)
        val inds = ArrayList<Short>(10000 * 3)
        private val pi = PI.toFloat()
        val twoPi = pi * 2f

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
            for (i in 0..segLat) {
                val phi = -pi * 0.5f + (i.toFloat() / segLat) * pi
                val sp = sin(phi)
                val cp = max(cos(phi), 0f)
                val yOff = abs(sp).pow(yPow) * (if (sp >= 0f) ry else -ry)
                for (j in 0 until segLon) {
                    val th = (j.toFloat() / segLon) * twoPi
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

        fun addRingLoft(
            rings: List<List<Vec3>>,
            partId: Float,
            flipWinding: Boolean = true
        ) {
            val rCount = rings.size
            val mCount = rings[0].size
            val vnx = Array(rCount) { FloatArray(mCount) }
            val vny = Array(rCount) { FloatArray(mCount) }
            val vnz = Array(rCount) { FloatArray(mCount) }

            for (r in 0 until rCount) {
                val rn = (r + 1) % rCount
                for (j in 0 until mCount) {
                    val jn = (j + 1) % mCount
                    val a = rings[r][j]
                    val b = rings[r][jn]
                    val c = rings[rn][jn]
                    val d = rings[rn][j]
                    val fn1: Vec3
                    val fn2: Vec3
                    if (!flipWinding) {
                        fn1 = cross(sub(b, a), sub(c, a))
                        fn2 = cross(sub(c, a), sub(d, a))
                    } else {
                        fn1 = cross(sub(d, a), sub(c, a))
                        fn2 = cross(sub(c, a), sub(b, a))
                    }
                    vnx[r][j] += fn1.x + fn2.x; vny[r][j] += fn1.y + fn2.y; vnz[r][j] += fn1.z + fn2.z
                    vnx[r][jn] += fn1.x; vny[r][jn] += fn1.y; vnz[r][jn] += fn1.z
                    vnx[rn][jn] += fn1.x + fn2.x; vny[rn][jn] += fn1.y + fn2.y; vnz[rn][jn] += fn1.z + fn2.z
                    vnx[rn][j] += fn2.x; vny[rn][j] += fn2.y; vnz[rn][j] += fn2.z
                }
            }

            val base = verts.size / HULL_FLOATS
            for (r in 0 until rCount) {
                for (j in 0 until mCount) {
                    addVert(rings[r][j], Vec3(vnx[r][j], vny[r][j], vnz[r][j]), partId)
                }
            }

            for (r in 0 until rCount) {
                val rn = (r + 1) % rCount
                for (j in 0 until mCount) {
                    val jn = (j + 1) % mCount
                    val a = base + r * mCount + j
                    val b = base + r * mCount + jn
                    val c = base + rn * mCount + jn
                    val d = base + rn * mCount + j
                    if (!flipWinding) addQuad(a, b, c, d) else addQuad(a, d, c, b)
                }
            }
        }

        fun addDeflectorDish(
            cx: Float, cy: Float, baseZ: Float,
            rx: Float, ry: Float,
            depthScale: Float,
            partId: Float
        ) {
            val ringsN = 6
            val seg = 28
            val center = addVert(Vec3(cx, cy, baseZ + depthScale * 0.65f), Vec3(0f, 0f, 1f), partId)
            val grid = Array(ringsN) { rIdx ->
                val rf = (rIdx + 1f) / ringsN
                val zDish = baseZ + if (rf < 0.85f) {
                    depthScale * (rf - 0.55f) * (rf - 0.55f)
                } else {
                    depthScale * 0.82f * (1f - (rf - 0.85f) * 2.5f)
                }
                IntArray(seg) { j ->
                    val a = (j.toFloat() / seg) * twoPi
                    val ca = cos(a)
                    val sa = sin(a)
                    addVert(
                        Vec3(cx + ca * rx * rf, cy + sa * ry * rf, zDish),
                        Vec3(ca * rf * 0.25f, sa * rf * 0.25f, 1f),
                        partId
                    )
                }
            }
            for (j in 0 until seg) {
                val jn = (j + 1) % seg
                addTri(center, grid[0][j], grid[0][jn])
            }
            for (r in 0 until ringsN - 1) {
                for (j in 0 until seg) {
                    val jn = (j + 1) % seg
                    addQuad(grid[r][j], grid[r + 1][j], grid[r + 1][jn], grid[r][jn])
                }
            }
        }
    }

    fun init() {
        buildVoyager(ships[SHIP_VOYAGER])
        buildEnterpriseTos(ships[SHIP_ENTERPRISE_TOS])
        buildEnterpriseD(ships[SHIP_ENTERPRISE_D])
        buildDiscovery(ships[SHIP_DISCOVERY])
        buildEnterpriseNX01(ships[SHIP_ENTERPRISE_NX01])
    }

    fun drawHull(shipIndex: Int) {
        val sb = ships[shipIndex.coerceIn(0, SHIP_COUNT - 1)]
        if (sb.hullVbo == 0 || sb.hullIbo == 0 || sb.hullIndexCount == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sb.hullVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sb.hullIbo)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, HULL_STRIDE, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, HULL_STRIDE, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 1, GLES30.GL_FLOAT, false, HULL_STRIDE, 6 * 4)

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, sb.hullIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    fun drawTrails(shipIndex: Int) {
        val sb = ships[shipIndex.coerceIn(0, SHIP_COUNT - 1)]
        if (sb.trailVbo == 0 || sb.trailIbo == 0 || sb.trailIndexCount == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sb.trailVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sb.trailIbo)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, TRAIL_STRIDE, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 4, GLES30.GL_FLOAT, false, TRAIL_STRIDE, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 4, GLES30.GL_FLOAT, false, TRAIL_STRIDE, 7 * 4)

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, sb.trailIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    fun drawBeacons(shipIndex: Int) {
        val sb = ships[shipIndex.coerceIn(0, SHIP_COUNT - 1)]
        if (sb.beaconVbo == 0 || sb.beaconIbo == 0 || sb.beaconIndexCount == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sb.beaconVbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sb.beaconIbo)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, BEACON_STRIDE, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, BEACON_STRIDE, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, BEACON_STRIDE, 5 * 4)

        GLES30.glDrawElements(GLES30.GL_TRIANGLES, sb.beaconIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)

        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
        GLES30.glDisableVertexAttribArray(2)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun uploadHull(sb: ShipBuffers, g: GeometryBuilder) {
        sb.hullIndexCount = g.inds.size
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        sb.hullVbo = ids[0]
        sb.hullIbo = ids[1]

        val vBuf: FloatBuffer = ByteBuffer.allocateDirect(g.verts.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
            .put(g.verts.toFloatArray()).apply { position(0) }
        val iBuf: ShortBuffer = ByteBuffer.allocateDirect(g.inds.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
            .put(g.inds.toShortArray()).apply { position(0) }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sb.hullVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, g.verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sb.hullIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, g.inds.size * 2, iBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun uploadTrails(sb: ShipBuffers, specs: List<TrailSpec>) {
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
        sb.trailIndexCount = inds.size
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        sb.trailVbo = ids[0]
        sb.trailIbo = ids[1]

        val vBuf = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
            .put(verts.toFloatArray()).apply { position(0) }
        val iBuf = ByteBuffer.allocateDirect(inds.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
            .put(inds.toShortArray()).apply { position(0) }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sb.trailVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sb.trailIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, inds.size * 2, iBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun uploadBeacons(sb: ShipBuffers, specs: List<Triple<Vec3, Float, Float>>) {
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
        sb.beaconIndexCount = inds.size
        val ids = IntArray(2)
        GLES30.glGenBuffers(2, ids, 0)
        sb.beaconVbo = ids[0]
        sb.beaconIbo = ids[1]

        val vBuf = ByteBuffer.allocateDirect(verts.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
            .put(verts.toFloatArray()).apply { position(0) }
        val iBuf = ByteBuffer.allocateDirect(inds.size * 2)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
            .put(inds.toShortArray()).apply { position(0) }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, sb.beaconVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sb.beaconIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, inds.size * 2, iBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
    }

    private fun buildVoyager(sb: ShipBuffers) {
        val g = GeometryBuilder()
        val pi = PI.toFloat()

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
                val (sx, sy0) = g.superellipse((j.toFloat() / saucerSeg) * g.twoPi, hw, 1f, 2.30f)
                val y = cy + if (sy0 >= 0f) sy0 * hTop else sy0 * hBot
                Vec3(sx, y, z)
            }
        }
        g.addLoft(saucerRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 0f)

        val deckRings = List(18) { k ->
            val u = k / 17f
            val z = -0.32f + u * 1.18f
            val tEnv = max(0f, sin(u * pi))
            val hw = 0.068f + 0.215f * tEnv.pow(0.72f) * (1f - 0.16f * u)
            val hh = 0.020f + 0.048f * tEnv.pow(0.65f)
            val cy = 0.292f - 0.026f * (1f - u).pow(1.6f) + 0.015f * sin(u * pi)
            List(24) { j ->
                val (sx, sy0) = g.superellipse((j / 24f) * g.twoPi, hw, hh, 2.6f)
                Vec3(sx, cy + if (sy0 >= 0f) sy0 else sy0 * 0.65f, z)
            }
        }
        g.addLoft(deckRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 1f)
        g.addEllipsoid(0f, 0.348f, 0.44f, 0.095f, 0.036f, 0.155f, 20, 10, 1f, yPow = 0.90f)

        val impulseSlices = listOf(
            floatArrayOf(-0.345f, 0.118f, 0.030f, 0.328f, 0.228f),
            floatArrayOf(-0.220f, 0.132f, 0.036f, 0.345f, 0.236f),
            floatArrayOf(-0.080f, 0.112f, 0.028f, 0.352f, 0.230f)
        )
        for (mirror in listOf(false, true)) {
            val rings = impulseSlices.map { s ->
                List(16) { j ->
                    val (px, py) = g.superellipse((j / 16f) * g.twoPi, s[1], s[2], 3.6f)
                    Vec3(s[3] + px, s[4] + py, s[0])
                }
            }
            g.addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 2f, mirrorX = mirror)
        }

        val spineRings = List(16) { k ->
            val u = k / 15f
            val z = -0.82f + u * 1.30f
            val hw = 0.090f + 0.185f * sin((u * 0.90f + 0.10f).coerceAtMost(1f) * pi * 0.72f).pow(0.78f)
            val yTop = 0.082f + 0.195f * u.pow(0.70f)
            val yBot = -0.095f + 0.045f * u.pow(0.85f)
            val cy = 0.5f * (yTop + yBot)
            val hh = max(0.042f, 0.5f * (yTop - yBot))
            List(22) { j ->
                val (sx, sy) = g.superellipse((j / 22f) * g.twoPi, hw, hh, 2.5f)
                Vec3(sx, cy + sy, z)
            }
        }
        g.addLoft(spineRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 3f)

        val engRings = List(16) { k ->
            val u = k / 15f
            val z = -1.08f + u * 1.56f
            val rx = if (u < 0.70f) 0.130f + 0.185f * (u / 0.70f).pow(0.62f)
                     else 0.315f * (1f - 0.32f * ((u - 0.70f) / 0.30f).pow(1.35f))
            var yBot = -0.015f - 0.195f * sin((u * 1.03f).coerceAtMost(1f) * pi * 0.76f).pow(0.70f)
            if (u > 0.78f) yBot += 0.024f * ((u - 0.78f) / 0.22f)
            val yTop = 0.085f + 0.055f * u.pow(0.55f)
            val cy = 0.5f * (yTop + yBot)
            val hh = max(0.036f, 0.5f * (yTop - yBot))
            List(22) { j ->
                val (sx0, sy0) = g.superellipse((j / 22f) * g.twoPi, rx, hh, 2.65f)
                val sx = if (sy0 < 0f) sx0 * (1f - 0.15f * (-sy0 / hh)) else sx0
                Vec3(sx, cy + sy0, z)
            }
        }
        g.addLoft(engRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 4f)

        g.addDeflectorDish(0f, -0.050f, 0.486f, 0.172f, 0.102f, 0.024f, 5f)

        val pRoot = Vec3(0.14f, NACELLE_HINGE_Y, -0.54f)
        val pTip = Vec3(NACELLE_ATTACH_X, NACELLE_HINGE_Y, -0.78f)
        val ax = g.norm(g.sub(pTip, pRoot))
        val ay = g.norm(g.cross(Vec3(0f, 0f, 1f), ax))
        val az = g.norm(g.cross(ax, ay))
        for (mirror in listOf(false, true)) {
            val rings = List(8) { k ->
                val t = k / 7f
                val center = g.add(g.mul(pRoot, 1f - t), g.mul(pTip, t))
                val chord = 0.215f * (1f - t) + 0.145f * t
                val thick = 0.032f * (1f - t) + 0.023f * t
                List(16) { j ->
                    val (syL, szL) = g.superellipse((j / 16f) * g.twoPi, thick, chord, 2.8f)
                    g.add(g.add(center, g.mul(ay, syL)), g.mul(az, szL))
                }
            }
            g.addLoft(rings, g.mul(ax, -1f), ax, 6f, mirrorX = mirror)
        }

        for (mirror in listOf(false, true)) {
            val rings = List(12) { k ->
                val t = k / 11f
                val z = -1.36f + t * 0.94f
                var taperX = 0.70f + 0.30f * t.pow(0.50f)
                var taperY = 0.66f + 0.34f * t.pow(0.56f)
                if (t < 0.09f) {
                    val u = t / 0.09f
                    taperX *= 0.85f + 0.15f * u
                    taperY *= 0.82f + 0.18f * u
                }
                List(18) { j ->
                    val (sx0, sy) = g.superellipse((j / 18f) * g.twoPi, 0.092f * taperX, 0.072f * taperY, 4.0f)
                    val sx = if (sy > 0f) sx0 * 0.86f else sx0
                    Vec3(0.68f + sx, NACELLE_HINGE_Y + sy, z)
                }
            }
            g.addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 7f, mirrorX = mirror)
        }

        for (sxSign in listOf(1f, -1f)) {
            g.addEllipsoid(0.68f * sxSign, NACELLE_HINGE_Y, -0.43f, 0.086f, 0.068f, 0.125f, 14, 8, 8f)
        }

        for (sxSign in listOf(1f, -1f)) {
            val cx = 0.68f * sxSign
            val cy = NACELLE_HINGE_Y
            val cz = -1.368f
            val ci = g.addVert(Vec3(cx, cy, cz - 0.006f), Vec3(0f, 0f, -1f), 9f)
            val rv = IntArray(20) { j ->
                val (sx, sy) = g.superellipse((j / 20f) * g.twoPi, 0.056f, 0.040f, 3.2f)
                g.addVert(Vec3(cx + sx, cy + sy, cz), Vec3(0f, 0f, -1f), 9f)
            }
            for (j in 0 until 20) g.addTri(ci, rv[(j + 1) % 20], rv[j])
        }

        uploadHull(sb, g)
        uploadTrails(
            sb, listOf(
                TrailSpec(Vec3(0.68f, NACELLE_HINGE_Y, -1.368f), 0.058f, 1.55f, 4.0f, 0.54f, 14.0f, 0f),
                TrailSpec(Vec3(-0.68f, NACELLE_HINGE_Y, -1.368f), 0.058f, 1.55f, 4.0f, 0.54f, 14.0f, 0f),
                TrailSpec(Vec3(0.765f, NACELLE_HINGE_Y, -1.18f), 0.022f, 1.30f, 3.2f, 0.66f, 20.0f, 1f),
                TrailSpec(Vec3(-0.765f, NACELLE_HINGE_Y, -1.18f), 0.022f, 1.30f, 3.2f, 0.66f, 20.0f, 1f),
                TrailSpec(Vec3(0.328f, 0.228f, -0.348f), 0.048f, 1.10f, 0.88f, 2.15f, 14.0f, 2f),
                TrailSpec(Vec3(-0.328f, 0.228f, -0.348f), 0.048f, 1.10f, 0.88f, 2.15f, 14.0f, 2f)
            )
        )
        uploadBeacons(
            sb, listOf(
                Triple(Vec3(0.688f, 0.228f, 0.40f), 0.110f, 0f),
                Triple(Vec3(-0.688f, 0.228f, 0.40f), 0.110f, 1f),
                Triple(Vec3(0f, 0.390f, 0.44f), 0.105f, 2f),
                Triple(Vec3(0f, -0.205f, -0.18f), 0.105f, 2f),
                Triple(Vec3(0.68f, NACELLE_HINGE_Y, -1.375f), 0.185f, 3f),
                Triple(Vec3(-0.68f, NACELLE_HINGE_Y, -1.375f), 0.185f, 3f)
            )
        )
    }

    private fun buildEnterpriseTos(sb: ShipBuffers) {
        val g = GeometryBuilder()
        val pi = PI.toFloat()
        val sauCz = 0.58f
        val sauCy = 0.30f
        val sauR = 0.72f

        val saucerSteps = 18
        val saucerSeg = 36
        val saucerRings = List(saucerSteps) { k ->
            val u = k.toFloat() / (saucerSteps - 1)
            val zOff = -sauR + u * (sauR * 2f)
            val z = sauCz + zOff
            val hw = max(0.030f, sqrt(max(0f, sauR * sauR - zOff * zOff)))
            val thEnv = max(0f, sin(u * pi))
            val hTop = 0.016f + 0.056f * thEnv.pow(0.76f)
            val hBot = 0.014f + 0.044f * thEnv.pow(0.80f)
            List(saucerSeg) { j ->
                val (sx, sy0) = g.superellipse((j.toFloat() / saucerSeg) * g.twoPi, hw, 1f, 2.15f)
                val y = sauCy + if (sy0 >= 0f) sy0 * hTop else sy0 * hBot
                Vec3(sx, y, z)
            }
        }
        g.addLoft(saucerRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 0f)

        g.addEllipsoid(0f, 0.355f, sauCz, 0.215f, 0.032f, 0.215f, 24, 8, 1f, yPow = 0.72f)
        g.addEllipsoid(0f, 0.388f, sauCz, 0.112f, 0.038f, 0.112f, 22, 10, 1f, yPow = 0.85f)
        g.addEllipsoid(0f, 0.242f, sauCz, 0.155f, 0.048f, 0.155f, 22, 8, 1f, yPow = 0.90f)

        val impRings = listOf(-0.185f, -0.06f, 0.12f).map { z ->
            val hw = if (z < -0.10f) 0.175f else 0.195f
            val hh = if (z < -0.10f) 0.026f else 0.034f
            List(18) { j ->
                val (px, py) = g.superellipse((j / 18f) * g.twoPi, hw, hh, 3.8f)
                Vec3(px, sauCy + 0.008f + py, z)
            }
        }
        g.addLoft(impRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 2f)

        val neckRings = List(10) { k ->
            val t = k / 9f
            val cy = -0.04f + t * 0.31f
            val zCenter = 0.14f + t * 0.19f
            val halfZ = 0.19f * (1f - t) + 0.15f * t
            val halfX = 0.056f * (1f - t) + 0.048f * t
            List(18) { j ->
                val (sx, sz) = g.superellipse((j / 18f) * g.twoPi, halfX, halfZ, 2.7f)
                Vec3(sx, cy, zCenter - sz)
            }
        }
        g.addLoft(neckRings, Vec3(0f, -1f, 0f), Vec3(0f, 1f, 0f), 3f)

        val engRings = List(16) { k ->
            val u = k / 15f
            val z = -0.96f + u * 1.32f
            val r = if (u < 0.56f) {
                val s = u / 0.56f
                0.108f + 0.088f * s.pow(0.72f)
            } else {
                0.196f * (1f - 0.03f * ((u - 0.56f) / 0.44f))
            }
            val cy = -0.14f + (1f - u).pow(1.45f) * 0.036f
            List(24) { j ->
                val a = (j / 24f) * g.twoPi
                Vec3(cos(a) * r, cy + sin(a) * r, z)
            }
        }
        g.addLoft(engRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 4f)

        g.addDeflectorDish(0f, -0.14f, 0.352f, 0.188f, 0.188f, 0.045f, 5f)

        val spikeRings = List(6) { k ->
            val t = k / 5f
            val z = 0.365f + t * 0.22f
            val r = 0.036f * (1f - t) + 0.006f * t
            List(12) { j ->
                val a = (j / 12f) * g.twoPi
                Vec3(cos(a) * r, -0.14f + sin(a) * r, z)
            }
        }
        g.addLoft(spikeRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 10f)

        val pRoot = Vec3(0.11f, -0.04f, -0.34f)
        val pTip = Vec3(0.62f, 0.38f, -0.44f)
        val ax = g.norm(g.sub(pTip, pRoot))
        val ay = g.norm(g.cross(Vec3(0f, 0f, 1f), ax))
        val az = g.norm(g.cross(ax, ay))
        for (mirror in listOf(false, true)) {
            val rings = List(8) { k ->
                val t = k / 7f
                val center = g.add(g.mul(pRoot, 1f - t), g.mul(pTip, t))
                val chord = 0.185f * (1f - t) + 0.130f * t
                val thick = 0.024f * (1f - t) + 0.019f * t
                List(14) { j ->
                    val (syL, szL) = g.superellipse((j / 14f) * g.twoPi, thick, chord, 2.8f)
                    g.add(g.add(center, g.mul(ay, syL)), g.mul(az, szL))
                }
            }
            g.addLoft(rings, g.mul(ax, -1f), ax, 6f, mirrorX = mirror)
        }

        for (mirror in listOf(false, true)) {
            val rings = List(14) { k ->
                val t = k / 13f
                val z = -1.36f + t * 1.44f
                val r = 0.098f * (0.94f + 0.06f * sin(t * pi))
                List(22) { j ->
                    val a = (j / 22f) * g.twoPi
                    Vec3(0.62f + cos(a) * r, 0.40f + sin(a) * r, z)
                }
            }
            g.addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 7f, mirrorX = mirror)
        }

        for (sxSign in listOf(1f, -1f)) {
            g.addEllipsoid(0.62f * sxSign, 0.40f, 0.08f, 0.098f, 0.098f, 0.118f, 18, 10, 8f)
        }

        for (sxSign in listOf(1f, -1f)) {
            g.addEllipsoid(0.62f * sxSign, 0.40f, -1.365f, 0.088f, 0.088f, 0.072f, 16, 8, 9f)
        }

        uploadHull(sb, g)
        uploadTrails(
            sb, listOf(
                TrailSpec(Vec3(0.62f, 0.40f, -1.435f), 0.056f, 1.50f, 4.1f, 0.54f, 13.5f, 0f),
                TrailSpec(Vec3(-0.62f, 0.40f, -1.435f), 0.056f, 1.50f, 4.1f, 0.54f, 13.5f, 0f),
                TrailSpec(Vec3(0.71f, 0.40f, -1.24f), 0.020f, 1.25f, 3.0f, 0.68f, 19.0f, 1f),
                TrailSpec(Vec3(-0.71f, 0.40f, -1.24f), 0.020f, 1.25f, 3.0f, 0.68f, 19.0f, 1f),
                TrailSpec(Vec3(0.115f, sauCy + 0.008f, -0.19f), 0.045f, 1.05f, 0.84f, 2.25f, 14.0f, 2f),
                TrailSpec(Vec3(-0.115f, sauCy + 0.008f, -0.19f), 0.045f, 1.05f, 0.84f, 2.25f, 14.0f, 2f)
            )
        )
        uploadBeacons(
            sb, listOf(
                Triple(Vec3(sauR + 0.008f, sauCy, sauCz), 0.110f, 0f),
                Triple(Vec3(-(sauR + 0.008f), sauCy, sauCz), 0.110f, 1f),
                Triple(Vec3(0f, 0.435f, sauCz), 0.105f, 2f),
                Triple(Vec3(0f, 0.186f, sauCz), 0.100f, 2f),
                Triple(Vec3(0.62f, 0.40f, -1.442f), 0.185f, 3f),
                Triple(Vec3(-0.62f, 0.40f, -1.442f), 0.185f, 3f)
            )
        )
    }

    private fun buildEnterpriseD(sb: ShipBuffers) {
        val g = GeometryBuilder()
        val pi = PI.toFloat()
        val sauCz = 0.58f
        val sauCy = 0.28f
        val sauRx = 0.98f
        val sauRz = 0.68f

        val saucerSteps = 22
        val saucerSeg = 38
        val saucerRings = List(saucerSteps) { k ->
            val u = k.toFloat() / (saucerSteps - 1)
            val zOff = -sauRz + u * (sauRz * 2f)
            val z = sauCz + zOff
            val tZ = (zOff / sauRz).coerceIn(-1f, 1f)
            val hw = max(0.036f, sauRx * sqrt(max(0f, 1f - tZ * tZ)))
            val thEnv = max(0f, sin(u * pi))
            val hTop = 0.015f + 0.082f * thEnv.pow(0.72f)
            val hBot = 0.013f + 0.062f * thEnv.pow(0.76f)
            val cy = sauCy + 0.010f * sin(u * pi)
            List(saucerSeg) { j ->
                val (sx, sy0) = g.superellipse((j.toFloat() / saucerSeg) * g.twoPi, hw, 1f, 2.25f)
                val y = cy + if (sy0 >= 0f) sy0 * hTop else sy0 * hBot
                Vec3(sx, y, z)
            }
        }
        g.addLoft(saucerRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 0f)

        val terraceRings = List(14) { k ->
            val u = k / 13f
            val z = 0.04f + u * 0.86f
            val env = max(0f, sin(u * pi))
            val hw = 0.145f + 0.180f * env.pow(0.68f)
            val hh = 0.022f + 0.038f * env.pow(0.65f)
            List(24) { j ->
                val (sx, sy0) = g.superellipse((j / 24f) * g.twoPi, hw, hh, 2.8f)
                Vec3(sx, 0.345f + if (sy0 >= 0f) sy0 else sy0 * 0.55f, z)
            }
        }
        g.addLoft(terraceRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 1f)
        g.addEllipsoid(0f, 0.392f, 0.54f, 0.125f, 0.038f, 0.175f, 20, 10, 1f, yPow = 0.85f)

        for (mirror in listOf(false, true)) {
            val rings = listOf(-0.085f, 0.02f, 0.14f).map { z ->
                List(16) { j ->
                    val (px, py) = g.superellipse((j / 16f) * g.twoPi, 0.155f, 0.028f, 3.8f)
                    Vec3(0.34f + px, sauCy - 0.005f + py, z)
                }
            }
            g.addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 2f, mirrorX = mirror)
        }

        val neckRings = List(12) { k ->
            val t = k / 11f
            val cy = 0.02f + t * 0.23f
            val zCenter = 0.06f + t * 0.18f
            val halfZ = 0.34f * (1f - t) + 0.24f * t
            val halfX = 0.165f * (1f - t) + 0.115f * t
            List(20) { j ->
                val (sx, sz) = g.superellipse((j / 20f) * g.twoPi, halfX, halfZ, 2.75f)
                Vec3(sx, cy, zCenter - sz)
            }
        }
        g.addLoft(neckRings, Vec3(0f, -1f, 0f), Vec3(0f, 1f, 0f), 3f)

        val engRings = List(18) { k ->
            val u = k / 17f
            val z = -1.04f + u * 1.48f
            val rx = if (u < 0.72f) {
                0.138f + 0.175f * (u / 0.72f).pow(0.65f)
            } else {
                0.313f * (1f - 0.18f * ((u - 0.72f) / 0.28f).pow(1.25f))
            }
            val yBot = -0.025f - 0.185f * sin((u * 0.96f + 0.04f).coerceAtMost(1f) * pi * 0.80f).pow(0.66f)
            val yTop = 0.055f + 0.055f * u.pow(0.65f)
            val cy = 0.5f * (yTop + yBot)
            val hh = max(0.036f, 0.5f * (yTop - yBot))
            List(24) { j ->
                val (sx0, sy0) = g.superellipse((j / 24f) * g.twoPi, rx, hh, 2.7f)
                val sx = if (sy0 < 0f) sx0 * (1f - 0.18f * (-sy0 / hh)) else sx0
                Vec3(sx, cy + sy0, z)
            }
        }
        g.addLoft(engRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 4f)

        g.addDeflectorDish(0f, -0.068f, 0.438f, 0.224f, 0.105f, 0.028f, 5f)

        val torpRings = List(2) { k ->
            val z = 0.34f + k * 0.09f
            List(12) { j ->
                val (sx, sy) = g.superellipse((j / 12f) * g.twoPi, 0.058f, 0.020f, 3.6f)
                Vec3(sx, 0.115f + sy, z)
            }
        }
        g.addLoft(torpRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 10f)

        for (mirror in listOf(false, true)) {
            val rings = List(10) { k ->
                val t = k / 9f
                val px = 0.18f + t * 0.68f
                val py = -0.04f + 0.22f * sin(t * pi * 0.5f).pow(1.18f)
                val pz = -0.34f - t * 0.24f
                val chord = 0.285f * (1f - t) + 0.185f * t
                val thick = 0.032f * (1f - t) + 0.024f * t
                List(16) { j ->
                    val (syL, szL) = g.superellipse((j / 16f) * g.twoPi, thick, chord, 2.9f)
                    Vec3(px, py + syL, pz + szL)
                }
            }
            g.addLoft(rings, Vec3(-1f, 0f, 0f), Vec3(1f, 0f, 0f), 6f, mirrorX = mirror)
        }

        for (mirror in listOf(false, true)) {
            val rings = List(12) { k ->
                val t = k / 11f
                val z = -1.24f + t * 1.14f
                var tx = 0.78f + 0.22f * t.pow(0.55f)
                var ty = 0.76f + 0.24f * t.pow(0.58f)
                if (t < 0.09f) {
                    val u = t / 0.09f
                    tx *= 0.86f + 0.14f * u
                    ty *= 0.84f + 0.16f * u
                }
                List(20) { j ->
                    val (sx0, sy) = g.superellipse((j / 20f) * g.twoPi, 0.125f * tx, 0.070f * ty, 3.8f)
                    val sx = if (sy > 0f) sx0 * 0.90f else sx0
                    Vec3(0.86f + sx, 0.18f + sy, z)
                }
            }
            g.addLoft(rings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 7f, mirrorX = mirror)
        }

        for (sxSign in listOf(1f, -1f)) {
            g.addEllipsoid(0.86f * sxSign, 0.18f, -0.11f, 0.118f, 0.068f, 0.142f, 18, 10, 8f)
        }

        for (sxSign in listOf(1f, -1f)) {
            val cx = 0.86f * sxSign
            val cy = 0.18f
            val cz = -1.248f
            val ci = g.addVert(Vec3(cx, cy, cz - 0.007f), Vec3(0f, 0f, -1f), 9f)
            val rv = IntArray(20) { j ->
                val (sx, sy) = g.superellipse((j / 20f) * g.twoPi, 0.082f, 0.044f, 3.6f)
                g.addVert(Vec3(cx + sx, cy + sy, cz), Vec3(0f, 0f, -1f), 9f)
            }
            for (j in 0 until 20) g.addTri(ci, rv[(j + 1) % 20], rv[j])
        }

        uploadHull(sb, g)
        uploadTrails(
            sb, listOf(
                TrailSpec(Vec3(0.86f, 0.18f, -1.248f), 0.072f, 1.62f, 4.2f, 0.52f, 14.5f, 0f),
                TrailSpec(Vec3(-0.86f, 0.18f, -1.248f), 0.072f, 1.62f, 4.2f, 0.52f, 14.5f, 0f),
                TrailSpec(Vec3(0.975f, 0.18f, -1.04f), 0.025f, 1.35f, 3.3f, 0.64f, 20.5f, 1f),
                TrailSpec(Vec3(-0.975f, 0.18f, -1.04f), 0.025f, 1.35f, 3.3f, 0.64f, 20.5f, 1f),
                TrailSpec(Vec3(0.34f, sauCy - 0.005f, -0.092f), 0.056f, 1.15f, 0.90f, 2.10f, 14.0f, 2f),
                TrailSpec(Vec3(-0.34f, sauCy - 0.005f, -0.092f), 0.056f, 1.15f, 0.90f, 2.10f, 14.0f, 2f)
            )
        )
        uploadBeacons(
            sb, listOf(
                Triple(Vec3(sauRx + 0.008f, sauCy, sauCz), 0.118f, 0f),
                Triple(Vec3(-(sauRx + 0.008f), sauCy, sauCz), 0.118f, 1f),
                Triple(Vec3(0f, 0.435f, sauCz), 0.112f, 2f),
                Triple(Vec3(0f, -0.218f, -0.10f), 0.108f, 2f),
                Triple(Vec3(0.86f, 0.18f, -1.258f), 0.210f, 3f),
                Triple(Vec3(-0.86f, 0.18f, -1.258f), 0.210f, 3f)
            )
        )
    }

    private fun buildDiscovery(sb: ShipBuffers) {
        val g = GeometryBuilder()
        val pi = PI.toFloat()
        val sauCz = 0.86f
        val sauCy = 0.25f

        // 1. Outer saucer ring (partId = 0f, r = 0.58..0.82)
        val outerProfile = listOf(
            0.820f to -0.012f,
            0.820f to  0.012f,
            0.808f to  0.020f,
            0.730f to  0.044f,
            0.640f to  0.068f,
            0.592f to  0.056f,
            0.580f to  0.042f,
            0.580f to -0.036f,
            0.592f to -0.048f,
            0.640f to -0.056f,
            0.730f to -0.036f,
            0.808f to -0.019f
        )
        val outerSeg = 48
        val outerRings = List(outerSeg) { k ->
            val th = (k.toFloat() / outerSeg) * g.twoPi
            val st = sin(th)
            val ct = cos(th)
            outerProfile.map { (r, yOff) -> Vec3(r * st, sauCy + yOff, sauCz + r * ct) }
        }
        g.addRingLoft(outerRings, 0f, flipWinding = true)

        // 2. Inner spinning spore-drive concentric ring (partId = 10f, r = 0.27..0.43)
        // Leaves true see-through negative-space gap r = 0.43..0.58 and trench r = 0.225..0.27
        val innerProfile = listOf(
            0.430f to -0.016f,
            0.430f to  0.016f,
            0.418f to  0.036f,
            0.375f to  0.056f,
            0.320f to  0.058f,
            0.282f to  0.044f,
            0.270f to  0.028f,
            0.270f to -0.024f,
            0.282f to -0.038f,
            0.320f to -0.048f,
            0.375f to -0.046f,
            0.418f to -0.032f
        )
        val innerSeg = 44
        val innerRings = List(innerSeg) { k ->
            val th = (k.toFloat() / innerSeg) * g.twoPi
            val st = sin(th)
            val ct = cos(th)
            innerProfile.map { (r, yOff) -> Vec3(r * st, sauCy + yOff, sauCz + r * ct) }
        }
        g.addRingLoft(innerRings, 10f, flipWinding = true)

        // 3. Central bridge hub & command island (partId = 1f)
        g.addEllipsoid(0f, sauCy, sauCz, 0.225f, 0.076f, 0.225f, 26, 10, 1f, yPow = 0.72f)
        val bridgeRings = List(10) { k ->
            val u = k / 9f
            val z = 0.69f + u * 0.34f
            val env = max(0f, sin(u * pi))
            val hw = 0.068f + 0.095f * env.pow(0.72f)
            val hh = 0.018f + 0.032f * env.pow(0.68f)
            List(18) { j ->
                val (sx, sy0) = g.superellipse((j / 18f) * g.twoPi, hw, hh, 3.0f)
                Vec3(sx, 0.318f + if (sy0 >= 0f) sy0 else sy0 * 0.6f, z)
            }
        }
        g.addLoft(bridgeRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 1f)
        g.addEllipsoid(0f, 0.354f, 0.87f, 0.082f, 0.034f, 0.125f, 20, 10, 1f, yPow = 0.86f)

        // 4. Radial saucer cross-struts & sloping dorsal neck/spine (partId = 3f)
        val bowSpoke = listOf(sauCz + 0.19f, sauCz + 0.62f).map { z ->
            List(12) { j ->
                val (sx, sy) = g.superellipse((j / 12f) * g.twoPi, 0.046f, 0.028f, 3.2f)
                Vec3(sx, sauCy + sy, z)
            }
        }
        g.addLoft(bowSpoke, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 3f)

        val aftSpineSpecs = listOf(
            floatArrayOf(0.08f, 0.145f, 0.095f, 0.045f),
            floatArrayOf(0.42f, 0.205f, 0.092f, 0.045f),
            floatArrayOf(sauCz - 0.18f, 0.245f, 0.090f, 0.042f)
        )
        val aftSpine = aftSpineSpecs.map { s ->
            List(16) { j ->
                val (sx, sy) = g.superellipse((j / 16f) * g.twoPi, s[2], s[3], 3.0f)
                Vec3(sx, s[1] + sy, s[0])
            }
        }
        g.addLoft(aftSpine, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 3f)

        for (mirror in listOf(false, true)) {
            val sideSpoke = listOf(0.19f, 0.62f).map { x ->
                List(12) { j ->
                    val (syL, szL) = g.superellipse((j / 12f) * g.twoPi, 0.028f, 0.046f, 3.2f)
                    Vec3(x, sauCy + syL, sauCz + szL)
                }
            }
            g.addLoft(sideSpoke, Vec3(-1f, 0f, 0f), Vec3(1f, 0f, 0f), 3f, mirrorX = mirror)
        }

        // 5. Reverse-delta / arrowhead engineering hull (partId = 4f, tucked below saucer gap)
        val deltaRings = List(22) { k ->
            val u = k / 21f
            val z = -0.82f + u * 1.40f
            val hw = if (u <= 0.76f) {
                0.185f + 0.340f * (u / 0.76f)
            } else {
                val s = (u - 0.76f) / 0.24f
                0.525f - 0.330f * s.pow(1.25f)
            }
            val yTop = if (u <= 0.76f) {
                0.110f + 0.045f * (u / 0.76f)
            } else {
                0.155f + 0.005f * ((u - 0.76f) / 0.24f)
            }
            val yBot = if (u <= 0.76f) {
                -0.025f - 0.135f * (u / 0.76f).pow(0.82f)
            } else {
                val s = (u - 0.76f) / 0.24f
                -0.160f + 0.015f * s
            }
            val cy = 0.5f * (yTop + yBot)
            val hh = max(0.036f, 0.5f * (yTop - yBot))
            List(24) { j ->
                val (sx0, sy0) = g.superellipse((j / 24f) * g.twoPi, hw, hh, 3.4f)
                val sx = if (sy0 < 0f) sx0 * (1f - 0.16f * (-sy0 / hh)) else sx0
                Vec3(sx, cy + sy0, z)
            }
        }
        g.addLoft(deltaRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 4f)

        // 6. Forward navigation deflector dish (partId = 5f)
        g.addDeflectorDish(0f, -0.015f, 0.582f, 0.152f, 0.088f, 0.024f, 5f)

        // 7. Twin shoulder-mounted impulse banks (partId = 2f)
        for (mirror in listOf(false, true)) {
            val impRings = listOf(-0.20f, -0.06f, 0.14f).map { z ->
                List(16) { j ->
                    val (px, py) = g.superellipse((j / 16f) * g.twoPi, 0.108f, 0.028f, 3.8f)
                    Vec3(0.41f + px, 0.095f + py, z)
                }
            }
            g.addLoft(impRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 2f, mirrorX = mirror)
        }

        // 8. Twin swept flat angular nacelle pylons (partId = 6f)
        val pRoot = Vec3(0.28f, 0.055f, -0.26f)
        val pTip = Vec3(0.76f, 0.165f, -0.54f)
        val ax = g.norm(g.sub(pTip, pRoot))
        val ay = g.norm(g.cross(Vec3(0f, 0f, 1f), ax))
        val az = g.norm(g.cross(ax, ay))
        for (mirror in listOf(false, true)) {
            val rings = List(8) { k ->
                val t = k / 7f
                val center = g.add(g.mul(pRoot, 1f - t), g.mul(pTip, t))
                val chord = 0.240f * (1f - t) + 0.160f * t
                val thick = 0.026f * (1f - t) + 0.020f * t
                List(16) { j ->
                    val (syL, szL) = g.superellipse((j / 16f) * g.twoPi, thick, chord, 3.8f)
                    g.add(g.add(center, g.mul(ay, syL)), g.mul(az, szL))
                }
            }
            g.addLoft(rings, g.mul(ax, -1f), ax, 6f, mirrorX = mirror)
        }

        // 9. Twin long rectangular warp nacelles (partId = 7f)
        for (mirror in listOf(false, true)) {
            val nacRings = List(14) { k ->
                val t = k / 13f
                val z = -1.78f + t * 1.82f
                var tx = if (t < 0.35f) 0.72f + 0.28f * (t / 0.35f).pow(0.65f) else 1f
                var ty = if (t < 0.35f) 0.70f + 0.30f * (t / 0.35f).pow(0.68f) else 1f
                if (t < 0.06f) {
                    val u = t / 0.06f
                    tx *= 0.86f + 0.14f * u
                    ty *= 0.84f + 0.16f * u
                }
                List(20) { j ->
                    val (sx, sy) = g.superellipse((j / 20f) * g.twoPi, 0.076f * tx, 0.064f * ty, 4.6f)
                    Vec3(0.78f + sx, 0.165f + sy, z)
                }
            }
            g.addLoft(nacRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 7f, mirrorX = mirror)
        }

        // 10. Twin chiseled Bussard collectors (partId = 8f, cool blue in shader)
        for (sxSign in listOf(1f, -1f)) {
            g.addEllipsoid(0.78f * sxSign, 0.165f, 0.06f, 0.076f, 0.062f, 0.110f, 16, 10, 8f, yPow = 0.78f)
        }

        // 11. Twin rear nacelle warp exhaust nozzles (partId = 9f)
        for (sxSign in listOf(1f, -1f)) {
            val cx = 0.78f * sxSign
            val cy = 0.165f
            val cz = -1.788f
            val ci = g.addVert(Vec3(cx, cy, cz - 0.006f), Vec3(0f, 0f, -1f), 9f)
            val rv = IntArray(20) { j ->
                val (sx, sy) = g.superellipse((j / 20f) * g.twoPi, 0.050f, 0.040f, 4.0f)
                g.addVert(Vec3(cx + sx, cy + sy, cz), Vec3(0f, 0f, -1f), 9f)
            }
            for (j in 0 until 20) g.addTri(ci, rv[(j + 1) % 20], rv[j])
        }

        uploadHull(sb, g)
        uploadTrails(
            sb, listOf(
                TrailSpec(Vec3(0.78f, 0.165f, -1.788f), 0.054f, 1.50f, 4.45f, 0.50f, 15.0f, 0f),
                TrailSpec(Vec3(-0.78f, 0.165f, -1.788f), 0.054f, 1.50f, 4.45f, 0.50f, 15.0f, 0f),
                TrailSpec(Vec3(0.848f, 0.165f, -1.56f), 0.020f, 1.28f, 3.5f, 0.64f, 21.0f, 1f),
                TrailSpec(Vec3(-0.848f, 0.165f, -1.56f), 0.020f, 1.28f, 3.5f, 0.64f, 21.0f, 1f),
                TrailSpec(Vec3(0.41f, 0.095f, -0.205f), 0.046f, 1.08f, 0.86f, 2.20f, 14.5f, 2f),
                TrailSpec(Vec3(-0.41f, 0.095f, -0.205f), 0.046f, 1.08f, 0.86f, 2.20f, 14.5f, 2f)
            )
        )
        uploadBeacons(
            sb, listOf(
                Triple(Vec3(0.828f, 0.25f, 0.86f), 0.112f, 0f),
                Triple(Vec3(-0.828f, 0.25f, 0.86f), 0.112f, 1f),
                Triple(Vec3(0f, 0.390f, 0.87f), 0.106f, 2f),
                Triple(Vec3(0f, -0.166f, 0.24f), 0.104f, 2f),
                Triple(Vec3(0.78f, 0.165f, -1.798f), 0.188f, 3f),
                Triple(Vec3(-0.78f, 0.165f, -1.798f), 0.188f, 3f)
            )
        )
    }

    // Screen-accurate NX-class layout: saucer forward, twin drive booms aft,
    // and outboard nacelles on narrow swept pylons. All geometry is NX-01-only.
    private fun buildEnterpriseNX01(sb: ShipBuffers) {
        val g = GeometryBuilder()
        val pi = PI.toFloat()

        // PRIMARY HULL: broad, shallow circular saucer at the bow.
        // Its centre is forward of the drive assembly; the bridge sits on top.
        val saucerZ = 0.82f
        val saucerSection = listOf(
            0.035f to -0.012f, 0.13f to -0.034f, 0.28f to -0.043f,
            0.43f to -0.034f, 0.535f to -0.012f, 0.565f to 0.008f,
            0.545f to 0.032f, 0.46f to 0.054f, 0.30f to 0.068f,
            0.14f to 0.070f, 0.035f to 0.064f
        )
        val saucer = List(56) { k ->
            val th = k * g.twoPi / 56f
            saucerSection.map { (r, y) ->
                Vec3(r * sin(th), 0.19f + y, saucerZ + r * cos(th))
            }
        }
        g.addRingLoft(saucer, 0f, flipWinding = true)
        g.addEllipsoid(0f, 0.276f, 0.82f, 0.135f, 0.036f, 0.155f, 24, 10, 1f, yPow = 0.78f)
        // Forward sensor blister and lower sensor dome.
        g.addEllipsoid(0f, 0.205f, 1.385f, 0.052f, 0.022f, 0.035f, 16, 8, 5f)
        g.addEllipsoid(0f, 0.105f, 0.82f, 0.115f, 0.028f, 0.125f, 20, 8, 5f)

        // A compact dorsal/aft neck links the saucer to the drive structure.
        val neck = List(8) { k ->
            val t = k / 7f
            val z = 0.10f + t * 0.52f
            val rx = 0.12f + 0.075f * t
            List(20) { j ->
                val (x, y) = g.superellipse(j * g.twoPi / 20f, rx, 0.034f + 0.012f * t, 2.8f)
                Vec3(x, 0.105f + y, z)
            }
        }
        g.addLoft(neck, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 2f)

        // TWIN DRIVE BOOMS: two distinct long parallel hulls flanking the centreline.
        // This P-38-inspired twin-boom architecture is the defining NX silhouette.
        for (side in listOf(-1f, 1f)) {
            val boomRings = List(22) { k ->
                val t = k / 21f
                val z = -1.02f + t * 1.52f
                val width = when {
                    t < 0.16f -> 0.105f + 0.045f * (t / 0.16f)
                    t < 0.76f -> 0.15f + 0.035f * sin(((t - 0.16f) / 0.60f) * pi)
                    else -> 0.15f - 0.055f * ((t - 0.76f) / 0.24f)
                }
                val height = 0.095f + 0.018f * sin(t * pi)
                List(20) { j ->
                    val (x, y) = g.superellipse(j * g.twoPi / 20f, width, height, 2.75f)
                    Vec3(side * 0.285f + x, 0.015f + y, z)
                }
            }
            g.addLoft(boomRings, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 4f)

            // Raised transfer-junction housings on the top of each boom.
            g.addEllipsoid(side * 0.285f, 0.118f, -0.28f, 0.105f, 0.018f, 0.18f, 18, 8, 3f)
        }

        // Symmetrical warp-field governor pod between the twin booms.
        val governor = List(12) { k ->
            val t = k / 11f
            val z = -0.78f + t * 0.94f
            val r = 0.075f + 0.035f * sin(t * pi)
            List(18) { j ->
                val (x, y) = g.superellipse(j * g.twoPi / 18f, r, r * 0.72f, 2.8f)
                Vec3(x, -0.005f + y, z)
            }
        }
        g.addLoft(governor, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 10f)

        // Forward deflector at the leading edge of the drive assembly.
        g.addDeflectorDish(0f, -0.015f, 0.635f, 0.105f, 0.062f, 0.018f, 5f)

        // Narrow, swept pylons rise outboard from the twin booms to the nacelles.
        for (side in listOf(-1f, 1f)) {
            val pylonRings = List(10) { k ->
                val t = k / 9f
                val cx = side * (0.34f + 0.38f * t)
                val cy = 0.045f + 0.17f * t
                val cz = -0.50f - 0.12f * t
                val chord = 0.22f - 0.055f * t
                val thick = 0.023f - 0.005f * t
                List(16) { j ->
                    val (yy, zz) = g.superellipse(j * g.twoPi / 16f, thick, chord, 3.0f)
                    Vec3(cx, cy + yy, cz + zz)
                }
            }
            g.addLoft(pylonRings, Vec3(-side, 0f, 0f), Vec3(side, 0f, 0f), 6f)

            // NACELLES: long slim pods, parallel to the ship axis and outboard.
            val nacX = side * 0.735f
            val nacelle = List(18) { k ->
                val t = k / 17f
                val z = -1.48f + t * 1.54f
                val taper = when {
                    t < 0.10f -> 0.72f + 0.28f * (t / 0.10f)
                    t > 0.92f -> 1f - 0.10f * ((t - 0.92f) / 0.08f)
                    else -> 1f
                }
                List(20) { j ->
                    val (x, y) = g.superellipse(j * g.twoPi / 20f, 0.075f * taper, 0.064f * taper, 3.8f)
                    Vec3(nacX + x, 0.205f + y, z)
                }
            }
            g.addLoft(nacelle, Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), 7f)

            // Split-sphere red Bussard collector at the forward end.
            g.addEllipsoid(nacX, 0.205f, 0.075f, 0.076f, 0.061f, 0.088f, 20, 10, 8f, yPow = 0.82f)
            // Aft nacelle exhaust face.
            val aftZ = -1.49f
            val ci = g.addVert(Vec3(nacX, 0.205f, aftZ - 0.006f), Vec3(0f, 0f, -1f), 9f)
            val rim = IntArray(20) { j ->
                val (x, y) = g.superellipse(j * g.twoPi / 20f, 0.050f, 0.041f, 3.5f)
                g.addVert(Vec3(nacX + x, 0.205f + y, aftZ), Vec3(0f, 0f, -1f), 9f)
            }
            for (j in 0 until 20) g.addTri(ci, rim[(j + 1) % 20], rim[j])
        }

        uploadHull(sb, g)
        uploadTrails(sb, listOf(
            TrailSpec(Vec3(0.735f, 0.205f, -1.49f), 0.038f, 1.24f, 3.45f, 0.58f, 12.8f, 0f),
            TrailSpec(Vec3(-0.735f, 0.205f, -1.49f), 0.038f, 1.24f, 3.45f, 0.58f, 12.8f, 0f)
        ))
        uploadBeacons(sb, listOf(
            Triple(Vec3(0.54f, 0.19f, 0.82f), 0.090f, 0f),
            Triple(Vec3(-0.54f, 0.19f, 0.82f), 0.090f, 1f),
            Triple(Vec3(0f, 0.318f, 0.82f), 0.082f, 2f),
            Triple(Vec3(0.735f, 0.205f, -1.49f), 0.140f, 3f),
            Triple(Vec3(-0.735f, 0.205f, -1.49f), 0.140f, 3f)
        ))
    }

}
