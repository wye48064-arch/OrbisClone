package com.wye.orbis.ui.settings

/** 设置页的九个二级分组（图标用 Glasmio 的 SfSymbol 系统名） */
enum class SettingsGroup(
    val id: String,
    val title: String,
    val symbolName: String,
) {
    Appearance("appearance", "外观", "paintpalette"),
    Navigation("navigation", "导航", "safari"),
    VideoPlayback("video_playback", "影视播放", "play.rectangle"),
    Reading("reading", "阅读偏好", "book"),
    AudioPlayback("audio_playback", "音频播放", "headphones"),
    Security("security", "安全隐私", "lock"),
    Backup("backup", "数据备份", "icloud.and.arrow.up"),
    Storage("storage", "存储缓存", "internaldrive"),
    About("about", "关于", "info.circle"),
}