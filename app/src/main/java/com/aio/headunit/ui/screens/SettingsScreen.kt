package com.aio.headunit.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import com.aio.headunit.ui.components.WheelPicker
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.aio.headunit.ui.theme.AudaColors

@Composable
fun SettingsScreen(
    includeRecordings: Boolean,
    onIncludeRecordings: (Boolean) -> Unit,
    sleepEndsAt: Long?,
    onStartSleep: (minutes: Int) -> Unit,
    onCancelSleep: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSleepDialog by remember { mutableStateOf(false) }

    // Re-read the clock every few seconds so the remaining time stays current.
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(sleepEndsAt) {
        while (sleepEndsAt != null) {
            now = SystemClock.elapsedRealtime()
            delay(5_000)
        }
    }
    val remainingMs = sleepEndsAt?.let { it - now }?.takeIf { it > 0 }

    Column(modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
            Text("Settings", style = MaterialTheme.typography.titleMedium)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = includeRecordings, role = Role.Switch, onValueChange = onIncludeRecordings)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 16.dp)) {
                Text("Include phone recordings", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Show voice, call and recorder audio in your library",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AudaColors.Muted,
                )
            }
            Switch(
                checked = includeRecordings,
                onCheckedChange = null, // the whole row toggles
                colors = SwitchDefaults.colors(
                    checkedTrackColor = AudaColors.Primary,
                    checkedThumbColor = AudaColors.Background,
                    uncheckedTrackColor = AudaColors.SurfaceHigh,
                    uncheckedThumbColor = AudaColors.Muted,
                    uncheckedBorderColor = AudaColors.Outline,
                ),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clickable { showSleepDialog = true }
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Text("Sleep timer", style = MaterialTheme.typography.bodyLarge)
            Text(
                remainingMs?.let { "Music stops in ${formatRemaining(it)}" } ?: "Off",
                style = MaterialTheme.typography.bodyMedium,
                color = AudaColors.Muted,
            )
        }
    }

    if (showSleepDialog) {
        SleepTimerDialog(
            active = remainingMs != null,
            onStart = {
                onStartSleep(it)
                showSleepDialog = false
            },
            onCancelTimer = {
                onCancelSleep()
                showSleepDialog = false
            },
            onDismiss = { showSleepDialog = false },
        )
    }
}

@Composable
private fun SleepTimerDialog(
    active: Boolean,
    onStart: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    var hours by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(30) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AudaColors.SurfaceHigh,
        titleContentColor = AudaColors.Primary,
        title = { Text("Sleep timer") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WheelPicker(initial = 0, count = 24, onValueChange = { hours = it })
                    Text("h", color = AudaColors.Muted)
                    Spacer(Modifier.width(16.dp))
                    WheelPicker(initial = 30, count = 60, onValueChange = { minutes = it })
                    Text("min", color = AudaColors.Muted)
                }
                Text(
                    "Scroll, or tap the highlighted number to type. Music fades out and pauses at zero.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AudaColors.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (active) {
                    TextButton(onClick = onCancelTimer) { Text("Cancel current timer") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onStart(hours * 60 + minutes) }, enabled = hours * 60 + minutes > 0) {
                Text("Start")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun formatRemaining(ms: Long): String {
    val totalMinutes = ((ms + 59_999) / 60_000).toInt() // round up, so it never shows 0m while running
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}
