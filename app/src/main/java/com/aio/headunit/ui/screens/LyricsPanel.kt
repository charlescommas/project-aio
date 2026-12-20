package com.aio.headunit.ui.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aio.headunit.lyrics.LyricsController
import com.aio.headunit.lyrics.LyricsState
import com.aio.headunit.lyrics.knownArtist
import com.aio.headunit.playback.QueueItem
import com.aio.headunit.ui.components.formatTime
import com.aio.headunit.ui.theme.AudaColors

/** The Lyrics tab of Now Playing: looks lyrics up whenever the song changes. */
@Composable
fun LyricsPanel(
    song: QueueItem?,
    lyrics: LyricsController,
    modifier: Modifier = Modifier,
) {
    if (song == null) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text("Nothing playing", color = AudaColors.Muted)
        }
        return
    }

    val state by lyrics.state.collectAsStateWithLifecycle()
    var searching by remember(song.key) { mutableStateOf(false) }
    LaunchedEffect(song.key) { lyrics.load(song) }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            song.title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            song.artist,
            style = MaterialTheme.typography.bodyMedium,
            color = AudaColors.Muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (val s = state) {
                LyricsState.Loading -> CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                LyricsState.NotFound -> Message("No lyrics found")
                LyricsState.Failed -> Message("Couldn't get lyrics. Check your internet connection.")
                is LyricsState.Found -> {
                    val scroll = remember(s.text) { ScrollState(0) }
                    Text(
                        s.text,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 24.sp),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scroll)
                            .padding(vertical = 16.dp),
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = { lyrics.load(song, refresh = true) },
                enabled = state != LyricsState.Loading,
            ) { Text("Refresh") }
            TextButton(
                onClick = {
                    lyrics.resetSearch()
                    searching = true
                },
            ) { Text("Search manually") }
        }
    }

    if (searching) {
        SearchDialog(song, lyrics, onDismiss = { searching = false })
    }
}

@Composable
private fun Message(text: String) {
    Text(text, color = AudaColors.Muted, textAlign = TextAlign.Center)
}

@Composable
private fun SearchDialog(song: QueueItem, lyrics: LyricsController, onDismiss: () -> Unit) {
    val search by lyrics.search.collectAsStateWithLifecycle()
    var title by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(song.knownArtist.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AudaColors.SurfaceHigh,
        titleContentColor = AudaColors.Primary,
        title = { Text("Search lyrics") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(title, "Title") { title = it }
                Field(artist, "Artist (optional)") { artist = it }
                val results = search.results
                when {
                    search.loading -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    search.failed -> Message("Search failed. Check your internet connection.")
                    results == null -> Unit
                    results.isEmpty() -> Message("No results")
                    else -> LazyColumn(Modifier.heightIn(max = 240.dp)) {
                        items(results) { match ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        lyrics.choose(song, match)
                                        onDismiss()
                                    }
                                    .padding(vertical = 10.dp),
                            ) {
                                Text(match.trackName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${match.artistName} · ${formatTime(match.durationSec * 1000L)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = AudaColors.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { lyrics.searchManually(title, artist) },
                enabled = title.isNotBlank() && !search.loading,
            ) { Text("Search") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun Field(value: String, hint: String, onChange: (String) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AudaColors.Surface)
            .padding(14.dp),
    ) {
        if (value.isEmpty()) Text(hint, color = AudaColors.Muted, style = MaterialTheme.typography.bodyLarge)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.merge(TextStyle(color = AudaColors.Primary)),
            cursorBrush = SolidColor(AudaColors.Primary),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
