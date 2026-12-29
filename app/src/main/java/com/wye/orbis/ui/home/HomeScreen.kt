package com.wye.orbis.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisIconButton
import com.wye.orbis.ui.components.OrbisLargeTitleBar
import com.wye.orbis.ui.theme.PureBlack
import io.github.neoruaa.glasmio.icons.SfSymbol

/** 主页：骨架阶段只保留大标题、搜索入口、设置入口 */
@Composable
fun HomeScreen(
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    OrbisGlassPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlack),
        ) {
            OrbisLargeTitleBar(title = "私人藏馆") {
                OrbisIconButton(
                    symbol = SfSymbol.Search,
                    contentDescription = "搜索",
                    onClick = onOpenSearch,
                )
                OrbisIconButton(
                    symbol = SfSymbol.Settings,
                    contentDescription = "设置",
                    onClick = onOpenSettings,
                )
            }
        }
    }
}