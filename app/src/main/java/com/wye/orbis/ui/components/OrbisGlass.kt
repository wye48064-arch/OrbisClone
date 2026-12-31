package com.wye.orbis.ui.components

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import com.wye.orbis.ui.theme.PureBlack
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.render.Backdrop

val LocalPageOverlay = compositionLocalOf<@Composable BoxScope.() -> Unit> { {} }

/**
 * 根层底栏需要采样当前 Tab 页面的 backdrop，但底栏本身不再挂进各页面的 GlasmioBackdropHost：
 * 各页面把宿主记录好的 [Backdrop] 按 key 注册到这里，根层底栏用 GlasmioBackdropProvider 复用，
 * 切 Tab 时底栏只在根层组合一次，不会跟着页面重建/重新录制。
 */
class OrbisPageBackdropRegistry {
    private val backdrops = mutableStateMapOf<Any, Backdrop>()

    fun register(key: Any, backdrop: Backdrop) {
        backdrops[key] = backdrop
    }

    fun unregister(key: Any, backdrop: Backdrop) {
        if (backdrops[key] === backdrop) backdrops.remove(key)
    }

    fun get(key: Any): Backdrop? = backdrops[key]
}

val LocalOrbisBackdropRegistry = compositionLocalOf<OrbisPageBackdropRegistry?> { null }
val LocalOrbisBackdropKey = compositionLocalOf<Any?> { null }

@Composable
fun PageGlassHost(
    modifier: Modifier,
    sampledContent: @Composable BoxScope.() -> Unit,
    overlayContent: @Composable BoxScope.() -> Unit,
) {
    GlasmioBackdropHost(
        modifier = modifier,
        sampledContent = { sampledContent() },
        overlayContent = { backdrop ->
            registerPageBackdrop(backdrop)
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
        overlayContent = { backdrop ->
            registerPageBackdrop(backdrop)
            content()
            LocalPageOverlay.current.invoke(this)
        },
    )
}

@Composable
private fun registerPageBackdrop(backdrop: Backdrop) {
    val registry = LocalOrbisBackdropRegistry.current ?: return
    val key = LocalOrbisBackdropKey.current ?: return
    // Navigation can recreate the page with the same key and a new graphics layer.
    DisposableEffect(backdrop, registry, key) {
        registry.register(key, backdrop)
        onDispose { registry.unregister(key, backdrop) }
    }
}
