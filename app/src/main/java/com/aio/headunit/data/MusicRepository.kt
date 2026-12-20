package com.aio.headunit.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reads local music from MediaStore, skipping alarms, ringtones and notification sounds. */
class MusicRepository(private val context: Context) {

    /** [includeRecordings] adds voice, call and screen-recorder audio, which is hidden by default. */
    @Suppress("DEPRECATION") // DATA is still the only path column available on every supported version
    suspend fun loadSongs(includeRecordings: Boolean): List<Song> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = buildList {
            add(MediaStore.Audio.Media._ID)
            add(MediaStore.Audio.Media.TITLE)
            add(MediaStore.Audio.Media.ARTIST)
            add(MediaStore.Audio.Media.DURATION)
            add(MediaStore.Audio.Media.DATA)
            if (Build.VERSION.SDK_INT >= 31) add(MediaStore.Audio.Media.IS_RECORDING)
        }.toTypedArray()
        val selection = buildString {
            append("${MediaStore.Audio.Media.IS_ALARM} = 0")
            append(" AND ${MediaStore.Audio.Media.IS_RINGTONE} = 0")
            append(" AND ${MediaStore.Audio.Media.IS_NOTIFICATION} = 0")
        }
        val order = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        val songs = ArrayList<Song>()
        context.contentResolver.query(collection, projection, selection, null, order)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val pathCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val recordingCol =
                if (Build.VERSION.SDK_INT >= 31) c.getColumnIndex(MediaStore.Audio.Media.IS_RECORDING) else -1
            while (c.moveToNext()) {
                val recording = (recordingCol >= 0 && c.getInt(recordingCol) != 0) ||
                    isRecordingPath(c.getString(pathCol))
                if (recording) {
                    if (!includeRecordings) continue
                } else if (c.getLong(durCol) < MIN_DURATION_MS) {
                    continue // short clips that aren't recordings are treated as system sounds
                }
                val id = c.getLong(idCol)
                val artist = c.getString(artistCol)
                    ?.takeUnless { it.isBlank() || it == MediaStore.UNKNOWN_STRING }
                songs += Song(
                    id = id,
                    title = c.getString(titleCol)?.takeUnless { it.isBlank() } ?: "Unknown title",
                    artist = artist,
                    durationMs = c.getLong(durCol),
                    uri = ContentUris.withAppendedId(collection, id),
                )
            }
        }
        songs
    }

    /** Looks only at folder names, so a song titled e.g. "Recording" is not caught. */
    private fun isRecordingPath(path: String?): Boolean {
        if (path == null) return false
        return path.lowercase().split('/').dropLast(1).any { folder ->
            folder == "call" || RECORDING_FOLDERS.any { it in folder }
        }
    }

    private companion object {
        const val MIN_DURATION_MS = 15_000L
        val RECORDING_FOLDERS = listOf(
            "recording", "recorder", "callrec", "call_rec", "voice notes", "voice memo", "voicenote",
        )
    }
}
