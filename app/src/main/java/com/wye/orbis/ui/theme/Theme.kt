package com.wye.orbis.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.neoruaa.glasmio.core.GlasmioTheme

val OrbisDarkColorScheme = darkColorScheme(
    primary = SystemBlue,
    onPrimary = Color.White,
    primaryContainer = SystemBlue,
    onPrimaryContainer = PureBlack,
    secondary = SystemBlue,
    onSecondary = PureBlack,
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
    surfaceContainer = SurfaceElevated,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceElevatedHigh,
    outline = Separator,
    outlineVariant = HairlineRule,
    error = SystemRed,
    onError = Color.White,
    scrim = Color.Black,
)

/** 深色玻璃控件与 Material 控件共享系统蓝和中性灰。 */
@Composable
fun OrbisTheme(content: @Composable () -> Unit) {
    GlasmioTheme(
        isDark = true,
        colorScheme = OrbisDarkColorScheme,
    ) {
        MaterialTheme(
            colorScheme = OrbisDarkColorScheme,
            content = content,
        )
    }
}
