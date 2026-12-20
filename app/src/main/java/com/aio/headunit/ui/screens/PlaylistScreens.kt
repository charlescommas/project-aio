package com.aio.headunit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aio.headunit.R
import com.aio.headunit.data.Playlist
import com.aio.headunit.data.Song
import com.aio.headunit.playback.PlayerController
import com.aio.headunit.ui.components.AudaIcon
import com.aio.headunit.ui.components.ConfirmDialog
import com.aio.headunit.ui.components.NameDialog
import com.aio.headunit.ui.components.OverflowMenu
import com.aio.headunit.ui.components.SongRow
import com.aio.headunit.ui.theme.AudaColors

/** Everything the UI can do to playlists, so screens don't need the ViewModel. */
class PlaylistActions(
    val create: (name: String, songId: Long?) -> Unit,
    val addSong: (playlistId: String, songId: Long) -> Unit,
    val removeSong: (playlistId: String, songId: Long) -> Unit,
    val rename: (playlistId: String, name: String) -> Unit,
    val delete: (playlistId: String) -> Unit,
    val open: (playlistId: String) -> Unit,
)

private fun songCountLabel(n: Int) = if (n == 1) "1 song" else "$n songs"

/** The Playlists tab: a "New playlist" button above "My Playlists". */
@Composable
fun PlaylistsScreen(
    playlists: List<Playlist>,
    actions: PlaylistActions,
    modifier: Modifier = Modifier,
) {
    var creating by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            "Playlists",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        )
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .clip(CircleShape)
                .background(AudaColors.Surface)
                .clickable { creating = true }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text("New playlist", style = MaterialTheme.typography.bodyLarge)
        }
        Text(
            "My Playlists",
            style = MaterialTheme.typography.bodyMedium,
            color = AudaColors.Muted,
            modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp),
        )
        if (playlists.isEmpty()) Hint("No playlists yet") else PlaylistList(playlists, actions)
    }

    if (creating) {
        NameDialog(
            title = "New playlist",
            confirmLabel = "Create",
            onDismiss = { creating = false },
            onConfirm = {
                actions.create(it, null)
                creating = false
            },
        )
    }
}

/** Playlist rows with a Rename / Delete menu. Used by the tab and the Library chip. */
@Composable
fun PlaylistList(playlists: List<Playlist>, actions: PlaylistActions) {
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }

    LazyColumn(Modifier.fillMaxSize()) {
        items(playlists, key = { it.id }) { p ->
            SongRow(
                title = p.name,
                subtitle = songCountLabel(p.songIds.size),
                onClick = { actions.open(p.id) },
                leading = { PlaylistCircle() },
                trailing = {
                    OverflowMenu(
                        listOf(
                            "Rename" to { renaming = p },
                            "Delete" to { deleting = p },
                        ),
                    )
                },
            )
        }
    }

    renaming?.let { p ->
        NameDialog(
            title = "Rename playlist",
            confirmLabel = "Save",
            initial = p.name,
            onDismiss = { renaming = null },
            onConfirm = {
                actions.rename(p.id, it)
                renaming = null
            },
        )
    }
    deleting?.let { p ->
        ConfirmDialog(
            title = "Delete playlist?",
            message = "\"${p.name}\" will be deleted. Your songs are not affected.",
            confirmLabel = "Delete",
            onDismiss = { deleting = null },
            onConfirm = {
                actions.delete(p.id)
                deleting = null
            },
        )
    }
}

@Composable
private fun PlaylistCircle() {
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(AudaColors.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        AudaIcon(R.drawable.ic_playlist_play, null, Modifier.size(26.dp), tint = AudaColors.Muted)
    }
}

@Composable
fun PlaylistDetailScreen(
    playlist: Playlist,
    songs: List<Song>,
    player: PlayerController,
    actions: PlaylistActions,
    onBack: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    songCountLabel(songs.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AudaColors.Muted,
                )
            }
        }
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActionPill("Play", R.drawable.ic_play, enabled = songs.isNotEmpty()) { onPlay(songs, 0) }
            ActionPill("Shuffle", R.drawable.ic_shuffle, enabled = songs.isNotEmpty()) {
                onPlay(songs, songs.indices.random())
                player.setShuffle(true)
            }
        }
        if (songs.isEmpty()) {
            Hint("No songs yet. Add some from the Library with ⋮ → Add to playlist.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
                    SongRow(
                        title = song.title,
                        subtitle = song.artistLabel,
                        onClick = { onPlay(songs, index) },
                        trailing = {
                            OverflowMenu(
                                listOf(
                                    "Add to queue" to { player.playNext(song) },
                                    "Remove from playlist" to { actions.removeSong(playlist.id, song.id) },
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionPill(label: String, icon: Int, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(AudaColors.Surface)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AudaIcon(icon, null, Modifier.size(20.dp), tint = if (enabled) AudaColors.Primary else AudaColors.Disabled)
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) AudaColors.Primary else AudaColors.Disabled,
        )
    }
}
