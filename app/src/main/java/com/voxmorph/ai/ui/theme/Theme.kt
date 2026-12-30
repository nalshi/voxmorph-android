package com.voxmorph.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object VoxColors {
    val Obsidian = Color(0xFF0B0D14)
    val CardSurface = Color(0xFF141824)
    val CardSurfaceElevated = Color(0xFF1B2030)
    val Stroke = Color(0xFF272E44)
    val Violet = Color(0xFFA855F7)
    val Pink = Color(0xFFEC4899)
    val Cyan = Color(0xFF22D3EE)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
}

private val DarkScheme = darkColorScheme(
    primary = VoxColors.Pink,
    secondary = VoxColors.Violet,
    tertiary = VoxColors.Cyan,
    background = VoxColors.Obsidian,
    surface = VoxColors.CardSurface,
    surfaceVariant = VoxColors.CardSurfaceElevated,
    onPrimary = Color.White,
    onSecondary = Color.White,
    onBackground = VoxColors.TextPrimary,
    onSurface = VoxColors.TextPrimary,
    onSurfaceVariant = VoxColors.TextSecondary,
    outline = VoxColors.Stroke
)

@Composable
fun VoxMorphTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        content = content
    )
}
