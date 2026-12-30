package com.wye.orbis.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.neoruaa.glasmio.core.GlasmioTheme

val OrbisDarkColorScheme = darkColorScheme(
    primary = SignalVermilion,
    onPrimary = PureBlack,
    primaryContainer = SignalVermilion,
    onPrimaryContainer = PureBlack,
    secondary = AnnotationGold,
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

/**
 * Orbis 主题：以官网深黑出版物色板（#080809 / #F5F4EF / #FF4D26）为全局令牌，
 * 首页局部叠用 [HomeGlassBlue] 与 Apple 液态玻璃质感；Glasmio 玻璃令牌保持深色。
 */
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
