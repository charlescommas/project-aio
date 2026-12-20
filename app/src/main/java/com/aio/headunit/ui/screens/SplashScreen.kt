package com.aio.headunit.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.aio.headunit.R
import com.aio.headunit.ui.components.AudaIcon
import com.aio.headunit.ui.theme.AudaColors
import kotlinx.coroutines.delay

private const val HOLD_MS = 2_000L
private const val SLIDE_MS = 450

/** Drawn over the app: holds for two seconds, then slides up out of view. */
@Composable
fun SplashOverlay() {
    // Saveable so rotating the phone doesn't replay it.
    var visible by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (visible) {
            delay(HOLD_MS)
            visible = false
        }
    }

    AnimatedVisibility(
        visible = visible,
        exit = slideOutVertically(tween(SLIDE_MS, easing = FastOutSlowInEasing)) { height -> -height },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(AudaColors.Background)
                .pointerInput(Unit) { detectTapGestures { } }, // block taps on the app underneath
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AudaIcon(R.drawable.ic_music_note, null, Modifier.size(72.dp))
            Text("Head Unit", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
        }
    }
}
