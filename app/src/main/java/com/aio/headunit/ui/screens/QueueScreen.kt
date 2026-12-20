package com.aio.headunit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.aio.headunit.R
import com.aio.headunit.playback.PlayerController
import com.aio.headunit.playback.PlayerUiState
import com.aio.headunit.ui.components.AudaIcon
import com.aio.headunit.ui.components.NoteCircle
import com.aio.headunit.ui.components.OverflowMenu
import com.aio.headunit.ui.components.SongRow
import com.aio.headunit.ui.theme.AudaColors

private val RowHeight = 72.dp

@Composable
fun QueueScreen(
    state: PlayerUiState,
    player: PlayerController,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().statusBarsPadding()) {
        Text(
            "Queue",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (state.queue.isEmpty()) "0 songs" else "${state.currentIndex + 1}/${state.queue.size}",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = player::toggleShuffle) {
                AudaIcon(
                    R.drawable.ic_shuffle,
                    "Shuffle",
                    tint = if (state.shuffle) AudaColors.Primary else AudaColors.Disabled,
                )
            }
            IconButton(onClick = player::clearQueue, enabled = state.queue.isNotEmpty()) {
                Icon(Icons.Filled.Delete, contentDescription = "Clear queue")
            }
        }

        if (state.queue.isEmpty()) {
            Hint("Queue is empty")
        } else {
            QueueList(state, player)
        }
    }
}

@Composable
private fun QueueList(state: PlayerUiState, player: PlayerController) {
    val queue by rememberUpdatedState(state.queue)
    val rowPx = with(LocalDensity.current) { RowHeight.toPx() }
    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    LazyColumn(Modifier.fillMaxSize()) {
        itemsIndexed(state.queue, key = { _, it -> it.key }) { index, item ->
            val active = index == state.currentIndex
            val dragging = draggingKey == item.key

            Box(
                Modifier
                    .zIndex(if (dragging) 1f else 0f)
                    .graphicsLayer { translationY = if (dragging) dragOffset else 0f }
                    .background(if (dragging) AudaColors.Surface else AudaColors.Background),
            ) {
                SongRow(
                    title = item.title,
                    subtitle = item.artist,
                    active = active,
                    onClick = { queue.firstOrNull { it.key == item.key }?.let { player.playAt(it.index) } },
                    leading = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DragHandle(
                                enabled = !state.shuffle,
                                onStart = {
                                    draggingKey = item.key
                                    dragOffset = 0f
                                },
                                onDrag = { dy ->
                                    dragOffset += dy
                                    val from = queue.indexOfFirst { it.key == item.key }
                                    if (dragOffset > rowPx && from < queue.lastIndex) {
                                        player.move(from, from + 1)
                                        dragOffset -= rowPx
                                    } else if (dragOffset < -rowPx && from > 0) {
                                        player.move(from, from - 1)
                                        dragOffset += rowPx
                                    }
                                },
                                onEnd = {
                                    draggingKey = null
                                    dragOffset = 0f
                                },
                            )
                            Box(Modifier.padding(start = 4.dp)) { NoteCircle(52.dp, active) }
                        }
                    },
                    trailing = {
                        OverflowMenu(
                            listOf(
                                "Remove from queue" to {
                                    queue.firstOrNull { it.key == item.key }?.let { player.removeAt(it.index) }
                                },
                            ),
                        )
                    },
                )
                if (active) {
                    Box(
                        Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(AudaColors.Primary)
                            .align(Alignment.CenterStart),
                    )
                }
            }
        }
    }
}

@Composable
private fun DragHandle(enabled: Boolean, onStart: () -> Unit, onDrag: (Float) -> Unit, onEnd: () -> Unit) {
    val start by rememberUpdatedState(onStart)
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    Box(
        Modifier
            .size(width = 40.dp, height = RowHeight)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectDragGestures(
                    onDragStart = { start() },
                    onDrag = { change, amount ->
                        change.consume()
                        drag(amount.y)
                    },
                    onDragEnd = { end() },
                    onDragCancel = { end() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AudaIcon(R.drawable.ic_drag_handle, "Reorder", tint = AudaColors.Muted, modifier = Modifier.alpha(if (enabled) 0.9f else 0.3f))
    }
}
