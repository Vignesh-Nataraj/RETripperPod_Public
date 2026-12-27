package com.retripperpod.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFFF5252),
    secondary = Color(0xFFFF5252),
    background = Color(0xFF121212),
    surface = Color(0xFF1E1E1E),
    error = Color(0xFFF44336),
    onPrimary = Color(0xFFFFFFFF),
    onSecondary = Color(0xFFFFFFFF),
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFFFFFFF),
    onError = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD32F2F),
    secondaryContainer = Color(0xFFD32F2F),
    surfaceContainer = Color(0xFF2C2C2C),
    surfaceContainerHigh = Color(0xFF3A3A3A),
    inverseSurface = Color(0xFF121212),
    inverseOnSurface = Color(0xFFFFFFFF),
    inversePrimary = Color(0xFFFF5252),
    surfaceDim = Color(0xFF0B0B0B),
    surfaceBright = Color(0xFF2C2C2C),
    surfaceContainerLowest = Color(0xFF0B0B0B),
    surfaceContainerLow = Color(0xFF1A1A1A)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFFD32F2F),
    secondary = Color(0xFFD32F2F),
    background = Color(0xFFF5F5F5),
    surface = Color(0xFFFFFFFF),
    error = Color(0xFFD32F2F),
    onPrimary = Color(0xFFFFFFFF),
    onSecondary = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    onSurface = Color(0xFF000000),
    onError = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD32F2F),
    secondaryContainer = Color(0xFFD32F2F),
    surfaceContainer = Color(0xFFF0F0F0),
    surfaceContainerHigh = Color(0xFFE0E0E0),
    inverseSurface = Color(0xFFF5F5F5),
    inverseOnSurface = Color(0xFF000000),
    inversePrimary = Color(0xFFD32F2F),
    surfaceDim = Color(0xFFE0E0E0),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F0F0)
)

@Composable
fun RETripperPodTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    cockpitTheme: String = "Classic",
    content: @Composable () -> Unit
) {
    val base = if (darkTheme) DarkColorScheme else LightColorScheme
    val palette = CockpitStyles.palette(cockpitTheme)
    val lightAccent = when (cockpitTheme) {
        "Iron Man" -> Color(0xFF8A3D12)
        "Batman" -> Color(0xFF725600)
        "Optimus" -> Color(0xFF245BA4)
        else -> Color(0xFFD32F2F)
    }
    val colorScheme = if (cockpitTheme == "Classic") base else base.copy(
        primary = if (darkTheme) palette.accent else lightAccent,
        secondary = if (darkTheme) palette.secondary else lightAccent,
        onPrimary = if (darkTheme) Color(0xFF101010) else Color.White,
        onSecondary = if (darkTheme) Color(0xFF101010) else Color.White,
        primaryContainer = if (darkTheme) palette.gauge else lightAccent,
        onPrimaryContainer = Color.White,
        secondaryContainer = if (darkTheme) palette.panel else lightAccent,
        onSecondaryContainer = Color.White,
        background = if (darkTheme) palette.gauge else lerp(base.background, lightAccent, .06f),
        surface = if (darkTheme) palette.panel else lerp(base.surface, lightAccent, .04f),
        surfaceContainerLowest = if (darkTheme) palette.gauge else base.surfaceContainerLowest,
        surfaceContainerLow = if (darkTheme) palette.gauge else lerp(base.surfaceContainerLow, lightAccent, .05f),
        surfaceContainer = if (darkTheme) palette.panel else lerp(base.surfaceContainer, lightAccent, .07f),
        surfaceContainerHigh = if (darkTheme) lerp(palette.panel, Color.White, .07f) else lerp(base.surfaceContainerHigh, lightAccent, .07f),
        surfaceContainerHighest = if (darkTheme) lerp(palette.panel, Color.White, .12f) else lerp(base.surfaceContainerHighest, lightAccent, .07f),
        onSurfaceVariant = if (darkTheme) Color(0xFFD6DCE6) else Color(0xFF42454D)
    )
    SideEffect {
        // Update status bar color to match theme
    }
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
