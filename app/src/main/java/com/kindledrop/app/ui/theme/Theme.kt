package com.kindledrop.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Warm parchment & ink palette inspired by e-readers
val Terracotta = Color(0xFFC05A2B)
val TerracottaDark = Color(0xFFE07A4D)
val ParchmentBg = Color(0xFFF7F4EE)
val ParchmentCard = Color(0xFFFFFDF9)
val ParchmentVariant = Color(0xFFEEE9DF)
val InkPrimary = Color(0xFF1E1D1A)
val InkMuted = Color(0xFF6B655B)
val InkOutline = Color(0xFFD6CEC0)
val SageSuccess = Color(0xFF2F6F4E)
val CrimsonError = Color(0xFFB33A2B)

val NightBg = Color(0xFF161513)
val NightCard = Color(0xFF211F1C)
val NightVariant = Color(0xFF2B2824)
val NightText = Color(0xFFF2ECE1)
val NightMuted = Color(0xFFA9A093)
val NightOutline = Color(0xFF3E3A33)

private val LightColors = lightColorScheme(
    primary = Terracotta,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF6DFD4),
    onPrimaryContainer = Color(0xFF4A1E0A),
    secondary = Color(0xFF5D574B),
    onSecondary = Color.White,
    background = ParchmentBg,
    onBackground = InkPrimary,
    surface = ParchmentCard,
    onSurface = InkPrimary,
    surfaceVariant = ParchmentVariant,
    onSurfaceVariant = InkMuted,
    outline = InkOutline,
    error = CrimsonError,
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = TerracottaDark,
    onPrimary = Color(0xFF2B1004),
    primaryContainer = Color(0xFF572914),
    onPrimaryContainer = Color(0xFFF8DFD3),
    secondary = Color(0xFFC7BFB1),
    onSecondary = Color(0xFF26231D),
    background = NightBg,
    onBackground = NightText,
    surface = NightCard,
    onSurface = NightText,
    surfaceVariant = NightVariant,
    onSurfaceVariant = NightMuted,
    outline = NightOutline,
    error = Color(0xFFEF7E6E),
    onError = Color(0xFF3B0B05)
)

@Composable
fun KindleDropTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    MaterialTheme(
        colorScheme = colors,
        content = content
    )
}
