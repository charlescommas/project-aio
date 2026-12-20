package com.aio.headunit

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.aio.headunit.data.MusicRepository
import com.aio.headunit.data.Playlist
import com.aio.headunit.data.PlaylistStore
import com.aio.headunit.data.Song
import com.aio.headunit.lyrics.LyricsController
import com.aio.headunit.playback.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class BrowseMode { Songs, Artists, Playlists }

data class ArtistItem(val name: String, val songCount: Int)

data class LibraryState(
    val loaded: Boolean = false,
    val totalSongs: Int = 0,
    val songs: List<Song> = emptyList(),
    val artists: List<ArtistItem> = emptyList(),
    val query: String = "",
    val mode: BrowseMode = BrowseMode.Songs,
    val artistFilter: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = MusicRepository(app)
    val player = PlayerController(app)
    val lyrics = LyricsController(app, viewModelScope)

    private val playlistStore = PlaylistStore(app)
    private val allSongs = MutableStateFlow<List<Song>>(emptyList())

    val playlists = MutableStateFlow<List<Playlist>>(emptyList())

    /** All library songs by id, used to resolve playlist contents. */
    val songsById: StateFlow<Map<Long, Song>> = allSongs
        .map { list -> list.associateBy { it.id } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    init {
        viewModelScope.launch { playlists.value = playlistStore.load() }
    }

    private fun updatePlaylists(block: (List<Playlist>) -> List<Playlist>) {
        playlists.update(block)
        val snapshot = playlists.value
        viewModelScope.launch { playlistStore.save(snapshot) }
    }

    /** Creates a playlist, optionally seeded with [songId]. */
    fun createPlaylist(name: String, songId: Long? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        updatePlaylists { it + Playlist(UUID.randomUUID().toString(), clean, listOfNotNull(songId)) }
    }

    fun renamePlaylist(id: String, name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        updatePlaylists { list -> list.map { if (it.id == id) it.copy(name = clean) else it } }
    }

    fun deletePlaylist(id: String) = updatePlaylists { list -> list.filterNot { it.id == id } }

    fun addToPlaylist(id: String, songId: Long) = updatePlaylists { list ->
        list.map { if (it.id == id && songId !in it.songIds) it.copy(songIds = it.songIds + songId) else it }
    }

    fun removeFromPlaylist(id: String, songId: Long) = updatePlaylists { list ->
        list.map { if (it.id == id) it.copy(songIds = it.songIds - songId) else it }
    }
    private val loaded = MutableStateFlow(false)
    private val query = MutableStateFlow("")
    private val mode = MutableStateFlow(BrowseMode.Songs)
    private val artistFilter = MutableStateFlow<String?>(null)

    val library: StateFlow<LibraryState> = combine(allSongs, loaded, query, mode, artistFilter) {
            songs, isLoaded, q, m, artist ->
        val matching = if (q.isBlank()) songs else songs.filter {
            it.title.contains(q, ignoreCase = true) || it.artistLabel.contains(q, ignoreCase = true)
        }
        LibraryState(
            loaded = isLoaded,
            totalSongs = songs.size,
            songs = if (artist == null) matching else matching.filter { it.artistLabel == artist },
            artists = matching.groupBy { it.artistLabel }
                .map { (name, list) -> ArtistItem(name, list.size) }
                .sortedBy { it.name.lowercase() },
            query = q,
            mode = m,
            artistFilter = artist,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())

    private val settings = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _includeRecordings = MutableStateFlow(settings.getBoolean(KEY_RECORDINGS, false))
    val includeRecordings: StateFlow<Boolean> = _includeRecordings
    private var scanJob: Job? = null

    fun refreshLibrary() {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            allSongs.value = repository.loadSongs(_includeRecordings.value)
            loaded.value = true
        }
    }

    fun setIncludeRecordings(enabled: Boolean) {
        settings.edit().putBoolean(KEY_RECORDINGS, enabled).apply()
        _includeRecordings.value = enabled
        refreshLibrary()
    }

    /** Plays a random song from [pool] right away and turns shuffle on. */
    fun shufflePlay(pool: List<Song>) {
        if (pool.isEmpty()) return
        player.playSongs(pool.shuffled().take(MAX_QUEUE), 0)
        player.setShuffle(true)
    }

    fun setQuery(value: String) = query.update { value }

    fun setMode(value: BrowseMode) {
        mode.value = value
        artistFilter.value = null
    }

    /** Opens an artist's songs in the Songs view. */
    fun openArtist(name: String) {
        artistFilter.value = name
        mode.value = BrowseMode.Songs
    }

    fun clearArtistFilter() {
        artistFilter.value = null
    }

    /**
     * Starts playback of [list] at [index]. The queue is capped to a window around the
     * tapped song so very large libraries don't overflow the Binder limit to the service.
     */
    fun play(list: List<Song>, index: Int) {
        val from = (index - WINDOW_BEFORE).coerceAtLeast(0)
        val to = (from + MAX_QUEUE).coerceAtMost(list.size)
        player.playSongs(list.subList(from, to), index - from)
    }

    override fun onCleared() {
        player.release()
    }

    private companion object {
        const val MAX_QUEUE = 500
        const val WINDOW_BEFORE = 100
        const val KEY_RECORDINGS = "include_recordings"
    }
}
