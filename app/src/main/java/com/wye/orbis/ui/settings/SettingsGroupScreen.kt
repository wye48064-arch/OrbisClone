package com.wye.orbis.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.video.VideoSettingsScreen

/** 设置二级分组页：影视播放复用现有 VideoSettingsScreen 的播放设置部分，其余分组仍为骨架页 */
@Composable
fun SettingsGroupScreen(
    group: SettingsGroup,
    onBack: () -> Unit,
) {
    if (group == SettingsGroup.VideoPlayback) {
        // 复用同一份 VideoSettingsScreen / VideoSettingsStore，不再写重复页面
        VideoSettingsScreen(onBack = onBack, showDataSource = false)
        return
    }
    OrbisGlassPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlack)
                .navigationBarsPadding(),
        ) {
            OrbisTopBar(title = group.title, onBack = onBack)
        }
    }
}