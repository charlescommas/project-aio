package com.aio.headunit.maps

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Place(val name: String, val kind: String, val lat: Double, val lon: Double) {
    val point get() = GeoPoint(lat, lon)
}

/** Offline name search over `places.db` (streets, areas, named places), built on the PC. */
class PlaceSearch(file: File) {
    private val db: SQLiteDatabase =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY)

    /** Names starting with the query come first, then names containing it. Near [near] is preferred. */
    suspend fun search(query: String, near: GeoPoint?, limit: Int = 30): List<Place> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase()
        if (q.length < 2) return@withContext emptyList()
        val out = ArrayList<Place>()
        val seen = HashSet<String>()
        fun run(sql: String, arg: String) {
            db.rawQuery(sql, arrayOf(arg)).use { c ->
                while (c.moveToNext() && out.size < limit * 3) {
                    val p = Place(c.getString(0), c.getString(1), c.getDouble(2), c.getDouble(3))
                    if (seen.add("${p.name}|${(p.lat * 200).toInt()}|${(p.lon * 200).toInt()}")) out += p
                }
            }
        }
        val escaped = q.replace("%", "").replace("_", "")
        run("SELECT name,kind,lat,lon FROM places WHERE lc LIKE ? LIMIT 200", "$escaped%")
        if (out.size < limit * 2) run("SELECT name,kind,lat,lon FROM places WHERE lc LIKE ? LIMIT 200", "% $escaped%")
        if (near == null) out.take(limit) else out.sortedBy { distanceM(near, it.point) }.take(limit)
    }

    fun close() = db.close()
}

/** Home, Work and recent destinations, kept in a small JSON file. */
class SavedPlaces(context: Context) {
    private val file = File(context.filesDir, "saved_places.json")

    var home: Place? = null; private set
    var work: Place? = null; private set
    var recents: List<Place> = emptyList(); private set

    init {
        runCatching {
            val o = JSONObject(file.readText())
            home = o.optJSONObject("home")?.toPlace()
            work = o.optJSONObject("work")?.toPlace()
            recents = o.optJSONArray("recents")?.let { a -> (0 until a.length()).map { a.getJSONObject(it).toPlace() } }
                ?: emptyList()
        }
    }

    fun setHome(p: Place) { home = p; save() }
    fun setWork(p: Place) { work = p; save() }
    fun addRecent(p: Place) {
        recents = (listOf(p) + recents.filterNot { it.name == p.name && distanceM(it.point, p.point) < 100 }).take(8)
        save()
    }

    private fun save() {
        runCatching {
            val o = JSONObject()
            home?.let { o.put("home", it.toJson()) }
            work?.let { o.put("work", it.toJson()) }
            o.put("recents", JSONArray().also { a -> recents.forEach { a.put(it.toJson()) } })
            file.writeText(o.toString())
        }
    }

    private fun Place.toJson() = JSONObject().put("n", name).put("k", kind).put("la", lat).put("lo", lon)
    private fun JSONObject.toPlace() = Place(getString("n"), optString("k"), getDouble("la"), getDouble("lo"))
}
