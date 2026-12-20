package com.aio.headunit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.filled.Settings
import com.aio.headunit.R
import com.aio.headunit.ui.components.AudaIcon
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.aio.headunit.data.Playlist
import com.aio.headunit.ui.components.PlaylistPickerDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.aio.headunit.ArtistItem
import com.aio.headunit.BrowseMode
import com.aio.headunit.LibraryState
import com.aio.headunit.data.Song
import com.aio.headunit.playback.PlayerController
import com.aio.headunit.ui.components.NoteCircle
import com.aio.headunit.ui.components.OverflowMenu
import com.aio.headunit.ui.components.SongRow
import com.aio.headunit.ui.theme.AudaColors

@Composable
fun LibraryScreen(
    state: LibraryState,
    currentSongTitle: String?,
    player: PlayerController,
    onQuery: (String) -> Unit,
    onMode: (BrowseMode) -> Unit,
    onOpenArtist: (String) -> Unit,
    onClearArtist: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    playlists: List<Playlist>,
    playlistActions: PlaylistActions,
    onShuffle: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchField(state.query, onQuery, Modifier.weight(1f))
            IconButton(onClick = onOpenSettings, modifier = Modifier.padding(start = 4.dp)) {
                Icon(Icons.Filled.Settings, contentDescription = "Settings")
            }
        }
        Row(
            Modifier.padding(end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Chip("Songs", state.mode == BrowseMode.Songs && state.artistFilter == null) {
                    onMode(BrowseMode.Songs)
                }
                Chip("Artists", state.mode == BrowseMode.Artists) { onMode(BrowseMode.Artists) }
                Chip("Playlists", state.mode == BrowseMode.Playlists) { onMode(BrowseMode.Playlists) }
                state.artistFilter?.let { Chip("${it}  ✕", true, onClick = onClearArtist) }
            }
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(AudaColors.Surface)
                    .clickable(enabled = state.totalSongs > 0, onClick = onShuffle),
                contentAlignment = Alignment.Center,
            ) {
                AudaIcon(
                    R.drawable.ic_shuffle,
                    "Shuffle play",
                    Modifier.size(20.dp),
                    tint = if (state.totalSongs > 0) AudaColors.Primary else AudaColors.Disabled,
                )
            }
        }

        when {
            state.mode == BrowseMode.Playlists -> {
                val shown = if (state.query.isBlank()) playlists else
                    playlists.filter { it.name.contains(state.query, ignoreCase = true) }
                if (shown.isEmpty()) Hint("No playlists") else PlaylistList(shown, playlistActions)
            }
            !state.loaded -> Hint("Scanning…")
            state.totalSongs == 0 -> Hint("No music found on this device")
            state.mode == BrowseMode.Artists -> ArtistList(state.artists, onOpenArtist)
            state.songs.isEmpty() -> Hint("No results")
            else -> SongList(state.songs, currentSongTitle, player, onPlay, playlists, playlistActions)
        }
    }
}

@Composable
private fun SongList(
    songs: List<Song>,
    currentTitle: String?,
    player: PlayerController,
    onPlay: (List<Song>, Int) -> Unit,
    playlists: List<Playlist>,
    actions: PlaylistActions,
) {
    var pickerSong by remember { mutableStateOf<Song?>(null) }

    pickerSong?.let { song ->
        PlaylistPickerDialog(
            playlists = playlists,
            onDismiss = { pickerSong = null },
            onPick = {
                actions.addSong(it.id, song.id)
                pickerSong = null
            },
            onCreate = {
                actions.create(it, song.id)
                pickerSong = null
            },
        )
    }

    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
            SongRow(
                title = song.title,
                subtitle = song.artistLabel,
                active = song.title == currentTitle,
                onClick = { onPlay(songs, index) },
                trailing = {
                    OverflowMenu(
                        listOf(
                            "Add to queue" to { player.playNext(song) }, // inserts after the current song
                            "Add to playlist" to { pickerSong = song },
                        ),
                    )
                },
            )
        }
    }
}

@Composable
private fun ArtistList(artists: List<ArtistItem>, onOpen: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(artists, key = { it.name }) { artist ->
            SongRow(
                title = artist.name,
                subtitle = if (artist.songCount == 1) "1 song" else "${artist.songCount} songs",
                onClick = { onOpen(artist.name) },
                leading = { NoteCircle(52.dp) },
            )
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    // What's typed stays local until the user presses the search icon (or the keyboard's search key).
    var text by remember { mutableStateOf(query) }
    val focus = LocalFocusManager.current
    val submit = {
        onQuery(text.trim())
        focus.clearFocus()
    }

    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(AudaColors.Surface)
            .padding(start = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(end = 8.dp)) {
            if (text.isEmpty()) {
                Text("Search", color = AudaColors.Muted, style = MaterialTheme.typography.bodyLarge)
            }
            BasicTextField(
                value = text,
                onValueChange = {
                    text = it
                    if (it.isBlank() && query.isNotEmpty()) onQuery("") // emptying the box resets the list
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.merge(TextStyle(color = AudaColors.Primary)),
                cursorBrush = SolidColor(AudaColors.Primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (text.isNotEmpty()) {
            IconButton(
                onClick = {
                    text = ""
                    onQuery("")
                },
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = AudaColors.Muted)
            }
        }
        IconButton(onClick = { submit() }) {
            Icon(Icons.Filled.Search, contentDescription = "Search")
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(CircleShape)
            .background(if (selected) AudaColors.Outline else AudaColors.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun Hint(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
