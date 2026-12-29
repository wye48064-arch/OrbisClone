package com.wye.orbis.ui.audio

import androidx.compose.runtime.Composable
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisLargeTitleBar
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.components.liquid.OrbisScrollablePage

/** 音库：骨架空页面，功能后续接入 */
@Composable
fun AudioScreen(barLink: OrbisBarScrollLink) {
    OrbisGlassPage {
        OrbisScrollablePage(barLink = barLink) {
            OrbisLargeTitleBar(title = "音库")
        }
    }
}