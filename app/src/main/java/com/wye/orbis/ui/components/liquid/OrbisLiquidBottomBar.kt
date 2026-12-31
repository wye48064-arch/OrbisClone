package com.wye.orbis.ui.components.liquid

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wye.orbis.ui.navigation.OrbisTab
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBarWithTrailingItem
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import io.github.neoruaa.glasmio.ui.GlasmioTabItem

/** 底栏的五个入口：四个一级 Tab + 独立的搜索圆形按钮 */
private enum class BarKey(val tab: OrbisTab?) {
    Home(OrbisTab.Home),
    Books(OrbisTab.Books),
    Audio(OrbisTab.Audio),
    Video(OrbisTab.Video),
    Search(null),
}

private val barItems: List<GlasmioTabItem<BarKey>> = listOf(
    GlasmioTabItem(key = BarKey.Home, label = OrbisTab.Home.label, symbol = OrbisTab.Home.symbol),
    GlasmioTabItem(key = BarKey.Books, label = OrbisTab.Books.label, symbol = OrbisTab.Books.symbol),
    GlasmioTabItem(key = BarKey.Audio, label = OrbisTab.Audio.label, symbol = OrbisTab.Audio.symbol),
    GlasmioTabItem(key = BarKey.Video, label = OrbisTab.Video.label, symbol = OrbisTab.Video.symbol),
)

private val searchItem: GlasmioTabItem<BarKey> =
    GlasmioTabItem(key = BarKey.Search, label = "搜索", symbol = OrbisTab.SearchSymbol)

/**
 * 液态玻璃底栏（Glasmio，MeiloX 同款）：
 * 胶囊内四个 Tab，右侧独立的圆形搜索按钮；
 * 选中透镜左右拖动可切换 Tab，按压有缩放与高光形变，松手用原生 spring 回落。
 *
 * 滚动联动：
 * - [compactProgress] 由页面的 NestedScrollConnection 驱动（0 展开 ~ 1 收缩成只含当前 Tab 的小胶囊，
 *   搜索圆钮跟随缩小）；
 * - [shrinkProgress] 在没有迷你播放器时整体缩放，保留所有入口；
 * - 收缩状态点小胶囊会回调 [onExpand]。
 */
@Composable
fun OrbisLiquidBottomBar(
    selected: OrbisTab,
    onSelect: (OrbisTab) -> Unit,
    onSearch: () -> Unit,
    onExpand: () -> Unit,
    compactProgress: State<Float>,
    shrinkProgress: State<Float>,
    modifier: Modifier = Modifier,
) {
    val selectedKey = BarKey.entries.firstOrNull { it.tab == selected } ?: BarKey.Home
    GlasmioNavigationBarWithTrailingItem(
        items = barItems,
        trailingItem = searchItem,
        selectedKey = selectedKey,
        onSelected = { key ->
            val tab = key.tab
            if (tab != null) onSelect(tab) else onSearch()
        },
        onExpand = onExpand,
        compactProgress = compactProgress,
        // Scale the hit regions and the glass together without remeasuring the navigation row.
        modifier = modifier
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .graphicsLayer {
                transformOrigin = TransformOrigin(.5f, .77f)
                scaleX = 1f - .18f * shrinkProgress.value.coerceIn(0f, 1f)
                scaleY = scaleX
            }
            .fillMaxWidth()
            .navigationBarsPadding(),
        detachTrailingItem = true,
    )
}
