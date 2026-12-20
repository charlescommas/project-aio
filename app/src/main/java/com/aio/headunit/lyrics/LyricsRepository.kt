package com.aio.headunit.lyrics

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class LyricsMatch(
    val trackName: String,
    val artistName: String,
    val durationSec: Int,
    val lyrics: String,
)

/** Plain-text lyrics from lrclib.net (no API key), cached in app-private storage. */
class LyricsRepository(context: Context) {

    private val dir = File(context.filesDir, "lyrics")

    suspend fun cached(key: String): String? = withContext(Dispatchers.IO) {
        runCatching { fileFor(key).takeIf { it.exists() }?.readText() }.getOrNull()
    }

    /** Caching is best-effort: a failed write must not hide lyrics we already have. */
    suspend fun save(key: String, lyrics: String) = withContext(Dispatchers.IO) {
        runCatching {
            dir.mkdirs()
            fileFor(key).writeText(lyrics)
        }
        Unit
    }

    /**
     * With an [artist] this matches title and artist; without one it searches by title.
     * Only results that actually contain lyrics are returned.
     *
     * @throws IOException if the service can't be reached.
     */
    suspend fun search(title: String, artist: String?): List<LyricsMatch> = withContext(Dispatchers.IO) {
        val query = if (artist.isNullOrBlank()) {
            "q=${encode(title)}"
        } else {
            "track_name=${encode(title)}&artist_name=${encode(artist)}"
        }
        val connection = URL("$ENDPOINT?$query").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("User-Agent", "HeadUnit/0.1")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(body: String): List<LyricsMatch> {
        val array = JSONArray(body)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.getJSONObject(i)
            // optString would turn a JSON null into the text "null", so check first.
            val lyrics = if (o.isNull("plainLyrics")) "" else o.optString("plainLyrics")
            if (lyrics.isBlank()) {
                null
            } else {
                LyricsMatch(
                    trackName = o.optString("trackName"),
                    artistName = o.optString("artistName"),
                    durationSec = o.optDouble("duration", 0.0).toInt(),
                    lyrics = lyrics.trim(),
                )
            }
        }
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")

    private fun fileFor(key: String): File {
        val hash = MessageDigest.getInstance("SHA-1")
            .digest(key.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.txt")
    }

    private companion object {
        const val ENDPOINT = "https://lrclib.net/api/search"
    }
}
