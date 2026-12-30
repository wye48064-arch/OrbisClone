package com.wye.orbis.ui.theme

import androidx.compose.ui.graphics.Color

// ---------------------------------------------------------------------------
// Orbis Editorial Obsidian & Paper Design Tokens
// Harmonized from https://orbis.4-ox.com/ (style.css?v=5)
// ---------------------------------------------------------------------------

/** 深色主底（--paper: #080809），比纯黑更柔和有出版物纸墨质感 */
val PureBlack = Color(0xFF080809)

/** 抬升一级表面 / 网格单元格（--cell: #101012） */
val SurfaceElevated = Color(0xFF101012)

/** 再抬升一级表面 / 卡片弹层（--raised: #17171A） */
val SurfaceElevatedHigh = Color(0xFF17171A)

/** 主文字 / 实心胶囊底色（--ink: #F5F4EF） */
val LabelPrimary = Color(0xFFF5F4EF)

/** 次要文字 / 未选中图标 / 十字准星（--stone: #8C8A84） */
val LabelSecondary = Color(0xFF8C8A84)

/** 三级文字 / 弱提示 / 元数据编号 */
val LabelTertiary = Color(0xFF63615B)

/** 正文次级文字（--body: #BCBAB4） */
val BodyText = Color(0xFFBCBAB4)

/** 1px 极细网格分割线（--line: rgba(255,255,255,.10)） */
val Separator = Color(0x1AFFFFFF)

/** 1px 更清晰的容器/描边胶囊线（--rule: rgba(255,255,255,.22)） */
val HairlineRule = Color(0x38FFFFFF)

/** 更轻的背景 4 列网格参考线 */
val GridHairline = Color(0x0FFFFFFF)

/** 官网核心朱红信号色（--signal: #FF4D26），用于书库 / 音库 / 影库 / 设置强调 */
val SignalVermilion = Color(0xFFFF4D26)

/** 批注暖金色（--annotation: #E5D3B3），用于阅读摘录与引文高亮 */
val AnnotationGold = Color(0xFFE5D3B3)

/**
 * 全局强调色桥接：库页（书 / 音 / 影 / 设置）统一走官网朱红 #FF4D26。
 * 首页 Apple 液态玻璃专属蓝色请使用 [HomeGlassBlue]。
 */
val SystemBlue = SignalVermilion

/** 首页专属：Apple 原生液态玻璃系统蓝（仅用于 HomeScreen，与深黑底衔接） */
val HomeGlassBlue = Color(0xFF0A84FF)

/** 首页玻璃边缘微高光 */
val HomeGlassRim = Color(0x28FFFFFF)

/** 首页玻璃内部柔和底色 */
val HomeGlassFill = Color(0x14FFFFFF)

/** 错误 / 警示 */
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
