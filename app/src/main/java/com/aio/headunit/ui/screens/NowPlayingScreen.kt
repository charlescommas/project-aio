package com.aio.headunit.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.saveable.rememberSaveable
import com.aio.headunit.lyrics.LyricsController
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.aio.headunit.R
import com.aio.headunit.playback.PlayerController
import com.aio.headunit.playback.PlayerUiState
import com.aio.headunit.ui.components.AudaIcon
import com.aio.headunit.ui.components.formatTime
import com.aio.headunit.ui.theme.AudaColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    positionMs: Long,
    player: PlayerController,
    onClose: () -> Unit,
    onOpenQueue: () -> Unit,
    lyrics: LyricsController,
    modifier: Modifier = Modifier,
) {
    var showLyrics by rememberSaveable { mutableStateOf(false) }

    // Keep the display on while this screen is showing.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    Column(
        modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Close", modifier = Modifier.size(26.dp))
            }
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderTab("Now Playing", selected = !showLyrics) { showLyrics = false }
                Text("|", style = MaterialTheme.typography.bodyMedium, color = AudaColors.Outline)
                HeaderTab("Lyrics", selected = showLyrics) { showLyrics = true }
            }
            IconButton(onClick = onOpenQueue) {
                AudaIcon(R.drawable.ic_queue_music, "Queue", Modifier.size(20.dp))
            }
        }

        val current = state.current
        val scope = rememberCoroutineScope()
        val offset = remember { Animatable(0f) }
        var widthPx by remember { mutableFloatStateOf(1f) }

        // Art + title/artist: drag left for next song, right for previous.
        if (showLyrics) LyricsPanel(current, lyrics, Modifier.weight(1f)) else Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(current != null) {
                    if (current == null) return@pointerInput
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dx ->
                            change.consume()
                            scope.launch { offset.snapTo(offset.value + dx) }
                        },
                        onDragEnd = {
                            scope.launch {
                                val threshold = widthPx * 0.25f
                                val x = offset.value
                                if (abs(x) > threshold) {
                                    val dir = if (x < 0) -1f else 1f
                                    offset.animateTo(dir * widthPx, tween(150))
                                    if (dir < 0) player.next() else player.previousSong()
                                    offset.snapTo(-dir * widthPx)
                                    offset.animateTo(0f, tween(220))
                                } else {
                                    offset.animateTo(0f, spring())
                                }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f, spring()) } },
                    )
                }
                .graphicsLayer {
                    translationX = offset.value
                    alpha = 1f - (abs(offset.value) / widthPx).coerceIn(0f, 1f) * 0.7f
                },
        ) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            ArtPlaceholder()
        }

        Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
            Text(
                current?.title ?: "Nothing playing",
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
            )
            Text(
                current?.artist.orEmpty(),
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
                color = AudaColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        }

        SeekBar(positionMs, state.durationMs, onSeek = player::seekTo)

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = player::toggleShuffle) {
                AudaIcon(
                    R.drawable.ic_shuffle,
                    "Shuffle",
                    Modifier.size(20.dp),
                    tint = if (state.shuffle) AudaColors.Primary else AudaColors.Disabled,
                )
            }
            IconButton(onClick = player::previous, modifier = Modifier.size(48.dp)) {
                AudaIcon(R.drawable.ic_skip_previous, "Previous", Modifier.size(26.dp))
            }
            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(AudaColors.SurfaceHigh),
                contentAlignment = Alignment.Center,
            ) {
                IconButton(onClick = player::togglePlay, modifier = Modifier.fillMaxSize()) {
                    AudaIcon(
                        if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play,
                        if (state.isPlaying) "Pause" else "Play",
                        Modifier.size(32.dp),
                    )
                }
            }
            IconButton(onClick = player::next, modifier = Modifier.size(48.dp)) {
                AudaIcon(R.drawable.ic_skip_next, "Next", Modifier.size(26.dp))
            }
            IconButton(onClick = player::cycleRepeat) {
                AudaIcon(
                    if (state.repeatMode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
                    if (state.repeatMode == Player.REPEAT_MODE_ONE) "Repeat one" else "Repeat all",
                    Modifier.size(20.dp),
                    tint = AudaColors.Primary,
                )
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            SkipButton(forward = false) { player.skip(-10_000) }
            Spacer(Modifier.size(48.dp))
            SkipButton(forward = true) { player.skip(10_000) }
        }
    }
}

@Composable
private fun HeaderTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        color = if (selected) AudaColors.Primary else AudaColors.Muted,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    )
}

@Composable
private fun ArtPlaceholder() {
    Box(
        Modifier
            .fillMaxWidth(0.7f)
            .aspectRatio(1f)
            .border(BorderStroke(1.5.dp, AudaColors.Outline), RoundedCornerShape(28.dp)),
        contentAlignment = Alignment.Center,
    ) {
        AudaIcon(R.drawable.ic_music_note, null, Modifier.size(88.dp), tint = AudaColors.Disabled)
    }
}

/** Seek bar with elapsed / total labels. Holds the thumb locally while dragging. */
@Composable
private fun SeekBar(positionMs: Long, durationMs: Long, onSeek: (Long) -> Unit) {
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(1L)
    val value = dragValue ?: (positionMs.toFloat() / duration).coerceIn(0f, 1f)
    val shown = ((dragValue ?: (positionMs.toFloat() / duration)) * duration).toLong()

    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(formatTime(shown), style = MaterialTheme.typography.labelMedium)
        Slider(
            value = value,
            onValueChange = { dragValue = it },
            onValueChangeFinished = {
                dragValue?.let { onSeek((it * duration).toLong()) }
                dragValue = null
            },
            colors = SliderDefaults.colors(
                thumbColor = AudaColors.Primary,
                activeTrackColor = AudaColors.Primary,
                inactiveTrackColor = AudaColors.Outline,
            ),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp),
        )
        Text(formatTime(durationMs), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun SkipButton(forward: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Box(contentAlignment = Alignment.Center) {
            AudaIcon(
                R.drawable.ic_replay,
                if (forward) "Forward 10 seconds" else "Back 10 seconds",
                Modifier
                    .size(26.dp)
                    .graphicsLayer { scaleX = if (forward) -1f else 1f },
                tint = AudaColors.Muted,
            )
            Text("10", fontSize = 7.sp, fontWeight = FontWeight.Bold, color = AudaColors.Muted, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
