package com.aio.headunit.maps

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.SSLException
import kotlin.math.abs

/**
 * Optional internet helpers, used only when the phone hotspot is on and "Use internet" is enabled:
 * place search (Photon, OpenStreetMap data) and driving routes (OSRM public demo server).
 * Only the typed text, and for routes the two coordinates, leave the tablet.
 */
object Online {

    fun isConnected(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        @Suppress("DEPRECATION")
        cm.activeNetworkInfo?.isConnected == true
    }.getOrDefault(false)

    private var httpsBroken = false // Android 5.1 does not trust the newer Let's Encrypt root; fall back to http

    private fun get(path: String): String {
        val schemes = if (httpsBroken) listOf("http") else listOf("https", "http")
        var last: IOException? = null
        for (scheme in schemes) {
            try {
                val c = URL("$scheme://$path").openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = 8_000
                    c.readTimeout = 15_000
                    c.setRequestProperty("User-Agent", "HeadUnit/0.1")
                    if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
                    return c.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    c.disconnect()
                }
            } catch (e: SSLException) {
                httpsBroken = true
                last = e
            } catch (e: IOException) {
                last = e
            }
        }
        throw last ?: IOException("no connection")
    }

    suspend fun search(query: String, near: GeoPoint?, limit: Int = 8): List<Place> = withContext(Dispatchers.IO) {
        val bias = near?.let { "&lat=${it.lat}&lon=${it.lon}" } ?: ""
        val body = get("photon.komoot.io/api/?q=${URLEncoder.encode(query, "UTF-8")}&limit=$limit$bias")
        val features = JSONObject(body).optJSONArray("features") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until features.length()) {
                val f = features.getJSONObject(i)
                val coords = f.optJSONObject("geometry")?.optJSONArray("coordinates") ?: continue
                val p = f.optJSONObject("properties") ?: continue
                val name = p.optString("name").ifBlank { p.optString("street") }
                if (name.isBlank()) continue
                val where = listOf("street", "district", "city").map { p.optString(it) }
                    .filter { it.isNotBlank() && it != name }.take(2).joinToString(", ")
                add(Place(if (where.isEmpty()) name else "$name, $where", "online", coords.getDouble(1), coords.getDouble(0)))
            }
        }
    }

    /** A driving route from OSRM, or null if it has none. */
    suspend fun route(from: GeoPoint, to: GeoPoint): Route? = withContext(Dispatchers.IO) {
        val body = get(
            "router.project-osrm.org/route/v1/driving/${from.lon},${from.lat};${to.lon},${to.lat}" +
                "?overview=full&geometries=geojson&steps=true",
        )
        parseOsrm(body)
    }

    internal fun parseOsrm(body: String): Route? {
        val root = JSONObject(body)
        if (root.optString("code") != "Ok") return null
        val r = root.getJSONArray("routes").getJSONObject(0)
        val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
        val n = coords.length()
        if (n < 2) return null
        val lat = DoubleArray(n) { coords.getJSONArray(it).getDouble(1) }
        val lon = DoubleArray(n) { coords.getJSONArray(it).getDouble(0) }
        val dist = FloatArray(n)
        for (i in 1 until n) dist[i] = dist[i - 1] + distanceM(lat[i - 1], lon[i - 1], lat[i], lon[i]).toFloat()
        val total = dist[n - 1].coerceAtLeast(1f)
        val duration = r.optDouble("duration", total / 8.0)
        val time = FloatArray(n) { (duration * dist[it] / total).toFloat() }

        val steps = ArrayList<Step>()
        var from = 0
        val legs = r.optJSONArray("legs")
        if (legs != null) for (li in 0 until legs.length()) {
            val list = legs.getJSONObject(li).optJSONArray("steps") ?: continue
            for (si in 0 until list.length()) {
                val s = list.getJSONObject(si)
                val m = s.getJSONObject("maneuver")
                val loc = m.getJSONArray("location")
                val at = nearestIndex(lat, lon, loc.getDouble(1), loc.getDouble(0), from)
                from = at
                val name = s.optString("name").ifBlank { null }
                val maneuver = maneuverOf(m.optString("type"), m.optString("modifier")) ?: continue
                steps += Step(maneuver, name, at)
            }
        }
        if (steps.isEmpty() || steps.first().maneuver != Maneuver.DEPART) steps.add(0, Step(Maneuver.DEPART, null, 0))
        if (steps.last().maneuver != Maneuver.ARRIVE) steps += Step(Maneuver.ARRIVE, null, n - 1)
        return Route(lat, lon, dist, time, steps, online = true)
    }

    private fun nearestIndex(lat: DoubleArray, lon: DoubleArray, la: Double, lo: Double, from: Int): Int {
        var best = from
        var bestD = Double.MAX_VALUE
        for (i in from until lat.size) {
            val d = abs(lat[i] - la) + abs(lon[i] - lo)
            if (d < bestD) { bestD = d; best = i }
            if (d == 0.0) break
        }
        return best
    }

    private fun maneuverOf(type: String, modifier: String): Maneuver? {
        if (type == "depart") return Maneuver.DEPART
        if (type == "arrive") return Maneuver.ARRIVE
        val side = when (modifier) {
            "left" -> Maneuver.LEFT
            "right" -> Maneuver.RIGHT
            "slight left" -> Maneuver.SLIGHT_LEFT
            "slight right" -> Maneuver.SLIGHT_RIGHT
            "sharp left" -> Maneuver.SHARP_LEFT
            "sharp right" -> Maneuver.SHARP_RIGHT
            "uturn" -> Maneuver.UTURN
            else -> null
        }
        return when (type) {
            "turn", "end of road", "fork", "on ramp", "off ramp", "merge" -> side ?: Maneuver.CONTINUE
            "roundabout", "rotary", "roundabout turn", "exit roundabout", "exit rotary" -> side ?: Maneuver.CONTINUE
            "new name", "continue" -> if (side == null || side == Maneuver.CONTINUE) Maneuver.CONTINUE else side
            else -> null
        }
    }
}
