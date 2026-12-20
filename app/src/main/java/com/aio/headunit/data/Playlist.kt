package com.aio.headunit.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A user-made playlist. Songs are referenced by their MediaStore id. */
data class Playlist(
    val id: String,
    val name: String,
    val songIds: List<Long>,
)

/** Persists playlists as a small JSON file in app-private storage. */
class PlaylistStore(context: Context) {

    private val file = File(context.filesDir, "playlists.json")
    private val lock = Mutex()

    suspend fun load(): List<Playlist> = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!file.exists()) return@withLock emptyList()
            runCatching {
                val array = JSONArray(file.readText())
                List(array.length()) { i ->
                    val o = array.getJSONObject(i)
                    val songs = o.getJSONArray("songs")
                    Playlist(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        songIds = List(songs.length()) { songs.getLong(it) },
                    )
                }
            }.getOrDefault(emptyList())
        }
    }

    suspend fun save(playlists: List<Playlist>) = withContext(Dispatchers.IO) {
        lock.withLock {
            val array = JSONArray()
            playlists.forEach { p ->
                array.put(
                    JSONObject()
                        .put("id", p.id)
                        .put("name", p.name)
                        .put("songs", JSONArray(p.songIds)),
                )
            }
            file.writeText(array.toString())
        }
    }
}
