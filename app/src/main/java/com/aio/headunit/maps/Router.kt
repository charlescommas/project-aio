package com.aio.headunit.maps

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.channels.FileChannel
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sqrt

enum class Maneuver(val label: String) {
    DEPART("Head"), CONTINUE("Continue"), SLIGHT_LEFT("Bear left"), LEFT("Turn left"),
    SHARP_LEFT("Sharp left"), SLIGHT_RIGHT("Bear right"), RIGHT("Turn right"), SHARP_RIGHT("Sharp right"),
    UTURN("Make a U-turn"), ARRIVE("Arrive"),
}

/** One instruction. [at] is the index of the route point where it happens. */
data class Step(val maneuver: Maneuver, val street: String?, val at: Int) {
    val text: String
        get() = when (maneuver) {
            Maneuver.ARRIVE -> "Arrive at destination"
            Maneuver.DEPART -> if (street != null) "Head along $street" else "Start driving"
            Maneuver.UTURN -> "Make a U-turn"
            else -> if (street != null) "${maneuver.label} onto $street" else maneuver.label
        }
}

class Route(
    val lat: DoubleArray,
    val lon: DoubleArray,
    /** Meters from the start at each point. */
    val distCum: FloatArray,
    /** Seconds from the start at each point. */
    val timeCum: FloatArray,
    val steps: List<Step>,
    /** True when this route came from the internet (OSRM) instead of the offline graph. */
    val online: Boolean = false,
) {
    val size get() = lat.size
    val totalDistance get() = distCum.last().toDouble()
    val totalTime get() = timeCum.last().toDouble()
}

/**
 * Offline A* router over the compact graph written by `tools/build_data.py` (`route.bin`).
 * The file is memory-mapped so the graph itself costs almost no Java heap.
 * Layout (little endian): 8-int header, then lat[n], lon[n] (micro-degrees), first[n+1],
 * to[m], cost[m] (seconds, float), dist[m] (meters, float), name[m] (-1 = none), nameOff[k+1], utf-8 bytes.
 */
