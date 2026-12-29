package com.wye.orbis.ui.home

import androidx.compose.runtime.Composable
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisIconButton
import com.wye.orbis.ui.components.OrbisLargeTitleBar
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.components.liquid.OrbisScrollablePage
import io.github.neoruaa.glasmio.icons.SfSymbol

/** 主页：骨架阶段只保留大标题、搜索入口、设置入口 */
@Composable
fun HomeScreen(
    barLink: OrbisBarScrollLink,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    OrbisGlassPage {
        OrbisScrollablePage(barLink = barLink) {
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