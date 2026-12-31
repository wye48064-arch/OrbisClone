package com.wye.orbis.ui.theme

import android.content.SharedPreferences
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import io.github.neoruaa.glasmio.core.GlasmioTheme

val accents = listOf("冰川" to Color(0xFF5B8CFF), "靛紫" to Color(0xFF8B6CF6),
    "松石" to Color(0xFF3FB8C9), "珊瑚" to Color(0xFFFF7A6B),
    "琥珀" to Color(0xFFF5A623), "薄荷" to Color(0xFF4FBF8F))

data class Appearance(val mode: Int, val monet: Boolean, val accent: Int, val compactBar: Boolean, val start: Int, val hideMiniInLibraries: Boolean = false,
    val fluid: Boolean = true, val audioStart: Int = 0, val restartPrevious: Boolean = true)
val LocalAppearance = compositionLocalOf { Appearance(0, false, 0, true, 0) }
val LocalDark = compositionLocalOf { true }

private fun SharedPreferences.readAppearance() = Appearance(
    getInt("home", 0).coerceIn(0, 2), getBoolean("monet", false),
    getInt("accent", 0).coerceIn(accents.indices), getBoolean("compact", true), getInt("start", 0),
    getBoolean("hideMiniInLibraries", false), getBoolean("fluid", true),
    getInt("audioStart", 0).coerceIn(0, 2), getBoolean("restartPrevious", true)
)

@Composable
fun OrbisTheme(content: @Composable () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("appearance", 0)
    var choice by remember(prefs) { mutableStateOf(prefs.readAppearance()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, _ -> choice = p.readAppearance() }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val dark = if (choice.mode == 0) isSystemInDarkTheme() else choice.mode == 2
    CompositionLocalProvider(LocalAppearance provides choice) { OrbisPalette(dark, content) }
}

@Composable
fun OrbisPalette(dark: Boolean, content: @Composable () -> Unit) {
    val choice = LocalAppearance.current
    val accent = if (choice.monet) accents[choice.accent].second else if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)
    val scheme = remember(dark, accent) {
        val bg = if (dark) Color(0xFF090B10) else Color.White
        val fg = if (dark) Color(0xFFF5F7FB) else Color(0xFF12151B)
        val card = if (dark) Color(0xFF1C2029) else Color(0xFFF5F5F7)
        val sub = if (dark) Color(0xFF9AA4B5) else Color(0xFF606B7D)
        val rule = if (dark) Color(0xFF2C323E) else Color(0xFFD6DCE8)
        (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = accent, secondary = accent, onPrimary = Color.White, onSecondary = Color.White,
            primaryContainer = accent.copy(if (dark) .18f else .14f), onPrimaryContainer = fg,
            secondaryContainer = card, onSecondaryContainer = fg,
            background = bg, onBackground = fg, surface = bg, onSurface = fg,
            surfaceVariant = card, onSurfaceVariant = sub, surfaceTint = Color.Transparent,
            surfaceContainerLowest = bg, surfaceContainerLow = bg, surfaceContainer = card,
            surfaceContainerHigh = card, surfaceContainerHighest = if (dark) Color(0xFF282D37) else Color(0xFFF7F9FE),
            outline = rule, outlineVariant = fg.copy(.2f), error = SystemRed, onError = Color.White
        )
    }
    CompositionLocalProvider(LocalDark provides dark) {
        GlasmioTheme(isDark = dark, colorScheme = scheme) { MaterialTheme(colorScheme = scheme, content = content) }
    }
}
