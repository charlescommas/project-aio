package com.aio.headunit.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aio.headunit.BrowseMode
import com.aio.headunit.MainViewModel
import com.aio.headunit.playback.SleepTimer
import com.aio.headunit.ui.screens.SettingsScreen
import com.aio.headunit.ui.screens.SplashOverlay
import com.aio.headunit.R
import com.aio.headunit.ui.components.AudaIcon
import com.aio.headunit.ui.components.MiniPlayer
import com.aio.headunit.ui.screens.LibraryScreen
import com.aio.headunit.ui.screens.NowPlayingScreen
import com.aio.headunit.ui.screens.PlaylistActions
import com.aio.headunit.ui.screens.PlaylistDetailScreen
import com.aio.headunit.ui.screens.PlaylistsScreen
import com.aio.headunit.ui.screens.QueueScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aio.headunit.maps.NavigationViewModel
import com.aio.headunit.ui.screens.DashboardScreen
import com.aio.headunit.ui.screens.MapScreen
import com.aio.headunit.ui.theme.AudaColors

private enum class Tab(val label: String, val icon: Int) {
    Library("Library", R.drawable.ic_music_note),
    Playlists("Playlists", R.drawable.ic_playlist_play),
    Queue("Queue", R.drawable.ic_queue_music),
}

private enum class Screen { Home, Music, Maps }

@Composable
fun HeadUnitApp(
    viewModel: MainViewModel,
    audioPermission: String,
    hasAudioPermission: () -> Boolean,
    extraPermissions: List<String>,
) {
    var granted by remember { mutableStateOf(hasAudioPermission()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasAudioPermission()
    }

    Box(Modifier.fillMaxSize().background(AudaColors.Background)) {
        if (!granted) {
            PermissionGate { launcher.launch((listOf(audioPermission) + extraPermissions).toTypedArray()) }
        } else {
            LaunchedEffect(Unit) { viewModel.refreshLibrary() }
            var screen by rememberSaveable { mutableStateOf(Screen.Home) }
            var openNowPlaying by rememberSaveable { mutableStateOf(false) }
            val player by viewModel.player.state.collectAsStateWithLifecycle()
            val position by viewModel.player.position.collectAsStateWithLifecycle()
            val nav: NavigationViewModel = viewModel()
            val navUi by nav.ui.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) { nav.startLocation() }
            when (screen) {
                Screen.Home -> DashboardScreen(
                    nav = navUi,
                    onCycleTheme = nav::cycleThemeMode,
                    onOilInterval = nav::setOilInterval,
                    onOilReset = nav::resetOil,
                    onUseInternet = nav::setUseInternet,
                    player = player,
                    positionMs = position,
                    onMusic = { openNowPlaying = false; screen = Screen.Music },
                    onNowPlaying = { openNowPlaying = true; screen = Screen.Music },
                    onMaps = { screen = Screen.Maps },
                    onTogglePlay = viewModel.player::togglePlay,
                )
                Screen.Music -> Main(viewModel, startOnNowPlaying = openNowPlaying, onHome = { screen = Screen.Home })
                Screen.Maps -> {
                    BackHandler { screen = Screen.Home }
                    MapScreen(
                        player = player,
                        positionMs = position,
                        onTogglePlay = viewModel.player::togglePlay,
                        onNext = viewModel.player::next,
                        onHome = { screen = Screen.Home },
                        onOpenMusic = { openNowPlaying = true; screen = Screen.Music },
                    )
                }
            }
        }
        SplashOverlay() // last child, so it sits on top while the library loads underneath
    }
}

