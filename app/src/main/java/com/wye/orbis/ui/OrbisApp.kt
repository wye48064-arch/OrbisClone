package com.wye.orbis.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wye.orbis.CrashLogger
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.VideoPlayKernel
import com.wye.orbis.data.video.VideoPlayerPrefs
import com.wye.orbis.playback.ExternalVideoPlayer
import com.wye.orbis.ui.audio.AudioCollectionScreen
import com.wye.orbis.ui.audio.AudioListScreen
import com.wye.orbis.ui.audio.AudioMiniPlayerOverlay
import com.wye.orbis.ui.audio.AudioScreen
import com.wye.orbis.ui.audio.AudioSourcesScreen
import com.wye.orbis.ui.audio.MusicPlayerScreen
import com.wye.orbis.ui.books.BooksScreen
import com.wye.orbis.ui.books.BookDetailScreen
import com.wye.orbis.ui.books.ReadingParticleTransition
import com.wye.orbis.ui.books.ReadingParticleOverlay
import com.wye.orbis.ui.components.liquid.OrbisLiquidBottomBar
import com.wye.orbis.ui.components.liquid.rememberOrbisBarScrollLink
import com.wye.orbis.ui.home.HomeScreen
import com.wye.orbis.ui.navigation.OrbisTab
import com.wye.orbis.ui.navigation.Routes
import com.wye.orbis.ui.search.SearchScreen
import com.wye.orbis.ui.settings.CrashLogScreen
import com.wye.orbis.ui.settings.SettingsGroup
import com.wye.orbis.ui.settings.SettingsGroupScreen
import com.wye.orbis.ui.settings.SettingsScreen
import com.wye.orbis.ui.theme.*
import com.wye.orbis.ui.video.VideoCategoryScreen
import com.wye.orbis.ui.video.VideoDetailScreen
import com.wye.orbis.ui.video.VideoHistoryScreen
import com.wye.orbis.ui.video.VideoLibraryScreen
import com.wye.orbis.ui.video.VideoPlayerScreen
import com.wye.orbis.ui.video.VideoFavoritesScreen
import com.wye.orbis.ui.video.VideoScreen
import com.wye.orbis.ui.video.VideoSearchScreen
import com.wye.orbis.ui.video.VideoSettingsScreen
import com.wye.orbis.ui.video.VideoSourcesScreen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.BoxScope
import com.wye.orbis.ui.components.LocalOrbisBackdropKey
import com.wye.orbis.ui.components.LocalOrbisBackdropRegistry
import com.wye.orbis.ui.components.LocalPageOverlay
import com.wye.orbis.ui.components.OrbisPageBackdropRegistry
import io.github.neoruaa.glasmio.glass.GlasmioBackdropProvider
import com.wye.orbis.ui.books.ReaderScreen
import androidx.compose.animation.core.animateFloatAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun OrbisApp() {
    val navController = rememberNavController()
    val uiContext = LocalContext.current
    val app = uiContext.applicationContext as OrbisApplication
    val scope = rememberCoroutineScope()
    // 统一播放入口：设置里选了「外部播放器」且有直链时先调起已装播放器；
    // 没有可用外部播放器 / 当前内容无直链时 Toast 提示并回退内置 ExoPlayer 播放页
    fun handlePlay(request: PlaybackRequest) {
        val clickedEpisode = request.episodes.getOrNull(request.episodeIndex)
        CrashLogger.setOperation(
            buildString {
                append("点击播放：影片=${request.title}")
                append("，源=${request.sourceId}")
                if (clickedEpisode != null) {
                    append("，集数=第${clickedEpisode.seasonNumber}季第${clickedEpisode.episodeNumber}集")
                }
            },
        )
        scope.launch {
            val prefs = runCatching { app.container.videoSettingsStore.playerPrefs.first() }
                .getOrDefault(VideoPlayerPrefs())
            val episode = request.episodes.getOrNull(request.episodeIndex)
            val url = episode?.url?.trim().orEmpty()
            if (prefs.playKernel == VideoPlayKernel.EXTERNAL) {
                if (url.isNotEmpty()) {
                    val title = listOf(request.title, episode?.name.orEmpty())
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    if (ExternalVideoPlayer.launch(uiContext, url, title)) return@launch
                    Toast.makeText(uiContext, "未找到可用的外部播放器，已回退内置播放器", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(uiContext, "当前内容没有外部播放地址，已回退内置播放器", Toast.LENGTH_SHORT).show()
                }
            }
            app.container.pendingPlayback = request
            navController.navigate(Routes.VIDEO_PLAYER)
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // Keep the originating screen alive and visible underneath an interactive player.
    var playerOwner by rememberSaveable { mutableStateOf<String?>(null) }
    val playerVisible = playerOwner != null && playerOwner == backStackEntry?.id
    fun openPlayer() { playerOwner = navController.currentBackStackEntry?.id }
    val appearance = LocalAppearance.current
    var selectedTab by rememberSaveable { mutableStateOf(OrbisTab.entries.getOrNull(appearance.start) ?: OrbisTab.Home) }
    val currentTab = selectedTab.takeIf { currentRoute == OrbisTab.Home.route }
    val showBottomBar = backStackEntry == null || currentTab != null
    val visitedTabs = remember { mutableStateListOf<OrbisTab>().apply { add(selectedTab) } }
    fun selectTab(tab: OrbisTab) {
        if (tab !in visitedTabs) visitedTabs.add(tab)
        selectedTab = tab
    }
    val backdropRegistry = remember { OrbisPageBackdropRegistry() }

    // Retained pages may pause after the next tab resumes. Only the visible route owns the system icons.
    val darkHome = LocalDark.current
    val windowView = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(currentRoute, currentTab, darkHome, windowView, playerVisible) {
        if (currentRoute != Routes.VIDEO_PLAYER) {
            val window = (uiContext as? android.app.Activity)?.window ?: return@LaunchedEffect
            val onBookRoute = currentRoute?.startsWith("book/") == true
            androidx.core.view.WindowCompat.getInsetsController(window, windowView)
                .isAppearanceLightStatusBars = if (onBookRoute) !darkHome else (!darkHome && currentTab != OrbisTab.Video && !playerVisible && currentRoute != Routes.VIDEO_DETAIL && currentRoute?.startsWith("reader/") != true)
        }
    }
    val barLink = rememberOrbisBarScrollLink()
    SideEffect {
        barLink.activeScope = currentTab?.name
        barLink.featureEnabled = showBottomBar && appearance.compactBar && !playerVisible
    }
    // Only force expand when leaving tab roots or opening a full-screen player / disabling compact;
    // switching between tabs preserves the compact shape just like MeiloX.
    LaunchedEffect(currentRoute, showBottomBar, appearance.compactBar, playerVisible) {
        if (!showBottomBar || !appearance.compactBar || playerVisible) barLink.expand()
    }

    val miniPlayback = app.container.currentMusicPlayback()
    val readingOrWatching = when {
        currentTab != null -> currentTab == OrbisTab.Books || currentTab == OrbisTab.Video
        else -> currentRoute?.startsWith("reader/") == true || currentRoute?.startsWith("video/") == true
    }
    val allowMini = currentRoute != Routes.VIDEO_PLAYER &&
        !(appearance.hideMiniInLibraries && readingOrWatching)
    val hasTrack = miniPlayback?.queueManager?.currentTrack?.collectAsStateWithLifecycle()?.value != null && allowMini
    // MeiloX native spring drives compactProgress for every tab, with or without a playing track.
    val compact = barLink.compactProgress

    Box(Modifier.fillMaxSize().nestedScroll(barLink.rootConnection).background(PureBlack)) {
    CompositionLocalProvider(LocalOrbisBackdropRegistry provides backdropRegistry) {
        NavHost(
            navController = navController,
            startDestination = OrbisTab.Home.route,
            modifier = Modifier.fillMaxSize(),
            // iOS 式不透明水平推入推出：320ms FastOutSlowIn，全程不改变任何页面透明度，避免两页叠影
            enterTransition = {
                if (initialState.destination.route?.startsWith("reader/") == true || targetState.destination.route?.startsWith("reader/") == true) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    ) { fullWidth -> fullWidth }
                }
            },
            exitTransition = {
                if (initialState.destination.route?.startsWith("reader/") == true || targetState.destination.route?.startsWith("reader/") == true) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    ) { fullWidth -> -fullWidth / 3 }
                }
            },
            popEnterTransition = {
                if (initialState.destination.route?.startsWith("reader/") == true || targetState.destination.route?.startsWith("reader/") == true) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    ) { fullWidth -> -fullWidth / 3 }
                }
            },
            popExitTransition = {
                if (initialState.destination.route?.startsWith("reader/") == true || targetState.destination.route?.startsWith("reader/") == true) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(
                        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    ) { fullWidth -> fullWidth }
                }
            },
        ) {
            composable(OrbisTab.Home.route) {
                Box(Modifier.fillMaxSize().background(PureBlack)) {
                    OrbisTab.entries.forEach { tab ->
                        if (tab in visitedTabs) {
                            key(tab) {
                                val active = tab == selectedTab
                                val lifecycleOwner = remember { OrbisTabLifecycleOwner(active) }
                                val enter = remember { androidx.compose.animation.core.Animatable(1f) }
                                LaunchedEffect(active) {
                                    if (active) {
                                        enter.snapTo(0f)
                                        enter.animateTo(
                                            1f,
                                            spring(dampingRatio = .86f, stiffness = 420f),
                                        )
                                    }
                                }
                                DisposableEffect(active) {
                                    lifecycleOwner.setActive(active)
                                    onDispose {}
                                }
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .then(if (active && tab == OrbisTab.Home) Modifier.nestedScroll(barLink) else Modifier)
                                        .zIndex(if (active) 1f else 0f)
                                        .graphicsLayer {
                                            // 隐藏页彻底不绘制；当前页始终 alpha=1，只做整页轻微落位缩放，
                                            // 由不透明新页直接覆盖旧页，避免两页半透明叠影。
                                            alpha = if (active) 1f else 0f
                                            if (active) {
                                                val p = enter.value
                                                scaleX = 1f + .02f * (1f - p)
                                                scaleY = scaleX
                                            }
                                        }
                                        // A retained tab must never receive a hit through gaps in the foreground.
                                        .then(if (active) Modifier else Modifier.clearAndSetSemantics { })
                                        .pointerInput(active) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    if (!active) event.changes.forEach { it.consume() }
                                                }
                                            }
                                        },
                                ) {
                                    CompositionLocalProvider(
                                        LocalLifecycleOwner provides lifecycleOwner,
                                        LocalOrbisBackdropKey provides tab.route,
                                        LocalPageOverlay provides {},
                                    ) {
                                        when (tab) {
                                            OrbisTab.Home -> HomeScreen(
                                                onTab = { selectTab(it) },
                                                onRead = { navController.navigate("reader/$it") },
                                                onMusic = { openPlayer() },
                                                onDetail = { navController.navigate(Routes.videoDetail(it)) },
                                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                                onOpenBook = { id, auto ->
                                                    if (!ReadingParticleTransition.active) {
                                                        navController.navigate(Routes.bookDetail(id, auto))
                                                    }
                                                },
                                            )
                                            OrbisTab.Books -> BooksScreen(
                                                onRead = { navController.navigate("reader/$it") },
                                                barLink = barLink,
                                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                            )
                                            OrbisTab.Audio -> AudioScreen(
                                                barLink = barLink,
                                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                                onOpenSources = { navController.navigate(Routes.AUDIO_SOURCES) },
                                                onOpenCollection = { kind, id ->
                                                    navController.navigate(Routes.audioCollection(kind, id))
                                                },
                                                onOpenList = { kind -> navController.navigate(Routes.audioList(kind)) },
                                                onOpenPlayer = { openPlayer() },
                                            )
                                            OrbisTab.Video -> OrbisPalette(true) { VideoScreen(
                                                barLink = barLink,
                                                onOpenDetail = { brief ->
                                                    if (active) navController.navigate(Routes.videoDetail(brief))
                                                },
                                                onOpenCategory = { category ->
                                                    navController.navigate(Routes.videoCategory(category))
                                                },
                                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                                onOpenSources = { navController.navigate(Routes.VIDEO_SOURCES) },
                                                onOpenSourceLibrary = { sourceId, categoryId, title ->
                                                    navController.navigate(Routes.videoLibrary(sourceId, categoryId, title))
                                                },
                                                onOpenHistory = { navController.navigate(Routes.VIDEO_HISTORY) },
                                                onOpenFavorites = { navController.navigate(Routes.VIDEO_FAVORITES) },
                                                onPlay = { request -> handlePlay(request) },
                                            ) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                BackHandler(enabled = selectedTab != OrbisTab.Home) { selectTab(OrbisTab.Home) }
            }
            composable(Routes.BOOK_DETAIL) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                BookDetailScreen(
                    id = id,
                    autoPlay = false,
                    onBack = { if (!ReadingParticleTransition.active) navController.popBackStack() },
                    onNavigateToReader = { bookId -> navController.navigate("reader/$bookId") },
                )
            }
            composable(Routes.BOOK_DETAIL_AUTO) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                BookDetailScreen(
                    id = id,
                    autoPlay = true,
                    onBack = { if (!ReadingParticleTransition.active) navController.popBackStack() },
                    onNavigateToReader = { bookId -> navController.navigate("reader/$bookId") },
                )
            }
            composable("reader/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                OrbisPalette(true) {
                    ReaderScreen(id) {
                        val prevRoute = navController.previousBackStackEntry?.destination?.route
                        if (prevRoute != null && prevRoute.startsWith("book/")) {
                            navController.popBackStack()
                        } else {
                            navController.navigate(Routes.bookDetail(id)) {
                                popUpTo("reader/{id}") { inclusive = true }
                            }
                        }
                    }
                }
            }

            composable(Routes.SEARCH) {
                SearchScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    barLink = barLink,
                    onBack = { navController.popBackStack() },
                    onOpenGroup = { group -> navController.navigate(Routes.settingsGroup(group.id)) },
                    onOpenAudioSources = { navController.navigate(Routes.AUDIO_SOURCES) },
                    onOpenVideoSources = { navController.navigate(Routes.VIDEO_SOURCES) },
                    onOpenCrashLog = { navController.navigate(Routes.CRASH_LOG) },
                )
            }
            composable(Routes.CRASH_LOG) {
                CrashLogScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = Routes.SETTINGS_GROUP,
                arguments = listOf(navArgument(Routes.ARG_GROUP_ID) { type = NavType.StringType }),
            ) { entry ->
                val groupId = entry.arguments?.getString(Routes.ARG_GROUP_ID)
                val group = SettingsGroup.entries.firstOrNull { it.id == groupId } ?: SettingsGroup.Appearance
                SettingsGroupScreen(
                    group = group,
                    onOpenAudioSources = { navController.navigate(Routes.AUDIO_SOURCES) },
                    onBack = { navController.popBackStack() },
                )
            }

            // 影库子页面：详情 / 分类网格 / 搜索 / 数据源设置 / 播放（都走整页跳转，底栏自动隐藏）
            composable(
                route = Routes.VIDEO_DETAIL,
                arguments = listOf(
                    navArgument(Routes.ARG_MEDIA_TYPE) { type = NavType.StringType },
                    navArgument(Routes.ARG_TMDB_ID) { type = NavType.IntType },
                    navArgument(Routes.ARG_SOURCE_ID) {
                        type = NavType.StringType
                        defaultValue = "tmdb"
                    },
                    navArgument(Routes.ARG_VOD_ID) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) {
                OrbisPalette(true) { VideoDetailScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenDetail = { brief ->
                        // 必须压入新的详情页：同路由不同 sourceId/vodId 用 launchSingleTop 会复用旧 ViewModel，
                        // 导致点「资源来源」第三来源后画面仍停在 TMDB 详情（看起来像点了没反应）。
                        navController.navigate(Routes.videoDetail(brief))
                    },
                    onPlay = { request -> handlePlay(request) },
                    onOpenSources = { navController.navigate(Routes.VIDEO_SOURCES) },
                ) }
            }
            composable(
                route = Routes.VIDEO_CATEGORY,
                arguments = listOf(navArgument(Routes.ARG_CATEGORY_KEY) { type = NavType.StringType }),
            ) {
                VideoCategoryScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenDetail = { brief ->
                        navController.navigate(Routes.videoDetail(brief))
                    },
                )
            }
            composable(Routes.VIDEO_FAVORITES) {
                VideoFavoritesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenDetail = { brief ->
                        navController.navigate(Routes.videoDetail(brief))
                    },
                )
            }
            composable(Routes.VIDEO_SEARCH) {
                VideoSearchScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenDetail = { brief ->
                        navController.navigate(Routes.videoDetail(brief))
                    },
                )
            }
            composable(Routes.VIDEO_SOURCES) {
                VideoSourcesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenTmdbSettings = { navController.navigate(Routes.VIDEO_SETTINGS) },
                )
            }
            composable(Routes.VIDEO_HISTORY) {
                VideoHistoryScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onPlay = { request -> handlePlay(request) },
                )
            }
            composable(
                route = Routes.VIDEO_LIBRARY,
                arguments = listOf(
                    navArgument(Routes.ARG_SOURCE_ID) { type = NavType.StringType },
                    navArgument(Routes.ARG_CATEGORY_ID) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument(Routes.ARG_LIBRARY_TITLE) {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) {
                VideoLibraryScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenDetail = { brief ->
                        navController.navigate(Routes.videoDetail(brief))
                    },
                )
            }
            composable(Routes.VIDEO_SETTINGS) {
                VideoSettingsScreen(onBack = { navController.popBackStack() })
            }
            composable(Routes.VIDEO_PLAYER) {
                OrbisPalette(true) { VideoPlayerScreen(onBack = { navController.popBackStack() }) }
            }

            // 音库子页面：音源管理 / 专辑歌单详情 / 最近下载收藏 / 全屏播放页
            composable(Routes.AUDIO_SOURCES) {
                AudioSourcesScreen(
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                )
            }
            composable(
                route = Routes.AUDIO_LIST,
                arguments = listOf(navArgument(Routes.ARG_AUDIO_KIND) { type = NavType.StringType }),
            ) { entry ->
                AudioListScreen(
                    kind = entry.arguments?.getString(Routes.ARG_AUDIO_KIND) ?: "recent",
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenPlayer = { openPlayer() },
                )
            }
            composable(
                route = Routes.AUDIO_COLLECTION,
                arguments = listOf(
                    navArgument(Routes.ARG_AUDIO_KIND) { type = NavType.StringType },
                    navArgument(Routes.ARG_AUDIO_ID) { type = NavType.StringType },
                ),
            ) { entry ->
                AudioCollectionScreen(
                    kind = entry.arguments?.getString(Routes.ARG_AUDIO_KIND) ?: "playlist",
                    id = entry.arguments?.getString(Routes.ARG_AUDIO_ID).orEmpty(),
                    onBack = { navController.popBackStack() },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenPlayer = { openPlayer() },
                )
            }
        }
    }

    // ---- 根层悬浮层：底栏只组合一次，不再挂在各 Tab 页面里随切页重建/重新采样 ----
    if (showBottomBar && currentTab != null && currentTab != OrbisTab.Home) {
        val base = if (currentTab == OrbisTab.Video) androidx.compose.ui.graphics.Color.Black else PureBlack
        androidx.compose.foundation.layout.Spacer(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(if (hasTrack) 188.dp else 116.dp)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(
                    androidx.compose.ui.graphics.Color.Transparent,
                    base.copy(.70f),
                    base.copy(.94f)
                )))
        )
    }
    val activeBackdrop = currentTab?.let { backdropRegistry.get(it.route) }
    if (activeBackdrop != null) {
        GlasmioBackdropProvider(activeBackdrop) {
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
                    onSelect = { tab -> selectTab(tab) },
                    onSearch = {
                        navController.navigate(Routes.SEARCH) { launchSingleTop = true }
                    },
                    onExpand = { barLink.expand() },
                    compactProgress = compact,
                    hintProgress = barLink.hintProgress,
                )
            }
        }
    }

    // 音库全局迷你播放条：悬浮在底栏上方（非 Tab 页时贴近底部），播放页内隐藏
    if (miniPlayback != null && currentRoute != Routes.VIDEO_PLAYER) {
        AudioMiniPlayerOverlay(
            playback = miniPlayback,
            visible = allowMini,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .layout { measurable, bounds ->
                    val p = compact.value.coerceIn(0f, 1f)
                    val inset = (20.dp.toPx() + p * 66.dp.toPx()).roundToInt()
                    val width = (bounds.maxWidth - inset * 2).coerceAtLeast(1)
                    val child = measurable.measure(bounds.copy(minWidth = width, maxWidth = width, minHeight = 0))
                    val bottom = if (!showBottomBar) 12.dp.roundToPx() else
                        (80.dp.toPx() - 65.dp.toPx() * ((p - .6f) / .4f).coerceIn(0f, 1f)).roundToInt()
                    layout(bounds.maxWidth, child.height + bottom) { child.placeRelative(inset, 0) }
                },
            onClick = { openPlayer() },
            onNext = { miniPlayback.queueManager.playNext() },
        )
    }
    if (playerVisible) {
        OrbisPalette(true) {
            MusicPlayerScreen(
                onDismiss = { playerOwner = null },
                onCollection = { kind, id -> navController.navigate(Routes.audioCollection(kind, id)) },
            )
        }
    }
    // Root-level particle overlay ("字落成页"): shared progress for enter (0->1) and exit (1->0),
    // only used on entering/exiting reading. Above all page layers; draw-only invalidation.
    Box(Modifier.align(Alignment.TopStart).zIndex(100f)) { ReadingParticleOverlay() }
    run {
        val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext as com.wye.orbis.OrbisApplication
        val pluginHost = androidx.compose.runtime.remember { appCtx.container.pluginHost }
        com.wye.orbis.plugin.ui.PluginEffectHost(pluginHost)
    }
    }
}

/** Tab 页独立生命周期：隐藏 Tab 降到 CREATED，暂停 collectAsStateWithLifecycle / Hero 自动轮播等。 */
private class OrbisTabLifecycleOwner(initialActive: Boolean) : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    init {
        registry.currentState = if (initialActive) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
    }

    fun setActive(active: Boolean) {
        registry.currentState = if (active) Lifecycle.State.RESUMED else Lifecycle.State.CREATED
    }
}
