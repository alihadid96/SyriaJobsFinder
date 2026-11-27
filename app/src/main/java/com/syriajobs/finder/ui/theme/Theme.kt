package com.syriajobs.finder.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Green = Color(0xFF0B4D3A)
val GreenLight = Color(0xFF6FCBA6)
val Navy = Color(0xFF14294B)
val NavyLight = Color(0xFFA9C1EC)
val Gold = Color(0xFFC9A227)
val Gray = Color(0xFFF4F6F8)

val StatusGreen = Color(0xFF1E8E5A)
val StatusOrange = Color(0xFFD9822B)
val StatusRed = Color(0xFFC0392B)
val StatusGray = Color(0xFF7A869A)

private val Light = lightColorScheme(
    primary = Green, onPrimary = Color.White,
    primaryContainer = Color(0xFFD3EFE3), onPrimaryContainer = Color(0xFF00281C),
    secondary = Navy, onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE4F5), onSecondaryContainer = Navy,
    tertiary = Gold, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF7EBC4), onTertiaryContainer = Color(0xFF3D2F00),
    background = Gray, onBackground = Color(0xFF1A1C1E),
    surface = Color.White, onSurface = Color(0xFF1A1C1E),
    surfaceVariant = Color(0xFFE7ECEF), onSurfaceVariant = Color(0xFF4A5560),
    surfaceContainer = Color.White, surfaceContainerLow = Color.White, surfaceContainerHigh = Color(0xFFF0F3F5),
    outline = Color(0xFFC3CBD2), outlineVariant = Color(0xFFE1E6EA),
)

private val Dark = darkColorScheme(
    primary = GreenLight, onPrimary = Color(0xFF003827),
    primaryContainer = Color(0xFF0F5A44), onPrimaryContainer = Color(0xFFD3EFE3),
    secondary = NavyLight, onSecondary = Color(0xFF0C1E3A),
    secondaryContainer = Color(0xFF23395F), onSecondaryContainer = Color(0xFFDCE4F5),
    tertiary = Color(0xFFE3C35A), onTertiary = Color(0xFF3D2F00),
    tertiaryContainer = Color(0xFF574400), onTertiaryContainer = Color(0xFFF7EBC4),
    background = Color(0xFF0F1418), onBackground = Color(0xFFE2E6E9),
    surface = Color(0xFF171D22), onSurface = Color(0xFFE2E6E9),
    surfaceVariant = Color(0xFF252D33), onSurfaceVariant = Color(0xFFB9C3CB),
    surfaceContainer = Color(0xFF171D22), surfaceContainerLow = Color(0xFF171D22), surfaceContainerHigh = Color(0xFF1F262C),
    outline = Color(0xFF56616A), outlineVariant = Color(0xFF2E373E),
)

@Composable
fun SyriaJobsTheme(theme: String, content: @Composable () -> Unit) {
    val dark = when (theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
}
