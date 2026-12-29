package com.wye.orbis.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.ui.graphics.vector.ImageVector

/** 设置页的九个二级分组 */
enum class SettingsGroup(
    val id: String,
    val title: String,
    val icon: ImageVector,
) {
    Appearance("appearance", "外观", Icons.Outlined.Palette),
    Navigation("navigation", "导航", Icons.Outlined.NearMe),
    VideoPlayback("video_playback", "影视播放", Icons.Outlined.Movie),
    Reading("reading", "阅读偏好", Icons.AutoMirrored.Outlined.MenuBook),
    AudioPlayback("audio_playback", "音频播放", Icons.Outlined.Headphones),
    Security("security", "安全隐私", Icons.Outlined.Lock),
    Backup("backup", "数据备份", Icons.Outlined.Backup),
    Storage("storage", "存储缓存", Icons.Outlined.Storage),
    About("about", "关于", Icons.Outlined.Info),
}