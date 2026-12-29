package com.wye.orbis.ui.navigation

import io.github.neoruaa.glasmio.icons.SfSymbol

/** 底栏四个一级 Tab：主页 / 书库 / 音库 / 影库 */
enum class OrbisTab(
    val route: String,
    val label: String,
    val symbol: SfSymbol,
) {
    Home(route = "home", label = "主页", symbol = SfSymbol.House),
    Books(route = "books", label = "书库", symbol = SfSymbol.SquareStack),
    Audio(route = "audio", label = "音库", symbol = SfSymbol.MusicNote),
    Video(route = "video", label = "影库", symbol = SfSymbol.PlayFilled);

    companion object {
        /** 底栏右侧独立圆形搜索按钮的图标 */
        val SearchSymbol: SfSymbol = SfSymbol.Search
    }
}