@Composable
private fun Main(viewModel: MainViewModel, startOnNowPlaying: Boolean, onHome: () -> Unit) {
    val library by viewModel.library.collectAsStateWithLifecycle()
    val player by viewModel.player.state.collectAsStateWithLifecycle()
    val position by viewModel.player.position.collectAsStateWithLifecycle()

    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val songsById by viewModel.songsById.collectAsStateWithLifecycle()

    var tab by rememberSaveable { mutableStateOf(Tab.Library) }
    var showNowPlaying by rememberSaveable { mutableStateOf(startOnNowPlaying) }
    var openPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val includeRecordings by viewModel.includeRecordings.collectAsStateWithLifecycle()
    val sleepEndsAt by SleepTimer.endsAt.collectAsStateWithLifecycle()
    val openPlaylist = playlists.firstOrNull { it.id == openPlaylistId }

    val playlistActions = remember(viewModel) {
        PlaylistActions(
            create = viewModel::createPlaylist,
            addSong = viewModel::addToPlaylist,
            removeSong = viewModel::removeFromPlaylist,
            rename = viewModel::renamePlaylist,
            delete = viewModel::deletePlaylist,
            open = { openPlaylistId = it },
        )
    }

    BackHandler(enabled = showNowPlaying) { showNowPlaying = false }
    BackHandler(enabled = !showNowPlaying && openPlaylist != null) { openPlaylistId = null }
    BackHandler(enabled = !showNowPlaying && openPlaylist == null && tab != Tab.Library) { tab = Tab.Library }
    BackHandler(enabled = !showNowPlaying && openPlaylist == null && tab == Tab.Library) { onHome() }
    BackHandler(enabled = showSettings) { showSettings = false } // declared last, so it wins

    if (showSettings) {
        SettingsScreen(
            includeRecordings = includeRecordings,
            onIncludeRecordings = viewModel::setIncludeRecordings,
            sleepEndsAt = sleepEndsAt,
            onStartSleep = SleepTimer::start,
            onCancelSleep = SleepTimer::cancel,
            onBack = { showSettings = false },
        )
        return
    }

    if (showNowPlaying) {
        NowPlayingScreen(
            state = player,
            positionMs = position,
            player = viewModel.player,
            lyrics = viewModel.lyrics,
            onClose = { showNowPlaying = false },
            onOpenQueue = {
                tab = Tab.Queue
                showNowPlaying = false
            },
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            if (openPlaylist != null) {
                PlaylistDetailScreen(
                    playlist = openPlaylist,
                    songs = openPlaylist.songIds.mapNotNull { songsById[it] },
                    player = viewModel.player,
                    actions = playlistActions,
                    onBack = { openPlaylistId = null },
                    onPlay = viewModel::play,
                )
            } else when (tab) {
                Tab.Playlists -> PlaylistsScreen(playlists, playlistActions)
                Tab.Library -> LibraryScreen(
                    playlists = playlists,
                    playlistActions = playlistActions,
                    state = library,
                    currentSongTitle = player.current?.title,
                    player = viewModel.player,
                    onQuery = viewModel::setQuery,
                    onMode = viewModel::setMode,
                    onOpenArtist = viewModel::openArtist,
                    onClearArtist = viewModel::clearArtistFilter,
                    onPlay = viewModel::play,
                    onShuffle = {
                        // In the Songs view respect the search / artist filter; elsewhere use everything.
                        val shown = library.songs.takeIf { library.mode == BrowseMode.Songs && it.isNotEmpty() }
                        viewModel.shufflePlay(shown ?: songsById.values.toList())
                    },
                    onOpenSettings = { showSettings = true },
                )
                Tab.Queue -> QueueScreen(state = player, player = viewModel.player)
            }
        }
        MiniPlayer(
            state = player,
            positionMs = position,
            onOpen = { showNowPlaying = true },
            onTogglePlay = viewModel.player::togglePlay,
        )
        BottomBar(tab, onHome) {
            tab = it
            openPlaylistId = null
        }
    }
}

@Composable
private fun BottomBar(selected: Tab, onHome: () -> Unit, onSelect: (Tab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .height(72.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .clickable(onClick = onHome)
                .padding(horizontal = 24.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                AudaIcon(R.drawable.ic_home, "Home", Modifier.size(24.dp), tint = AudaColors.Muted)
            }
            Text("Home", style = MaterialTheme.typography.labelMedium, color = AudaColors.Muted)
        }
        Tab.entries.forEach { tab ->
            val isSelected = tab == selected
            Column(
                Modifier
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 24.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) AudaColors.Primary else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    AudaIcon(
                        tab.icon,
                        tab.label,
                        Modifier.size(24.dp),
                        tint = if (isSelected) Color.Black else AudaColors.Muted,
                    )
                }
                Text(
                    tab.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) AudaColors.Primary else AudaColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun PermissionGate(onRequest: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Head Unit", style = MaterialTheme.typography.titleLarge)
        Text(
            "Allow access to your music and location (for Maps).",
            color = AudaColors.Muted,
            modifier = Modifier.padding(vertical = 16.dp),
        )
        Button(
            onClick = onRequest,
            colors = ButtonDefaults.buttonColors(containerColor = AudaColors.Primary, contentColor = Color.Black),
        ) { Text("Allow access") }
    }
}
