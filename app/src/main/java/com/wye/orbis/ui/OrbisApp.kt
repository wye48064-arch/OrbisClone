package com.wye.orbis.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wye.orbis.ui.audio.AudioScreen
import com.wye.orbis.ui.books.BooksScreen
import com.wye.orbis.ui.components.liquid.OrbisLiquidBottomBar
import com.wye.orbis.ui.home.HomeScreen
import com.wye.orbis.ui.navigation.OrbisTab
import com.wye.orbis.ui.navigation.Routes
import com.wye.orbis.ui.search.SearchScreen
import com.wye.orbis.ui.settings.SettingsGroup
import com.wye.orbis.ui.settings.SettingsGroupScreen
import com.wye.orbis.ui.settings.SettingsScreen
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.video.VideoScreen
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost

@Composable
fun OrbisApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentTab = OrbisTab.entries.firstOrNull { it.route == backStackEntry?.destination?.route }
    val showBottomBar = backStackEntry == null || currentTab != null

    // 底栏收缩进度：骨架页面还没有滚动列表，先固定为展开态；后续接列表时接 scrollState 驱动
    val compactProgress = remember { mutableStateOf(0f) }

    // Glasmio 玻璃宿主：页面内容录进采样层，底栏叠在上层从采样层取像素做模糊 / 折射 / 高光
    GlasmioBackdropHost(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack),
        sampledContent = {
            NavHost(
                navController = navController,
                startDestination = OrbisTab.Home.route,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) },
                exitTransition = { fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) },
                popEnterTransition = { fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) },
                popExitTransition = { fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) },
            ) {
                composable(OrbisTab.Home.route) {
                    HomeScreen(
                        onOpenSearch = { navController.navigate(Routes.SEARCH) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    )
                }
                composable(OrbisTab.Books.route) { BooksScreen() }
                composable(OrbisTab.Audio.route) { AudioScreen() }
                composable(OrbisTab.Video.route) { VideoScreen() }

                composable(Routes.SEARCH) {
                    SearchScreen(onBack = { navController.popBackStack() })
                }
                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        onBack = { navController.popBackStack() },
                        onOpenGroup = { group -> navController.navigate(Routes.settingsGroup(group.id)) },
                    )
                }
                composable(
                    route = Routes.SETTINGS_GROUP,
                    arguments = listOf(navArgument(Routes.ARG_GROUP_ID) { type = NavType.StringType }),
                ) { entry ->
                    val groupId = entry.arguments?.getString(Routes.ARG_GROUP_ID)
                    val group = SettingsGroup.entries.firstOrNull { it.id == groupId } ?: SettingsGroup.Appearance
                    SettingsGroupScreen(
                        group = group,
                        onBack = { navController.popBackStack() },
                    )
                }
            }
        },
        overlayContent = {
            // 悬浮液态玻璃底栏，叠在页面之上（页面内容从玻璃底下透出来）
            AnimatedVisibility(
                visible = showBottomBar,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) { fullHeight -> fullHeight / 3 } + fadeIn(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ),
                exit = slideOutVertically(
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) { fullHeight -> fullHeight / 3 } + fadeOut(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                ),
            ) {
                OrbisLiquidBottomBar(
                    selected = currentTab ?: OrbisTab.Home,
                    onSelect = { tab -> navController.switchTab(tab) },
                    onSearch = {
                        navController.navigate(Routes.SEARCH) { launchSingleTop = true }
                    },
                    compactProgress = compactProgress,
                )
            }
        },
    )
}

private fun NavHostController.switchTab(tab: OrbisTab) {
    navigate(tab.route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}