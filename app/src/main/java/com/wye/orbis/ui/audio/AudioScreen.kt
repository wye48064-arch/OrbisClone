package com.wye.orbis.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wye.orbis.ui.components.OrbisLargeTitleBar
import com.wye.orbis.ui.theme.PureBlack

/** 音库：骨架空页面，功能后续接入 */
@Composable
fun AudioScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack),
    ) {
        OrbisLargeTitleBar(title = "音库")
    }
}