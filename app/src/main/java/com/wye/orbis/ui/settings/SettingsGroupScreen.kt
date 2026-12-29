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

/** 设置二级分组页：骨架阶段为空页面，各分组的选项随对应模块接入 */
@Composable
fun SettingsGroupScreen(
    group: SettingsGroup,
    onBack: () -> Unit,
) {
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