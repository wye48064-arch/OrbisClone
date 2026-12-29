package com.wye.orbis.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val OrbisDarkColorScheme = darkColorScheme(
    primary = SystemBlue,
    onPrimary = Color.White,
    primaryContainer = SystemBlue,
    onPrimaryContainer = Color.White,
    secondary = SystemBlue,
    onSecondary = Color.White,
    secondaryContainer = SurfaceElevatedHigh,
    onSecondaryContainer = LabelPrimary,
    background = PureBlack,
    onBackground = LabelPrimary,
    surface = PureBlack,
    onSurface = LabelPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = LabelSecondary,
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = PureBlack,
    surfaceContainerLow = PureBlack,
    surfaceContainer = PureBlack,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceElevatedHigh,
    outline = Separator,
    outlineVariant = Separator,
    error = SystemRed,
    onError = Color.White,
    scrim = Color.Black,
)

/** Orbis 主题：固定纯黑深色，不跟随系统浅色 */
@Composable
fun OrbisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OrbisDarkColorScheme,
        content = content,
    )
}