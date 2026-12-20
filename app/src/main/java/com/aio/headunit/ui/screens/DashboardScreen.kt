package com.aio.headunit.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aio.headunit.R
import com.aio.headunit.maps.NavUi
import com.aio.headunit.playback.PlayerUiState
import com.aio.headunit.ui.components.AudaIcon
import com.aio.headunit.ui.components.MiniPlayer
import com.aio.headunit.ui.theme.AudaColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Home screen: big touch tiles for each app, clock, speedometer, oil reminder and the current song. */
@Composable
fun DashboardScreen(
    nav: NavUi,
    player: PlayerUiState,
    positionMs: Long,
    onMusic: () -> Unit,
    onNowPlaying: () -> Unit,
    onMaps: () -> Unit,
    onTogglePlay: () -> Unit,
    onCycleTheme: () -> Unit,
    onOilInterval: (Int) -> Unit,
    onOilReset: () -> Unit,
    onUseInternet: (Boolean) -> Unit,
) {
    var showOil by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(clockText("HH:mm"), fontSize = 52.sp, fontWeight = FontWeight.Bold)
                Text(clockText("EEEE, d MMMM"), style = MaterialTheme.typography.bodyLarge, color = AudaColors.Muted)
            }
            Chip("Map: ${nav.themeMode.label}", onCycleTheme)
            Speedometer(nav.speedKmh, Modifier.padding(start = 16.dp))
        }
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Tile("Music", R.drawable.ic_music_note, Modifier.weight(1f), onMusic)
            Tile("Maps", R.drawable.ic_map, Modifier.weight(1f), onMaps)
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OilCard(nav, Modifier.weight(1f)) { showOil = true }
            Box(Modifier.weight(1.4f)) {
                MiniPlayer(
                    state = player,
                    positionMs = positionMs,
                    onOpen = onNowPlaying,
                    onTogglePlay = onTogglePlay,
                    modifier = Modifier.padding(0.dp),
                )
            }
        }
    }
    if (showOil) {
        OilDialog(nav, onOilInterval, onOilReset, onUseInternet) { showOil = false }
    }
}

@Composable
private fun Chip(text: String, onClick: () -> Unit) {
    Text(
        text,
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(AudaColors.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        fontSize = 18.sp,
    )
}

/** Round gauge for the GPS speed, 0 to 180 km/h. */
@Composable
private fun Speedometer(kmh: Float, modifier: Modifier = Modifier) {
    val track = AudaColors.Outline
    val fill = if (kmh > 110f) Color(0xFFE53935) else Color.White
    Box(modifier.size(128.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(8.dp)) {
            val stroke = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round)
            drawArc(track, 135f, 270f, false, style = stroke)
            val sweep = 270f * (kmh / 180f).coerceIn(0f, 1f)
            if (sweep > 0.5f) drawArc(fill, 135f, sweep, false, style = stroke)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${kmh.toInt()}", fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Text("km/h", fontSize = 13.sp, color = AudaColors.Muted)
        }
    }
}

@Composable
private fun OilCard(nav: NavUi, modifier: Modifier, onClick: () -> Unit) {
    val left = nav.oilRemainingKm
    val color = when {
        left < 0 -> Color(0xFFE53935)
        left < 500 -> Color(0xFFFFA726)
        else -> Color.White
    }
    Column(
        modifier
            .height(72.dp)
            .clip(RoundedCornerShape(36.dp))
            .background(AudaColors.Surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            if (left < 0) "Oil change overdue" else "Oil change in",
            fontSize = 14.sp,
            color = AudaColors.Muted,
        )
        Text(
            "${kotlin.math.abs(left).toInt()} km",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}

@Composable
private fun OilDialog(
    nav: NavUi,
    onInterval: (Int) -> Unit,
    onReset: () -> Unit,
    onUseInternet: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Close", fontSize = 18.sp) } },
        title = { Text("Oil change & settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Distance driven (GPS): ${nav.odometerKm.toInt()} km", color = AudaColors.Muted)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Change every", fontSize = 18.sp)
                    TextButton(onClick = { onInterval(nav.oilIntervalKm - 500) }) { Text("-500", fontSize = 20.sp) }
                    Text("${nav.oilIntervalKm} km", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { onInterval(nav.oilIntervalKm + 500) }) { Text("+500", fontSize = 20.sp) }
                }
                TextButton(onClick = onReset) { Text("Oil changed - start counting again", fontSize = 18.sp) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Switch(checked = nav.useInternet, onCheckedChange = onUseInternet)
                    Text(
                        "Use internet when available\n(online search and routes outside the offline map)",
                        fontSize = 15.sp,
                    )
                }
            }
        },
    )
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
