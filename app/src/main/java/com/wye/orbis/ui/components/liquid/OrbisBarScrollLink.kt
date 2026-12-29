package com.wye.orbis.ui.components.liquid

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationScrollState

/**
 * 底栏滚动联动的桥：
 * - 页面把自己的纵向滚动容器（rememberScrollState）注册进来；
 * - OrbisApp 拿这份 scrollState 建 Glasmio 官方的 rememberGlasmioNavigationScrollState
 *   （与 MeiloX 同一套 UIKit 式 scroll-away 逻辑：下滑收缩、上滑/回顶展开、spring 平滑）；
 * - 它的 nestedScrollConnection 只观察、不消费滚动距离，回传给页面挂到滚动容器外层；
 * - 底栏直接使用这份状态的 compactProgress / scrollHintProgress / expand()。
 */
@Stable
class OrbisBarScrollLink {
    /** 当前可见页面注册的纵向滚动容器 */
    var activeScrollState by mutableStateOf<ScrollableState?>(null)

    /** OrbisApp 里与 activeScrollState 绑定的 Glasmio 共享状态 */
    var barState: GlasmioNavigationScrollState? = null
        internal set

    /** 展开底栏（收缩态点小胶囊、切 Tab 时调用） */
    fun expand() {
        barState?.expand()
    }
}

@Composable
fun rememberOrbisBarScrollLink(): OrbisBarScrollLink = remember { OrbisBarScrollLink() }

/** 页面侧：创建 ScrollState 并注册给底栏联动，离开页面时自动注销 */
@Composable
fun rememberOrbisPageScrollState(link: OrbisBarScrollLink): ScrollState {
    val scrollState = rememberScrollState()
    DisposableEffect(link, scrollState) {
        link.activeScrollState = scrollState
        onDispose {
            if (link.activeScrollState === scrollState) link.activeScrollState = null
        }
    }
    return scrollState
}

/** 页面侧：给滚动容器挂上 NestedScrollConnection 监听 + 纵向滚动 */
fun Modifier.orbisBarScroll(
    link: OrbisBarScrollLink,
    scrollState: ScrollState,
): Modifier {
    val connection = link.barState?.nestedScrollConnection
    return if (connection != null) {
        this.nestedScroll(connection).verticalScroll(scrollState)
    } else {
        this.verticalScroll(scrollState)
    }
}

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