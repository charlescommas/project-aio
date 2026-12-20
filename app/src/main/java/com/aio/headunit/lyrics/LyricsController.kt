package com.aio.headunit.lyrics

import android.content.Context
import com.aio.headunit.data.UNKNOWN_ARTIST
import com.aio.headunit.playback.QueueItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONException
import java.io.IOException
import kotlin.math.abs

sealed interface LyricsState {
    data object Loading : LyricsState
    data class Found(val text: String) : LyricsState
    data object NotFound : LyricsState
    data object Failed : LyricsState
}

/** State of the manual "search again" dialog. [results] is null until a search has finished. */
data class LyricsSearch(
    val loading: Boolean = false,
    val results: List<LyricsMatch>? = null,
    val failed: Boolean = false,
)

val QueueItem.knownArtist: String? get() = artist.takeUnless { it == UNKNOWN_ARTIST }

class LyricsController(context: Context, private val scope: CoroutineScope) {

    private val repository = LyricsRepository(context)

    private val _state = MutableStateFlow<LyricsState>(LyricsState.Loading)
    val state: StateFlow<LyricsState> = _state.asStateFlow()

    private val _search = MutableStateFlow(LyricsSearch())
    val search: StateFlow<LyricsSearch> = _search.asStateFlow()

    private var loadedKey: String? = null
    private var loadJob: Job? = null
    private var searchJob: Job? = null

    /** Shows lyrics for [item]: from the cache unless [refresh] is set, otherwise from online. */
    fun load(item: QueueItem, refresh: Boolean = false) {
        val key = keyOf(item)
        val current = _state.value
        if (!refresh && key == loadedKey && (current is LyricsState.Found || loadJob?.isActive == true)) return

        loadJob?.cancel()
        loadedKey = key
        _state.value = LyricsState.Loading
        loadJob = scope.launch {
            _state.value = try {
                val saved = if (refresh) null else repository.cached(key)
                if (saved != null) LyricsState.Found(saved) else fetch(item, key)
            } catch (e: IOException) {
                LyricsState.Failed
            } catch (e: JSONException) {
                LyricsState.Failed
            }
        }
    }

    private suspend fun fetch(item: QueueItem, key: String): LyricsState {
        val seconds = (item.durationMs / 1000).toInt()
        // Several versions often match; prefer the one closest in length to the local file.
        val best = repository.search(item.title, item.knownArtist)
            .minByOrNull { abs(it.durationSec - seconds) }
            ?: return LyricsState.NotFound
        repository.save(key, best.lyrics)
        return LyricsState.Found(best.lyrics)
    }

    fun searchManually(title: String, artist: String) {
        searchJob?.cancel()
        _search.value = LyricsSearch(loading = true)
        searchJob = scope.launch {
            _search.value = try {
                LyricsSearch(results = repository.search(title.trim(), artist.trim()))
            } catch (e: IOException) {
                LyricsSearch(failed = true)
            } catch (e: JSONException) {
                LyricsSearch(failed = true)
            }
        }
    }

    fun resetSearch() {
        searchJob?.cancel()
        _search.value = LyricsSearch()
    }

    /** Uses a manually picked result for [item] and remembers it. */
    fun choose(item: QueueItem, match: LyricsMatch) {
        val key = keyOf(item)
        loadJob?.cancel()
        loadedKey = key
        _state.value = LyricsState.Found(match.lyrics)
        scope.launch { repository.save(key, match.lyrics) }
    }

    private fun keyOf(item: QueueItem) = "${item.title}\n${item.artist}\n${item.durationMs / 1000}"
}
