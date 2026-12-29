package com.wye.orbis.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.wye.orbis.ui.home.HomeScreen
import com.wye.orbis.ui.navigation.OrbisTab
import com.wye.orbis.ui.navigation.Routes
import com.wye.orbis.ui.search.SearchScreen
import com.wye.orbis.ui.settings.SettingsGroup
import com.wye.orbis.ui.settings.SettingsGroupScreen
import com.wye.orbis.ui.settings.SettingsScreen
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.video.VideoScreen

@Composable
fun OrbisApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentTab = OrbisTab.entries.firstOrNull { it.route == backStackEntry?.destination?.route }

    Scaffold(
        containerColor = PureBlack,
        contentColor = Color.White,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = currentTab != null,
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
                OrbisBottomBar(
                    selected = currentTab ?: OrbisTab.Home,
                    onSelect = { tab -> navController.switchTab(tab) },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = OrbisTab.Home.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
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
    }
}

@Composable
private fun OrbisBottomBar(
    selected: OrbisTab,
    onSelect: (OrbisTab) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(PureBlack),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = Separator)
        NavigationBar(
            containerColor = PureBlack,
            tonalElevation = 0.dp,
        ) {
            OrbisTab.entries.forEach { tab ->
                val isSelected = tab == selected
                NavigationBarItem(
                    selected = isSelected,
                    onClick = { onSelect(tab) },
                    icon = {
                        Icon(
                            imageVector = if (isSelected) tab.selectedIcon else tab.icon,
                            contentDescription = tab.label,
                            modifier = Modifier.size(24.dp),
                        )
                    },
                    label = {
                        Text(
                            text = tab.label,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = SystemBlue,
                        selectedTextColor = SystemBlue,
                        indicatorColor = Color.Transparent,
                        unselectedIconColor = LabelSecondary,
                        unselectedTextColor = LabelSecondary,
                    ),
                    alwaysShowLabel = true,
                )
            }
        }
    }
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