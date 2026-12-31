package com.wye.orbis.ui.components.liquid

import com.wye.orbis.ui.components.frostedScroll

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.wye.orbis.ui.theme.PureBlack
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity

// 只累计列表实际消耗的纵向距离。切换方向立即重新计数，惯性与横向手势不触发折叠。
@Stable
class OrbisBarScrollLink(private val threshold: Float) : NestedScrollConnection {
    var compact by mutableStateOf(false)
        private set
    private var distance = 0f

    fun expand() {
        compact = false
        distance = 0f
    }

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        if (compact && (consumed.y > 0f || available.y > 0f)) expand()
        else if (!compact) {
            if (consumed.y > 0f) distance = 0f else distance -= consumed.y
            if (distance >= threshold) compact = true
        }
        return Offset.Zero
    }
}

@Composable
fun rememberOrbisBarScrollLink(): OrbisBarScrollLink {
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    return remember(threshold) { OrbisBarScrollLink(threshold) }
}

@Composable
fun rememberOrbisPageScrollState(link: OrbisBarScrollLink): ScrollState {
    DisposableEffect(link) { link.expand(); onDispose {} }
    return rememberScrollState()
}

@Composable
fun Modifier.orbisBarScroll(link: OrbisBarScrollLink, scrollState: ScrollState): Modifier =
    nestedScroll(link).frostedScroll(scrollState)

/**
 * 四个 Tab 页共用的可滚动页面容器（骨架阶段）：
 * 标题栏随页面滚动，内容底部留出一段不可见的滚动余量，让还没有内容的空页面也能触发
 * 底栏收缩 / 展开；接入真实内容后把 Spacer 删掉即可。
 */
@Composable
fun OrbisScrollablePage(
    barLink: OrbisBarScrollLink,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scrollState = rememberOrbisPageScrollState(barLink)
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(PureBlack),
    ) {
        val skeletonFillerHeight = maxHeight + 120.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .orbisBarScroll(barLink, scrollState),
        ) {
            content()
            Spacer(Modifier.height(skeletonFillerHeight))
        }
    }
}
