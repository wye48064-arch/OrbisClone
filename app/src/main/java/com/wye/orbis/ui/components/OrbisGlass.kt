package com.wye.orbis.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.wye.orbis.ui.theme.PureBlack
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost

val LocalPageOverlay = compositionLocalOf<@Composable BoxScope.() -> Unit> { {} }

@Composable
fun PageGlassHost(
    modifier: Modifier,
    sampledContent: @Composable BoxScope.() -> Unit,
    overlayContent: @Composable BoxScope.() -> Unit,
) {
    GlasmioBackdropHost(
        modifier = modifier,
        sampledContent = { sampledContent() },
        overlayContent = {
            overlayContent()
            LocalPageOverlay.current.invoke(this)
        },
    )
}

/**
 * 骨架阶段页面统一套一层 Glasmio 玻璃宿主：
 * 纯黑页面底色作为采样源，页面里的玻璃控件（返回 / 搜索 / 设置按钮、搜索框）放在上层采样，
 * 避免控件被画进自己的采样层造成递归。
 * 后续页面有封面、海报等滚动内容压在玻璃下面时，再改为 sampledContent 传入内容层。
 */
@Composable
fun OrbisGlassPage(background: androidx.compose.ui.graphics.Color = PureBlack, content: @Composable BoxScope.() -> Unit) {
    GlasmioBackdropHost(
        sampledColor = background,
        modifier = Modifier.fillMaxSize(),
        overlayContent = { content(); LocalPageOverlay.current.invoke(this) },
    )
}
