package org.freefsm.android

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

enum class Appearance {
    System, Light, Dark;

    fun isDark(systemDark: Boolean) = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }
}

private val Light = lightColorScheme(
    primary = Color(0xFF00675E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF9FF2E6),
    onPrimaryContainer = Color(0xFF00201D),
    secondary = Color(0xFF405E59),
    secondaryContainer = Color(0xFFCDE8E3),
    onSecondaryContainer = Color(0xFF102F2B),
    surface = Color(0xFFF6FAF9),
    background = Color(0xFFF6FAF9),
    surfaceContainer = Color(0xFFEBF2F0),
    surfaceVariant = Color(0xFFDAE5E2),
    onSurface = Color(0xFF101D1C),
    onSurfaceVariant = Color(0xFF354744),
    outline = Color(0xFF596C68),
    error = Color(0xFFA51B19)
)

private val Dark = darkColorScheme(
    primary = Color(0xFF87DAD1),
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF005049),
    onPrimaryContainer = Color(0xFF9FF2E6),
    secondary = Color(0xFFB1CCC7),
    secondaryContainer = Color(0xFF344C48),
    onSecondaryContainer = Color(0xFFCDE8E3),
    surface = Color(0xFF101D1C),
    background = Color(0xFF101D1C),
    surfaceContainer = Color(0xFF1C2927),
    surfaceVariant = Color(0xFF354744),
    onSurface = Color(0xFFF6FAF9),
    onSurfaceVariant = Color(0xFFCCDAD7),
    outline = Color(0xFF9EB3AF)
)

internal fun freeFsmColors(dark: Boolean) = if (dark) Dark else Light

@Composable
fun FreeFsmTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = freeFsmColors(dark), content = content)
}
