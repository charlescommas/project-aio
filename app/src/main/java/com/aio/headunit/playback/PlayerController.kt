package com.aio.headunit.playback

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.aio.headunit.data.Song
import com.aio.headunit.data.UNKNOWN_ARTIST
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class QueueItem(
    val key: String,
    /** Position in the player's underlying playlist (differs from display order when shuffled). */
    val index: Int,
    val title: String,
    val artist: String,
    val durationMs: Long,
)

data class PlayerUiState(
    val queue: List<QueueItem> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val durationMs: Long = 0L,
) {
    val current: QueueItem? get() = queue.getOrNull(currentIndex)
}

/**
 * Thin wrapper over a [MediaController] connected to [PlaybackService].
 * Exposes the player as flows; elapsed position is a separate flow so it
 * can tick without recomposing everything that reads [state].
 */
class PlayerController(context: Context) {

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private var controller: MediaController? = null
    private val future: ListenableFuture<MediaController>

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync()
    }

    private val ticker = object : Runnable {
        override fun run() {
            val c = controller ?: return
            _position.value = c.currentPosition.coerceAtLeast(0L)
            if (c.isPlaying) main.postDelayed(this, TICK_MS)
        }
    }

    init {
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener({
            controller = runCatching { future.get() }.getOrNull()?.also {
                it.addListener(listener)
                sync()
            }
        }, ContextCompat.getMainExecutor(appContext))
    }

    private fun sync() {
        val c = controller ?: return
        val shuffle = c.shuffleModeEnabled
        // Walk the timeline in playback order so the queue reflects shuffle.
        val timeline = c.currentTimeline
        val order = ArrayList<Int>()
        if (!timeline.isEmpty) {
            var i = timeline.getFirstWindowIndex(shuffle)
            while (i != C.INDEX_UNSET) {
                order += i
                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, shuffle)
            }
        }
        val items = order.map { c.getMediaItemAt(it).toQueueItem(it) }
        val index = items.indexOfFirst { it.index == c.currentMediaItemIndex }
        val duration = c.duration.takeIf { it != C.TIME_UNSET && it > 0 }
            ?: items.getOrNull(index)?.durationMs
            ?: 0L
        _state.value = PlayerUiState(
            queue = items,
            currentIndex = index,
            isPlaying = c.isPlaying,
            shuffle = shuffle,
            repeatMode = c.repeatMode,
            durationMs = duration,
        )
        main.removeCallbacks(ticker)
        ticker.run()
    }

    // --- Queue ---------------------------------------------------------------

    /** Replaces the queue with [songs] and starts playing [startIndex]. */
    fun playSongs(songs: List<Song>, startIndex: Int) {
        val c = controller ?: return
        c.setMediaItems(songs.map { it.toMediaItem() }, startIndex, 0L)
        c.prepare()
        c.play()
    }

    fun addToQueue(song: Song) {
        val c = controller ?: return
        val wasEmpty = c.mediaItemCount == 0
        c.addMediaItem(song.toMediaItem())
        if (wasEmpty) c.prepare()
    }

    fun playNext(song: Song) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            addToQueue(song)
        } else {
            c.addMediaItem(c.currentMediaItemIndex + 1, song.toMediaItem())
        }
    }

    fun removeAt(index: Int) {
        controller?.removeMediaItem(index)
    }

    fun move(from: Int, to: Int) {
        controller?.moveMediaItem(from, to)
    }

    fun clearQueue() {
        controller?.run {
            stop()
            clearMediaItems()
        }
    }

    fun playAt(index: Int) {
        val c = controller ?: return
        c.seekTo(index, 0L)
        c.prepare()
        c.play()
    }

    // --- Transport -----------------------------------------------------------

    fun togglePlay() {
        val c = controller ?: return
        if (c.isPlaying) {
            c.pause()
        } else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() {
        controller?.seekToNext()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    /** Always jumps to the previous song (unlike [previous], which may restart the current one). */
    fun previousSong() {
        controller?.seekToPreviousMediaItem()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _position.value = ms
    }

    fun skip(deltaMs: Long) {
        val c = controller ?: return
        val limit = if (c.duration == C.TIME_UNSET) Long.MAX_VALUE else c.duration
        seekTo((c.currentPosition + deltaMs).coerceIn(0L, limit))
    }

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun setShuffle(enabled: Boolean) {
        controller?.shuffleModeEnabled = enabled
    }

    /** Toggles between Repeat All and Repeat One. */
    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = if (it.repeatMode == Player.REPEAT_MODE_ONE) {
                Player.REPEAT_MODE_ALL
            } else {
                Player.REPEAT_MODE_ONE
            }
        }
    }

    fun release() {
        main.removeCallbacks(ticker)
        controller?.removeListener(listener)
        MediaController.releaseFuture(future)
        controller = null
    }

    private fun Song.toMediaItem(): MediaItem =
        MediaItem.Builder()
            .setMediaId(UUID.randomUUID().toString()) // unique per queue entry, so duplicates are allowed
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(artist)
                    .setDurationMs(durationMs)
                    .setIsPlayable(true)
                    .build(),
            )
            .build()

    private fun MediaItem.toQueueItem(index: Int) = QueueItem(
        key = mediaId,
        index = index,
        title = mediaMetadata.title?.toString() ?: "Unknown title",
        artist = mediaMetadata.artist?.toString() ?: UNKNOWN_ARTIST,
        durationMs = mediaMetadata.durationMs ?: 0L,
    )

    private companion object {
        const val TICK_MS = 500L
    }
}
