package com.wye.orbis.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

val PureBlack: Color @Composable get() = MaterialTheme.colorScheme.background

val SurfaceElevated: Color @Composable get() = MaterialTheme.colorScheme.surfaceVariant

val SurfaceElevatedHigh: Color @Composable get() = MaterialTheme.colorScheme.surfaceContainerHighest

val LabelPrimary: Color @Composable get() = MaterialTheme.colorScheme.onBackground

val LabelSecondary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

val LabelTertiary: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant.copy(.84f)

val BodyText: Color @Composable get() = MaterialTheme.colorScheme.onBackground.copy(.84f)

val Separator: Color @Composable get() = MaterialTheme.colorScheme.outline

val HairlineRule: Color @Composable get() = MaterialTheme.colorScheme.outlineVariant

val GridHairline = Color(0x0FFFFFFF)

val SignalVermilion = Color(0xFFFF4D26)

val AnnotationGold = Color(0xFFE5D3B3)

val SystemBlue: Color @Composable get() = MaterialTheme.colorScheme.primary

val HomeGlassBlue: Color @Composable get() = MaterialTheme.colorScheme.primary

val HomeGlassRim = Color(0x28FFFFFF)

val HomeGlassFill = Color(0x14FFFFFF)

val SystemRed = Color(0xFFFF453A)

// ---------------------------------------------------------------------------
// 纸色档案令牌（--paper / --cell / --ink，用于书库「继续阅读」与档案卡片）
// ---------------------------------------------------------------------------
val PaperBg = Color(0xFFF6F5F0)
val PaperCell = Color(0xFFFCFBF8)
val PaperRaised = Color(0xFFEFECE5)
val PaperInk = Color(0xFF0C0C0D)
val PaperBody = Color(0xFF45433F)
val PaperStone = Color(0xFF63615B)
val PaperLine = Color(0x1C0F0F10)
val PaperRule = Color(0x3D0F0F10)
val PaperSignalText = Color(0xFFAF3119)
