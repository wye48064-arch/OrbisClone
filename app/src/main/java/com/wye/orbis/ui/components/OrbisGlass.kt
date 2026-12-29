package com.wye.orbis.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wye.orbis.ui.theme.PureBlack
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost

/**
 * 骨架阶段页面统一套一层 Glasmio 玻璃宿主：
 * 纯黑页面底色作为采样源，页面里的玻璃控件（返回 / 搜索 / 设置按钮、搜索框）放在上层采样，
 * 避免控件被画进自己的采样层造成递归。
 * 后续页面有封面、海报等滚动内容压在玻璃下面时，再改为 sampledContent 传入内容层。
 */
@Composable
fun OrbisGlassPage(content: @Composable BoxScope.() -> Unit) {
    GlasmioBackdropHost(
        sampledColor = PureBlack,
        modifier = Modifier.fillMaxSize(),
        overlayContent = { content() },
    )
}