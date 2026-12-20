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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aio.headunit.R
import com.aio.headunit.playback.PlayerUiState
import com.aio.headunit.ui.components.AudaIcon
import com.aio.headunit.ui.components.MiniPlayer
import com.aio.headunit.ui.theme.AudaColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Home screen: big touch tiles for each app, a clock, and the current song along the bottom. */
@Composable
fun DashboardScreen(
    player: PlayerUiState,
    positionMs: Long,
    onMusic: () -> Unit,
    onNowPlaying: () -> Unit,
    onMaps: () -> Unit,
    onTogglePlay: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(clockText("HH:mm"), fontSize = 56.sp, fontWeight = FontWeight.Bold)
                Text(clockText("EEEE, d MMMM"), style = MaterialTheme.typography.bodyLarge, color = AudaColors.Muted)
            }
        }
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Tile("Music", R.drawable.ic_music_note, Modifier.weight(1f), onMusic)
            Tile("Maps", R.drawable.ic_map, Modifier.weight(1f), onMaps)
        }
        MiniPlayer(
            state = player,
            positionMs = positionMs,
            onOpen = onNowPlaying,
            onTogglePlay = onTogglePlay,
            modifier = Modifier.padding(0.dp),
        )
    }
}

@Composable
private fun Tile(label: String, icon: Int, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(28.dp))
            .background(AudaColors.Surface)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AudaIcon(icon, null, Modifier.size(96.dp))
            Text(label, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Re-reads the clock every few seconds; the format is rebuilt each time so locale changes apply. */
@Composable
private fun clockText(pattern: String): String {
    val now by produceState(Date()) {
        while (true) {
            value = Date()
            delay(5_000)
        }
    }
    return SimpleDateFormat(pattern, Locale.getDefault()).format(now)
}