class Router private constructor(
    private val n: Int,
    private val m: Int,
    private val lat: IntBuffer,
    private val lon: IntBuffer,
    private val first: IntBuffer,
    private val to: IntBuffer,
    private val cost: FloatBuffer,
    private val dist: FloatBuffer,
    private val name: IntBuffer,
    private val nameOff: IntBuffer,
    private val nameBytes: java.nio.ByteBuffer,
) {
    // Spatial grid for snapping a coordinate to the nearest graph node.
    private var minLat = 0.0
    private var minLon = 0.0
    private var cols = 0
    private var rows = 0
    private lateinit var cellStart: IntArray
    private lateinit var cellNodes: IntArray

    // Search state, allocated once and reset only where touched.
    private val g = FloatArray(n).also { it.fill(Float.POSITIVE_INFINITY) }
    private val prevNode = IntArray(n)
    private val prevEdge = IntArray(n)
    private val touched = IntList()

    private fun latOf(i: Int) = lat.get(i) / 1e6
    private fun lonOf(i: Int) = lon.get(i) / 1e6

    val nodeCount get() = n

    private fun buildGrid() {
        var lo = Int.MAX_VALUE; var la = Int.MAX_VALUE; var hiLo = Int.MIN_VALUE; var hiLa = Int.MIN_VALUE
        for (i in 0 until n) {
            val a = lat.get(i); val b = lon.get(i)
            if (a < la) la = a; if (a > hiLa) hiLa = a
            if (b < lo) lo = b; if (b > hiLo) hiLo = b
        }
        minLat = la / 1e6; minLon = lo / 1e6
        rows = ((hiLa - la) / 1e6 / CELL).toInt() + 1
        cols = ((hiLo - lo) / 1e6 / CELL).toInt() + 1
        val counts = IntArray(rows * cols + 1)
        for (i in 0 until n) counts[cell(latOf(i), lonOf(i)) + 1]++
        for (c in 1..rows * cols) counts[c] += counts[c - 1]
        cellStart = counts.copyOf()
        cellNodes = IntArray(n)
        val fill = counts // reuse as write cursor
        for (i in 0 until n) cellNodes[fill[cell(latOf(i), lonOf(i))]++] = i
    }

    private fun cell(la: Double, lo: Double): Int {
        val r = floor((la - minLat) / CELL).toInt().coerceIn(0, rows - 1)
        val c = floor((lo - minLon) / CELL).toInt().coerceIn(0, cols - 1)
        return r * cols + c
    }

    /** Nearest graph node within [maxMeters], or -1. */
    fun nearestNode(la: Double, lo: Double, maxMeters: Double = 600.0): Int {
        val r0 = floor((la - minLat) / CELL).toInt()
        val c0 = floor((lo - minLon) / CELL).toInt()
        val maxRing = (maxMeters / 200.0).toInt() + 1
        var best = -1
        var bestD = Double.MAX_VALUE
        for (ring in 0..maxRing) {
            for (r in r0 - ring..r0 + ring) {
                if (r < 0 || r >= rows) continue
                for (c in c0 - ring..c0 + ring) {
                    if (c < 0 || c >= cols) continue
                    if (ring > 0 && abs(r - r0) != ring && abs(c - c0) != ring) continue
                    val cell = r * cols + c
                    for (k in cellStart[cell] until cellStart[cell + 1]) {
                        val node = cellNodes[k]
                        val d = distanceM(la, lo, latOf(node), lonOf(node))
                        if (d < bestD) { bestD = d; best = node }
                    }
                }
            }
            if (best >= 0 && bestD <= ring * 200.0) break
        }
        return if (bestD <= maxMeters) best else -1
    }

    /** Returns null if either end is off the map or no road connection is found. */
    fun route(from: GeoPoint, dest: GeoPoint): Route? {
        val s = nearestNode(from.lat, from.lon)
        val t = nearestNode(dest.lat, dest.lon)
        if (s < 0 || t < 0) return null
        val path = search(s, t) ?: return null
        return buildRoute(path, from, dest)
    }

    /** A* with a straight-line, 90 km/h heuristic (never overestimates the cost). Returns node ids start..goal. */
    private fun search(s: Int, t: Int): IntArray? {
        val tLat = latOf(t); val tLon = lonOf(t)
        val cosLat = cos(Math.toRadians(tLat))
        fun h(i: Int): Float {
            val dy = Math.toRadians(latOf(i) - tLat)
            val dx = Math.toRadians(lonOf(i) - tLon) * cosLat
            return (sqrt(dx * dx + dy * dy) * EARTH_RADIUS_M / MAX_SPEED_MS).toFloat()
        }
        reset()
        val heap = LongHeap()
        g[s] = 0f; prevNode[s] = -1; prevEdge[s] = -1; touched.add(s)
        heap.push(key(h(s), s))
        var expanded = 0
        var found = false
        while (heap.size > 0) {
            val k = heap.pop()
            val u = (k and 0xFFFFFFFFL).toInt()
            val fu = java.lang.Float.intBitsToFloat((k ushr 32).toInt())
            if (fu > g[u] + h(u) + 0.01f) continue // stale entry
            if (u == t) { found = true; break }
            if (++expanded > MAX_EXPANSIONS) break
            for (e in first.get(u) until first.get(u + 1)) {
                val v = to.get(e)
                val ng = g[u] + cost.get(e)
                if (ng < g[v]) {
                    if (g[v] == Float.POSITIVE_INFINITY) touched.add(v)
                    g[v] = ng; prevNode[v] = u; prevEdge[v] = e
                    heap.push(key(ng + h(v), v))
                }
            }
        }
        if (!found) return null
        val rev = IntList()
        var cur = t
        while (cur != -1) { rev.add(cur); cur = prevNode[cur] }
        return IntArray(rev.size) { rev[rev.size - 1 - it] }.also { edgesFor(it) }
    }

    private var pathEdges = IntArray(0)

    /** Re-derives the edge ids along [nodes] (prevEdge is overwritten by later searches). */
    private fun edgesFor(nodes: IntArray) {
        pathEdges = IntArray(nodes.size - 1)
        for (i in 1 until nodes.size) pathEdges[i - 1] = prevEdge[nodes[i]]
    }

    private fun reset() {
        for (i in 0 until touched.size) g[touched[i]] = Float.POSITIVE_INFINITY
        touched.clear()
    }

    private fun key(f: Float, node: Int): Long =
        (java.lang.Float.floatToRawIntBits(f).toLong() shl 32) or node.toLong()

    private fun nameOf(edge: Int): String? {
        val id = name.get(edge)
        if (id < 0) return null
        val a = nameOff.get(id); val b = nameOff.get(id + 1)
        val bytes = ByteArray(b - a)
        val dup = nameBytes.duplicate()
        dup.position(a); dup.get(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun buildRoute(nodes: IntArray, from: GeoPoint, dest: GeoPoint): Route {
        // Real start/end points are added so the line begins at the car and ends at the destination.
        val count = nodes.size + 2
        val la = DoubleArray(count); val lo = DoubleArray(count)
        val dc = FloatArray(count); val tc = FloatArray(count)
        la[0] = from.lat; lo[0] = from.lon
        for (i in nodes.indices) { la[i + 1] = latOf(nodes[i]); lo[i + 1] = lonOf(nodes[i]) }
        la[count - 1] = dest.lat; lo[count - 1] = dest.lon
        for (i in 1 until count) {
            val d = distanceM(la[i - 1], lo[i - 1], la[i], lo[i]).toFloat()
            dc[i] = dc[i - 1] + d
            val e = if (i in 2 until count - 1) pathEdges[i - 2] else -1
            val secs = if (e >= 0) cost.get(e) else d / 6f // connectors: ~20 km/h
            tc[i] = tc[i - 1] + secs
        }
        return Route(la, lo, dc, tc, buildSteps(nodes, la, lo))
    }

    private fun buildSteps(nodes: IntArray, la: DoubleArray, lo: DoubleArray): List<Step> {
        val steps = ArrayList<Step>()
        val firstName = if (pathEdges.isNotEmpty()) nameOf(pathEdges[0]) else null
        steps += Step(Maneuver.DEPART, firstName, 0)
        // Route point index p = node index + 1.
        for (k in 1 until nodes.size - 1) {
            val u = nodes[k]
            val prev = nodes[k - 1]
            val chosen = nodes[k + 1]
            val p = k + 1
            // Where could we have gone instead? (every way out except straight back where we came from)
            val inB = bearingBack(la, lo, p)
            var alternatives = 0
            var straightest = Double.MAX_VALUE
            for (e in first.get(u) until first.get(u + 1)) {
                val v = to.get(e)
                if (v == prev) continue
                alternatives++
                val ang = abs(turnAngle(inB, bearingDeg(latOf(u), lonOf(u), latOf(v), lonOf(v))))
                if (ang < straightest) straightest = ang
            }
            if (alternatives < 2) continue // no decision to make
            val outB = bearingAhead(la, lo, p)
            val angle = turnAngle(inB, outB)
            val chosenDirect = abs(turnAngle(inB, bearingDeg(latOf(u), lonOf(u), latOf(chosen), lonOf(chosen))))
            val inName = nameOf(pathEdges[k - 1]); val outName = nameOf(pathEdges[k])
            val a = abs(angle)
            val isStraightest = chosenDirect <= straightest + 0.5
            val maneuver = when {
                a >= 160 -> Maneuver.UTURN
                a >= 120 -> if (angle > 0) Maneuver.SHARP_RIGHT else Maneuver.SHARP_LEFT
                a >= 55 -> if (angle > 0) Maneuver.RIGHT else Maneuver.LEFT
                a >= 28 || (!isStraightest && a >= 6) -> if (angle > 0) Maneuver.SLIGHT_RIGHT else Maneuver.SLIGHT_LEFT
                isStraightest && inName != outName && outName != null && inName != null -> Maneuver.CONTINUE
                else -> continue
            }
            if (steps.size > 1 && p - steps.last().at < 2) continue
            if (steps.size > 1 && distanceM(la[steps.last().at], lo[steps.last().at], la[p], lo[p]) < 25) continue
            steps += Step(maneuver, outName, p)
        }
        steps += Step(Maneuver.ARRIVE, null, la.size - 1)
        return steps
    }

    private fun bearingBack(la: DoubleArray, lo: DoubleArray, p: Int): Double {
        var q = p - 1
        while (q > 0 && distanceM(la[q], lo[q], la[p], lo[p]) < 25) q--
        return bearingDeg(la[q], lo[q], la[p], lo[p])
    }

    private fun bearingAhead(la: DoubleArray, lo: DoubleArray, p: Int): Double {
        var q = p + 1
        while (q < la.size - 1 && distanceM(la[p], lo[p], la[q], lo[q]) < 25) q++
        return bearingDeg(la[p], lo[p], la[q], lo[q])
    }

    companion object {
        private const val CELL = 0.002 // degrees, about 220 m
        private const val MAX_SPEED_MS = 25f
        private const val MAX_EXPANSIONS = 6_000_000
        private const val MAGIC = 0x41494F52
        private const val HEADER_INTS = 8

        fun open(file: File): Router {
            val channel = RandomAccessFile(file, "r").channel
            val map = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size()).order(ByteOrder.LITTLE_ENDIAN)
            require(map.getInt(0) == MAGIC) { "route.bin has the wrong format" }
            require(map.getInt(4) == 1) { "route.bin version not supported" }
            val n = map.getInt(8)
            val m = map.getInt(12)
            val names = map.getInt(16)
            var off = HEADER_INTS * 4
            fun ints(count: Int): IntBuffer {
                val b = map.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                b.position(off); b.limit(off + count * 4)
                off += count * 4
                return b.slice().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer()
            }
            fun floats(count: Int): FloatBuffer {
                val b = map.duplicate().order(ByteOrder.LITTLE_ENDIAN)
                b.position(off); b.limit(off + count * 4)
                off += count * 4
                return b.slice().order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            }
            val lat = ints(n); val lon = ints(n); val first = ints(n + 1)
            val to = ints(m); val cost = floats(m); val dist = floats(m); val name = ints(m)
            val nameOff = ints(names + 1)
            val bytes = map.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            bytes.position(off)
            val router = Router(n, m, lat, lon, first, to, cost, dist, name, nameOff, bytes.slice())
            router.buildGrid()
            return router
        }
    }
}

/** Growable int list without boxing. */
class IntList {
    private var a = IntArray(1024)
    var size = 0
        private set
    fun add(v: Int) { if (size == a.size) a = a.copyOf(size * 2); a[size++] = v }
    operator fun get(i: Int) = a[i]
    fun clear() { size = 0 }
}

/** Binary min-heap of longs (float priority in the high 32 bits, node id in the low 32). */
class LongHeap {
    private var a = LongArray(1 shl 16)
    var size = 0
        private set

    fun push(v: Long) {
        if (size == a.size) a = a.copyOf(size * 2)
        var i = size++
        while (i > 0) {
            val p = (i - 1) ushr 1
            if (a[p] <= v) break
            a[i] = a[p]; i = p
        }
        a[i] = v
    }

    fun pop(): Long {
        val top = a[0]
        val v = a[--size]
        var i = 0
        while (true) {
            var c = 2 * i + 1
            if (c >= size) break
            if (c + 1 < size && a[c + 1] < a[c]) c++
            if (a[c] >= v) break
            a[i] = a[c]; i = c
        }
        if (size > 0) a[i] = v
        return top
    }
}
