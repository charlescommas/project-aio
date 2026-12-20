package com.aio.headunit.data

import android.net.Uri

const val UNKNOWN_ARTIST = "<unknown>"

data class Song(
    val id: Long,
    val title: String,
    val artist: String?,
    val durationMs: Long,
    val uri: Uri,
) {
    val artistLabel: String get() = artist ?: UNKNOWN_ARTIST
}
