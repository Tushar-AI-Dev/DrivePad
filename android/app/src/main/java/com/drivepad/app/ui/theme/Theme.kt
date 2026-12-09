package com.drivepad.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object DrivePadColors {
    val BgPrimary = Color(0xFF0B0E14)
    val BgCard = Color(0xFF141923)
    val BgElevated = Color(0xFF1D2433)
    val BorderSubtle = Color(0x1FFFFFFF)

    val AccentCyan = Color(0xFF2EC7F5)
    val AccentAmber = Color(0xFFF5A623)
    val AccentGreen = Color(0xFF32D583)
    val AccentRed = Color(0xFFF2555A)

    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFFB0BAC9)
    val TextMuted = Color(0xFF738096)
}

private val DarkScheme = darkColorScheme(
    primary = DrivePadColors.AccentCyan,
    onPrimary = Color(0xFF06131A),
    secondary = DrivePadColors.AccentAmber,
    tertiary = DrivePadColors.AccentGreen,
    background = DrivePadColors.BgPrimary,
    surface = DrivePadColors.BgCard,
    surfaceVariant = DrivePadColors.BgElevated,
    onBackground = DrivePadColors.TextPrimary,
    onSurface = DrivePadColors.TextPrimary,
    onSurfaceVariant = DrivePadColors.TextSecondary,
    error = DrivePadColors.AccentRed
)

@Composable
fun DrivePadTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
