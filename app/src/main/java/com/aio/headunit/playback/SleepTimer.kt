package com.aio.headunit.playback

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Pauses playback after a delay, fading out over the last [FADE_MS].
 *
 * It lives next to the player in [PlaybackService] (same process as the UI), so it keeps
 * counting when the app is in the background or the screen is off. The service holds a
 * wake lock while music plays, which is when the timer matters.
 */
object SleepTimer {

    private const val FADE_MS = 10_000L
    private const val FADE_STEP_MS = 250L

    private val main = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null

    private val _endsAt = MutableStateFlow<Long?>(null)

    /** When the music will be silent, in [SystemClock.elapsedRealtime] time; null if no timer. */
    val endsAt: StateFlow<Long?> = _endsAt.asStateFlow()

    private val playListener = object : Player.Listener {
        // The phone may have slept while paused, so a missed deadline is checked when music resumes.
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val end = _endsAt.value ?: return
            if (isPlaying && SystemClock.elapsedRealtime() >= end) finish()
        }
    }

    private val startFade = Runnable { fadeStep(FADE_MS) }

    fun attach(player: ExoPlayer) {
        this.player = player
        player.addListener(playListener)
    }

    fun detach() {
        cancel()
        player?.removeListener(playListener)
        player = null
    }

    fun start(minutes: Int) {
        if (minutes <= 0) return
        cancel()
        val duration = minutes * 60_000L
        _endsAt.value = SystemClock.elapsedRealtime() + duration
        main.postDelayed(startFade, (duration - FADE_MS).coerceAtLeast(0L))
    }

    fun cancel() {
        main.removeCallbacksAndMessages(null)
        player?.volume = 1f
        _endsAt.value = null
    }

    private fun fadeStep(remainingMs: Long) {
        val p = player ?: return cancel()
        if (remainingMs <= 0L || !p.isPlaying) return finish()
        p.volume = remainingMs.toFloat() / FADE_MS
        main.postDelayed({ fadeStep(remainingMs - FADE_STEP_MS) }, FADE_STEP_MS)
    }

    private fun finish() {
        player?.pause()
        cancel() // also restores full volume for the next time music plays
    }
}
