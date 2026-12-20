package com.aio.headunit.ui.theme

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Flat, monochrome palette. No gradients, no accent colors. */
object AudaColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF141414)      // search field, mini player, chips
    val SurfaceHigh = Color(0xFF222222)  // note circles, play button
    val Outline = Color(0xFF3A3A3A)      // art frame, slider track
    val Primary = Color(0xFFFFFFFF)
    val Muted = Color(0xFF9A9A9A)
    val Disabled = Color(0xFF6A6A6A)
}

private val AudaColorScheme = darkColorScheme(
    primary = AudaColors.Primary,
    onPrimary = Color.Black,
    background = AudaColors.Background,
    onBackground = AudaColors.Primary,
    surface = AudaColors.Background,
    onSurface = AudaColors.Primary,
    surfaceVariant = AudaColors.SurfaceHigh,
    onSurfaceVariant = AudaColors.Muted,
    outline = AudaColors.Outline,
    surfaceContainer = AudaColors.SurfaceHigh, // dropdown menus
)

private val AudaTypography = Typography(
    titleLarge = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun AudaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = AudaColorScheme, typography = AudaTypography) {
        // Surface supplies the default content color; without it text is black on black.
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = AudaColors.Background,
            contentColor = AudaColors.Primary,
            content = content,
        )
    }
}
