package com.wye.orbis.ui.video

import android.app.Application
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Size
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.HeroItem
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.TvEpisode
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.VideoCategory
import com.wye.orbis.data.video.VideoHomeResult
import com.wye.orbis.data.video.VideoMetadataEnricher
import com.wye.orbis.data.video.VideoSection
import com.wye.orbis.data.video.VideoSource
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.data.video.VideoSourceIds
import com.wye.orbis.data.video.WatchProgress
import com.wye.orbis.data.video.imageUrl
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

/** 无主色可提取时的兜底氛围色（深暖灰，不纯黑） */
internal val AmbientFallback = Color(0xFF141210)

/**
 * Hero 图片层的底部渐隐遮罩（配合 BlendMode.DstIn 使用）：
 * [fadeStart] 以上完全不透明，之后按 smoothstep 平滑衰减，底边 alpha 精确归零，直接透出下方实色氛围背景。
 */
internal fun heroFadeMaskBrush(fadeStart: Float): Brush {
    val steps = 14
    val stops = Array(steps + 1) { i ->
        val u = i / steps.toFloat()
        val t = fadeStart + (1f - fadeStart) * u
        val alpha = 1f - (u * u * (3f - 2f * u))
        t to Color.Black.copy(alpha = alpha)
    }
    return Brush.verticalGradient(colorStops = stops)
}

/** 影库首页 UI 状态 */
data class VideoHomeUiState(
    val loading: Boolean = true,
    val heroes: List<HeroItem> = emptyList(),
    val sections: List<VideoSection> = emptyList(),
    val continueWatching: List<WatchProgress> = emptyList(),
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
    val usedSeed: Boolean = false,
    val error: String? = null,
    val officialMode: Boolean = false,
    val hasApiKey: Boolean = false,
    val importedSources: List<VideoSource> = emptyList(),
    val selectedSourceId: String = VideoSourceIds.TMDB,
    val selectedSourceName: String = VideoSourceIds.TMDB_NAME,
)

class VideoHomeViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.videoRepository
    private val _uiState = MutableStateFlow(VideoHomeUiState())
    val uiState: StateFlow<VideoHomeUiState> = _uiState.asStateFlow()
    private var enrichJob: Job? = null

    init {
        viewModelScope.launch {
            var lastSignature: String? = null
            container.videoSettingsStore.settings.collect { cfg ->
                // 数据源 / Key / 图片域名变化时热刷新（首次发射只同步状态，由 init 里的 load() 负责）
                val signature = "${cfg.officialMode}|${cfg.serverUrl}|${cfg.apiKey.hashCode()}"
                val changed = lastSignature != null && lastSignature != signature
                lastSignature = signature
                _uiState.update {
                    it.copy(
                        imageBase = cfg.imageBase,
                        officialMode = cfg.officialMode,
                        hasApiKey = cfg.apiKey.isNotBlank(),
                    )
                }
                if (changed && _uiState.value.selectedSourceId == VideoSourceIds.TMDB) load()
            }
        }
        viewModelScope.launch {
            var lastSourceSig: String? = null
            container.videoSourceStore.state.collect { srcState ->
                val selected = srcState.selected
                val signature = selected.id + "|" + srcState.imported.joinToString("|") { it.id + ":" + it.api }
                val changed = lastSourceSig != null && lastSourceSig != signature
                lastSourceSig = signature
                _uiState.update {
                    it.copy(
                        importedSources = srcState.imported,
                        selectedSourceId = selected.id,
                        selectedSourceName = selected.name,
                    )
                }
                if (changed) load()
            }
        }
        viewModelScope.launch {
            container.videoLibraryStore.progressList.collect { list ->
                // 最近有进展的排最前；首页展示全部记录，右上角数量与「全部记录」页保持一致
                _uiState.update { it.copy(continueWatching = list.sortedByDescending { p -> p.updatedAt }) }
            }
        }
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val srcState = container.videoSourceStore.snapshot()
            val selected = srcState.selected
            _uiState.update {
                it.copy(
                    importedSources = srcState.imported,
                    selectedSourceId = selected.id,
                    selectedSourceName = selected.name,
                )
            }
            if (srcState.isCmsSelected) {
                val data = runCatching { container.videoCmsRepository.fetchHome(selected) }.getOrNull()
                if (data == null || data.sections.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            loading = false,
                            heroes = emptyList(),
                            sections = emptyList(),
                            usedSeed = false,
                            error = "片源「${selected.name}」加载失败或暂无内容",
                        )
                    }
                } else {
                    enrichJob?.cancel()
                    _uiState.update {
                        it.copy(
                            loading = false,
                            heroes = data.heroes,
                            sections = data.sections,
                            usedSeed = false,
                            error = null,
                        )
                    }
                    // 先展示片源原始数据，再后台异步补全：TMDB 横版背景 / clearlogo / 缺失海报，不阻塞首屏
                    enrichJob = viewModelScope.launch {
                        val sourceIdAtLoad = selected.id
                        val sem = Semaphore(3)
                        val heroLaunch = data.heroes.map { hero ->
                            launch {
                                sem.withPermit {
                                    val meta = container.videoMetadataEnricher.enrich(
                                        title = hero.brief.title,
                                        year = hero.brief.year.takeIf { it.isNotBlank() },
                                        posterUrl = hero.brief.posterPath,
                                        mediaTypeHint = hero.brief.mediaType,
                                    )
                                    if (meta.backdropPath == null && meta.posterPath == null && meta.logoPath == null) return@withPermit
                                    _uiState.update { st ->
                                        if (st.selectedSourceId != sourceIdAtLoad) return@update st
                                        st.copy(
                                            heroes = st.heroes.map { h ->
                                                if (h.brief.vodId == hero.brief.vodId && h.brief.sourceId == hero.brief.sourceId) {
                                                    VideoMetadataEnricher.applyToHero(h, meta)
                                                } else {
                                                    h
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        // 分区里没有海报的条目，用 Bangumi / TVmaze 兜底竖版海报
                        val missingPosters = data.sections
                            .flatMap { it.items }
                            .filter { it.sourceId == sourceIdAtLoad && it.posterPath.isNullOrBlank() }
                            .distinctBy { it.sourceKey }
                            .take(18)
                        val briefLaunch = missingPosters.map { brief ->
                            launch {
                                sem.withPermit {
                                    val meta = container.videoMetadataEnricher.enrich(
                                        title = brief.title,
                                        year = brief.year.takeIf { it.isNotBlank() },
                                        posterUrl = brief.posterPath,
                                        mediaTypeHint = brief.mediaType,
                                    )
                                    if (meta.posterPath == null && meta.backdropPath == null) return@withPermit
                                    _uiState.update { st ->
                                        if (st.selectedSourceId != sourceIdAtLoad) return@update st
                                        val updated = VideoMetadataEnricher.applyToBrief(brief, meta)
                                        st.copy(
                                            sections = st.sections.map { sec ->
                                                if (sec.items.none { it.sourceKey == brief.sourceKey }) sec
                                                else sec.copy(items = sec.items.map { if (it.sourceKey == brief.sourceKey) updated else it })
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        heroLaunch.forEach { it.join() }
                        briefLaunch.forEach { it.join() }
                    }
                }
                return@launch
            }
            val result: VideoHomeResult? = runCatching { repository.fetchHome() }.getOrNull()
            if (result == null) {
                _uiState.update { it.copy(loading = false, error = "影库加载失败，请检查网络后重试") }
            } else {
                _uiState.update {
                    it.copy(
                        loading = false,
                        heroes = result.heroes,
                        sections = result.sections,
                        usedSeed = result.usedSeed,
                        error = null,
                    )
                }
            }
        }
    }

    fun refresh() = load()

    fun selectSource(id: String) {
        viewModelScope.launch {
            container.videoSourceStore.selectSource(id)
        }
    }

    /** 切换数据源（代理 / 官方），写入设置后由上面的 settings 监听触发热刷新 */
    fun setOfficialMode(official: Boolean) {
        viewModelScope.launch {
            val cfg = container.videoSettingsStore.settings.first()
            if (cfg.officialMode == official) return@launch
            container.videoSettingsStore.save(cfg.serverUrl, cfg.imageBase, official, cfg.apiKey)
        }
    }
}

/**
 * 影库首页（沉浸式）：
 * Hero（约 55% 屏，底部融入主色氛围底）-> 继续观看（有记录才显示，无记录时下方分区直接上移）-> TMDB 分区（标题右侧「更多」进分类）
 * 左上角玻璃 TMDB 数据源下拉胶囊，右上角玻璃收藏爱心圆钮；内容滚动接底栏滚动收缩
 */
@Composable
fun VideoScreen(
    barLink: OrbisBarScrollLink,
    onOpenDetail: (VideoBrief) -> Unit,
    onOpenCategory: (VideoCategory) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit = {},
    onOpenSources: () -> Unit = {},
    onOpenSourceLibrary: (sourceId: String, categoryId: String, title: String) -> Unit = { _, _, _ -> },
    onPlay: (PlaybackRequest) -> Unit,
) {
    val vm: VideoHomeViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val screenHeight = configuration.screenHeightDp.dp
    val heroHeight: Dp = screenHeight * 0.55f

    DisposableEffect(barLink, listState) {
        barLink.activeScrollState = listState
        onDispose {
            if (barLink.activeScrollState === listState) barLink.activeScrollState = null
        }
    }
    val nestedConnection = barLink.barState?.nestedScrollConnection

    // Hero 轮播状态提升到页面：背景层视差、氛围色插值、自动翻页共享同一个 PagerState
    val heroPagerState = rememberPagerState(pageCount = { state.heroes.size })

    // 页面被内页覆盖或切走时（NavBackStackEntry 离开 RESUMED），暂停 Hero 自动翻页；回来再恢复
    val lifecycleOwner = LocalLifecycleOwner.current
    var pageResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, _ ->
            pageResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var sourceMenuOpen by remember { mutableStateOf(false) }

    // 所有 Hero 页的主色（按 媒体:tmdbId 缓存）；滑动时按页面进度在相邻两页主色间实时线性插值，
    // 拖到一半正好是两页中间色，松手吸附过程中颜色随分页进度连续过渡
    val heroAmbientByKey = remember { mutableStateMapOf<String, Color>() }
    LaunchedEffect(state.heroes, state.imageBase) {
        val pending = state.heroes.map { hero ->
            val key = heroAmbientKey(hero)
            key to async {
                val url = imageUrl(state.imageBase, "w300", hero.brief.backdropPath ?: hero.brief.posterPath)
                extractAmbientColor(context, url)
            }
        }
        pending.forEach { (key, deferred) ->
            deferred.await()?.let { color -> heroAmbientByKey[key] = color }
        }
    }

    // 内层玻璃宿主：采样页面（Hero 视差背景 + 前景分页 + 海报流），左上数据源胶囊 + 右上搜索圆钮浮在采样层上方
    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PureBlack)
                    .drawBehind {
                        // 分区区域与 Hero 共用同一块实色氛围背景：颜色随分页进度实时插值，
                        // 不再绘制整页竖向渐变，避免与 Hero 自身渐变形成两层拼接而随滚动错位露线
                        val ambient = heroAmbientColorAt(heroPagerState, state.heroes, heroAmbientByKey)
                        drawRect(color = ambient)
                    },
            ) {
                when {
                    state.loading && state.sections.isEmpty() -> LoadingCenter()
                    state.error != null && state.sections.isEmpty() -> ErrorCenter(state.error.orEmpty(), onRetry = vm::load)
                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (nestedConnection != null) Modifier.nestedScroll(nestedConnection) else Modifier,
                                ),
                        ) {
                            item(key = "hero") {
                                HeroCarousel(
                                    heroes = state.heroes,
                                    imageBase = state.imageBase,
                                    heroHeight = heroHeight,
                                    heroAmbientByKey = heroAmbientByKey,
                                    pagerState = heroPagerState,
                                    pageScrollInProgress = listState.isScrollInProgress,
                                    pageVisible = pageResumed,
                                    menuOpen = sourceMenuOpen,
                                    onOpenDetail = onOpenDetail,
                                )
                            }
                            if (state.continueWatching.isNotEmpty()) {
                                item(key = "continue") {
                                    ContinueWatchingSection(
                                        items = state.continueWatching,
                                        imageBase = state.imageBase,
                                        onOpenHistory = onOpenHistory,
                                        onPlay = onPlay,
                                    )
                                }
                            }
                            itemsIndexed(
                                items = state.sections,
                                key = { _, section -> "${section.sourceId}:${section.categoryId}:${section.category.key}" },
                            ) { index, section ->
                                EnterItem(index = index) {
                                    VideoSectionRow(
                                        section = section,
                                        imageBase = state.imageBase,
                                        onOpenDetail = onOpenDetail,
                                        onOpenCategory = onOpenCategory,
                                        onOpenSourceLibrary = onOpenSourceLibrary,
                                    )
                                }
                            }
                            item(key = "bottom-space") { Spacer(Modifier.height(132.dp)) }
                        }
                    }
                }
            }
        },
        overlayContent = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceSwitcherCapsule(
                    state = state,
                    expanded = sourceMenuOpen,
                    onExpandedChange = { sourceMenuOpen = it },
                    onRefresh = vm::refresh,
                    onOpenLibrary = {
                        if (state.selectedSourceId == VideoSourceIds.TMDB) {
                            onOpenCategory(VideoCategory.Trending)
                        } else {
                            onOpenSourceLibrary(state.selectedSourceId, "", state.selectedSourceName)
                        }
                    },
                    onOpenHistory = onOpenHistory,
                    onSelectSource = vm::selectSource,
                    onOpenSources = onOpenSources,
                )
                Spacer(Modifier.weight(1f))
                // 右上角设置齿轮（液态玻璃，与换源胶囊同款）
                VideoGlassIconButton(
                    systemName = "gearshape",
                    contentDescription = "设置",
                    onClick = onOpenSettings,
                )
                Spacer(Modifier.width(8.dp))
                // 右上角收藏爱心圆钮
                VideoGlassIconButton(
                    systemName = "heart",
                    contentDescription = "我的收藏",
                    onClick = onOpenFavorites,
                )
            }
        },
    )
}

/* ------------------------------ 数据源切换胶囊 ------------------------------ */

@Composable
private fun SourceSwitcherCapsule(
    state: VideoHomeUiState,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenHistory: () -> Unit,
    onSelectSource: (String) -> Unit,
    onOpenSources: () -> Unit,
) {
    val imported = state.importedSources
    val showImportEntry = imported.isEmpty()
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val density = LocalDensity.current
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 顶部 3 个固定项(132) + 底部片源管理(44) + 两条分隔线(约14) + 容器上下留白(12)
    val fixedChrome = 202.dp
    // 菜单整体高度上限 = 屏幕高度 60%，列表区吃掉固定项以外的剩余空间
    val menuMaxHeight = screenHeight * 0.6f
    val sourceListMaxHeight = (menuMaxHeight - fixedChrome - 12.dp).coerceAtLeast(0.dp)
    val sourceRowCount = 1 + imported.size + (if (showImportEntry) 1 else 0)
    val sourceListHeight = minOf(44.dp * sourceRowCount, sourceListMaxHeight)
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }

    fun close() {
        onExpandedChange(false)
    }

    fun closeThenNavigate(action: () -> Unit) {
        close()
        scope.launch {
            delay(220)
            action()
        }
    }

    LaunchedEffect(expanded) {
        if (expanded) {
            visible = true
            progress.animateTo(1f, tween(200))
            delay(60)
            val selectedIndex = if (state.selectedSourceId == VideoSourceIds.TMDB) {
                0
            } else {
                1 + imported.indexOfFirst { it.id == state.selectedSourceId }.coerceAtLeast(0)
            }
            runCatching { listState.scrollToItem(selectedIndex.coerceIn(0, (sourceRowCount - 1).coerceAtLeast(0))) }
        } else if (visible) {
            progress.animateTo(0f, tween(200))
            visible = false
        }
    }

    Box {
        GlasmioButton(onClick = { onExpandedChange(!expanded) }) {
            SfIcon(
                systemName = "film",
                contentDescription = null,
                tint = Color.White,
                size = 15.dp,
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = state.selectedSourceName,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(3.dp))
            SfIcon(
                systemName = "chevron.down",
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.72f),
                size = 10.dp,
            )
        }
        if (visible) {
            val edgePx = with(density) { 12.dp.roundToPx() }
            val gapPx = with(density) { 6.dp.roundToPx() }
            val bottomInsetPx = with(density) { bottomInset.roundToPx() }
            // 悬浮底栏高度约 70dp + 与底栏留 8dp，换源菜单底部不能压住底栏
            val bottomBarPx = with(density) { 78.dp.roundToPx() }
            val positionProvider = remember(edgePx, gapPx, bottomInsetPx, bottomBarPx) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize,
                    ): IntOffset {
                        val maxX = (windowSize.width - popupContentSize.width - edgePx).coerceAtLeast(edgePx)
                        val x = anchorBounds.left.coerceIn(edgePx, maxX)
                        val bottomLimit = windowSize.height - bottomInsetPx - bottomBarPx - edgePx
                        val below = anchorBounds.bottom + gapPx
                        val above = anchorBounds.top - popupContentSize.height - gapPx
                        val y = if (below + popupContentSize.height <= bottomLimit) {
                            below
                        } else if (above >= edgePx) {
                            above
                        } else {
                            (bottomLimit - popupContentSize.height).coerceAtLeast(edgePx)
                        }
                        return IntOffset(x, y)
                    }
                }
            }
            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = { close() },
                properties = PopupProperties(focusable = true),
            ) {
                val shape = RoundedCornerShape(16.dp)
                val a = progress.value
                Column(
                    modifier = Modifier
                        .width(236.dp)
                        .graphicsLayer {
                            val s = 0.9f + 0.1f * a
                            scaleX = s
                            scaleY = s
                            alpha = a
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                        .shadow(16.dp, shape, clip = false)
                        .clip(shape)
                        .background(
                            Brush.verticalGradient(listOf(Color(0xE629292B), Color(0xE21B1B1D))),
                        )
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), shape)
                        .padding(vertical = 6.dp),
                ) {
                    SourceMenuRow("刷新首页", "arrow.clockwise") {
                        close()
                        onRefresh()
                    }
                    SourceMenuRow("资源库", "square.grid.2x2") {
                        closeThenNavigate(onOpenLibrary)
                    }
                    SourceMenuRow("观看记录", "clock.arrow.circlepath") {
                        closeThenNavigate(onOpenHistory)
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .height(0.5.dp)
                            .background(Color.White.copy(alpha = 0.16f)),
                    )
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = sourceListMaxHeight)
                            .height(sourceListHeight),
                    ) {
                        item(key = "source-tmdb") {
                            SourceMenuRow(
                                label = VideoSourceIds.TMDB_NAME,
                                icon = "film",
                                selected = state.selectedSourceId == VideoSourceIds.TMDB,
                                showCheck = state.selectedSourceId == VideoSourceIds.TMDB,
                            ) {
                                close()
                                onSelectSource(VideoSourceIds.TMDB)
                            }
                        }
                        itemsIndexed(imported, key = { _, source -> "source-${source.id}" }) { _, source ->
                            SourceMenuRow(
                                label = source.name,
                                icon = "film",
                                selected = state.selectedSourceId == source.id,
                                showCheck = state.selectedSourceId == source.id,
                            ) {
                                close()
                                onSelectSource(source.id)
                            }
                        }
                        if (showImportEntry) {
                            item(key = "source-import") {
                                SourceMenuRow("导入片源…", "square.and.arrow.down") {
                                    closeThenNavigate(onOpenSources)
                                }
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .height(0.5.dp)
                            .background(Color.White.copy(alpha = 0.16f)),
                    )
                    SourceMenuRow("片源管理", "slider.horizontal.3") {
                        closeThenNavigate(onOpenSources)
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceMenuRow(
    label: String,
    icon: String,
    selected: Boolean = false,
    showCheck: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .scaleClickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(
            systemName = icon,
            contentDescription = null,
            tint = if (selected) Color.White else Color.White.copy(alpha = 0.82f),
            size = 15.dp,
        )
        Spacer(Modifier.width(9.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showCheck) {
            Spacer(Modifier.width(6.dp))
            SfIcon(
                systemName = "checkmark",
                contentDescription = "当前数据源",
                tint = Color(0xFF0A84FF),
                size = 14.dp,
            )
        }
    }
}/* ------------------------------ 主色提取 ------------------------------ */

private val ambientColorCache = ConcurrentHashMap<String, Color>()

/** 从 Hero 海报取主色，按饱和度加权平均后压暗成「暗氛围色」；不依赖 Palette 库 */
internal suspend fun extractAmbientColor(context: Context, url: String?): Color? {
    if (url.isNullOrBlank()) return null
    ambientColorCache[url]?.let { return it }
    return withContext(Dispatchers.IO) {
        runCatching {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(48)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request)
            val bitmap = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
                ?: return@runCatching null
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return@runCatching null
            var rSum = 0.0
            var gSum = 0.0
            var bSum = 0.0
            var weightSum = 0.0
            val stepX = (w / 24).coerceAtLeast(1)
            val stepY = (h / 24).coerceAtLeast(1)
            val hsv = FloatArray(3)
            var y = 0
            while (y < h) {
                var x = 0
                while (x < w) {
                    val px = bitmap.getPixel(x, y)
                    val r = ((px shr 16) and 0xFF) / 255f
                    val g = ((px shr 8) and 0xFF) / 255f
                    val b = (px and 0xFF) / 255f
                    android.graphics.Color.RGBToHSV(
                        (r * 255f).toInt(),
                        (g * 255f).toInt(),
                        (b * 255f).toInt(),
                        hsv,
                    )
                    if (hsv[2] >= 0.06f) {
                        // 偏好有饱和度的像素，避免暗灰背景把主色拖脏
                        val weight = 0.30 + hsv[1] * 1.1 + hsv[2] * 0.35
                        rSum += r * weight
                        gSum += g * weight
                        bSum += b * weight
                        weightSum += weight
                    }
                    x += stepX
                }
                y += stepY
            }
            if (weightSum <= 0.0) return@runCatching null
            android.graphics.Color.RGBToHSV(
                ((rSum / weightSum) * 255f).toInt().coerceIn(0, 255),
                ((gSum / weightSum) * 255f).toInt().coerceIn(0, 255),
                ((bSum / weightSum) * 255f).toInt().coerceIn(0, 255),
                hsv,
            )
            hsv[1] = if (hsv[1] < 0.08f) 0.06f else hsv[1].coerceIn(0.38f, 0.62f)
            hsv[2] = if (hsv[2] < 0.12f) 0.16f else 0.24f
            val color = Color(android.graphics.Color.HSVToColor(hsv))
            ambientColorCache[url] = color
            color
        }.getOrNull()
    }
}

/* ------------------------------ Hero 轮播 ------------------------------ */

private fun heroAmbientKey(hero: HeroItem): String =
    "${hero.brief.sourceId}:${hero.brief.mediaType.key}:${hero.brief.tmdbId}"

/** 按当前分页进度在相邻两页主色之间线性混合：落在两页中间时正好是两页中间色 */
private fun heroAmbientColorAt(
    pagerState: PagerState,
    heroes: List<HeroItem>,
    colors: Map<String, Color>,
): Color {
    if (heroes.isEmpty()) return AmbientFallback
    val maxIndex = heroes.lastIndex
    val pos = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
        .coerceIn(0f, maxIndex.toFloat())
    val lower = pos.toInt().coerceIn(0, maxIndex)
    val upper = (lower + 1).coerceAtMost(maxIndex)
    val fraction = if (lower == upper) 0f else (pos - lower).coerceIn(0f, 1f)
    val fromColor = colors[heroAmbientKey(heroes[lower])] ?: AmbientFallback
    val toColor = colors[heroAmbientKey(heroes[upper])] ?: fromColor
    return lerp(fromColor, toColor, fraction)
}

@Composable
private fun HeroCarousel(
    heroes: List<HeroItem>,
    imageBase: String,
    heroHeight: Dp,
    heroAmbientByKey: Map<String, Color>,
    pagerState: PagerState,
    pageScrollInProgress: Boolean,
    pageVisible: Boolean,
    menuOpen: Boolean,
    onOpenDetail: (VideoBrief) -> Unit,
) {
    if (heroes.isEmpty()) return

    val context = LocalContext.current
    var isTouching by remember { mutableStateOf(false) }
    val pageScrollState = rememberUpdatedState(pageScrollInProgress)
    val menuOpenState = rememberUpdatedState(menuOpen)

    // 5 秒无操作自动滑到下一页：手指按住、分页滑动、页面纵向滚动或换源菜单展开时暂停并重新计时；
    // 离开影库 Tab（切 Tab 或进详情）时本页离场，LaunchedEffect 取消，自动轮播停止。
    LaunchedEffect(heroes.size, pagerState, pageVisible, menuOpen) {
        if (heroes.size <= 1 || !pageVisible || menuOpen) return@LaunchedEffect
        while (true) {
            // 先等交互完全结束（手指离开、分页与页面都不在滚动）
            snapshotFlow { isTouching || pagerState.isScrollInProgress || pageScrollState.value || menuOpenState.value }
                .first { !it }
            // 连续空闲 5 秒才自动翻页；期间任何触摸 / 滚动都会打断并重新计时
            val interrupted = withTimeoutOrNull(5000L) {
                snapshotFlow { isTouching || pagerState.isScrollInProgress || pageScrollState.value || menuOpenState.value }
                    .first { it }
            }
            if (interrupted == null) {
                val next = (pagerState.currentPage + 1) % heroes.size
                pagerState.animateScrollToPage(next)
            }
        }
    }

    // 预加载当前页与前后相邻页的 Hero 背景图（w1280，尺寸与 1.3 倍屏宽 × Hero 高度一致），
    // 快速连滑 / 自动轮播时下一页已就绪不白闪
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val targetWidth = with(density) { (screenWidthDp * 1.3f).roundToPx() }.coerceAtLeast(1)
    val targetHeight = with(density) { heroHeight.roundToPx() }.coerceAtLeast(1)
    LaunchedEffect(heroes, imageBase, pagerState.currentPage, targetWidth, targetHeight) {
        val count = heroes.size
        if (count == 0) return@LaunchedEffect
        val current = pagerState.currentPage.coerceIn(0, count - 1)
        val indices = if (count == 1) {
            listOf(0)
        } else {
            listOf(
                current,
                (current + 1) % count,
                (current + 2) % count,
                (current - 1 + count) % count,
            ).distinct()
        }
        val loader = context.imageLoader
        indices.forEach { idx ->
            val hero = heroes[idx]
            val url = imageUrl(imageBase, "w1280", hero.brief.backdropPath ?: hero.brief.posterPath)
            if (url != null) {
                loader.enqueue(
                    ImageRequest.Builder(context)
                        .data(url)
                        .size(targetWidth, targetHeight)
                        .build(),
                )
            }
            val logoUrl = imageUrl(imageBase, "w500", hero.logoPath)
            if (logoUrl != null) {
                loader.enqueue(ImageRequest.Builder(context).data(logoUrl).size(420, 128).build())
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .pointerInput(Unit) {
                // 记录手指是否按住 Hero：仅观察不消费，不影响 Pager 滑动与点击
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    isTouching = true
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        isTouching = false
                    }
                }
            },
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            // 左右各预组合一页，相邻页 logo 提前加载，滑入时不会白闪
            beyondViewportPageCount = 1,
            // 松手按最近一页吸附，使用 spring 动画；一次手势最多翻一页，避免连跳
            flingBehavior = PagerDefaults.flingBehavior(
                state = pagerState,
                pagerSnapDistance = PagerSnapDistance.atMost(1),
                snapAnimationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ),
        ) { page ->
            val hero = heroes[page]
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onOpenDetail(hero.brief) },
            ) {
                val pageWidthPx = constraints.maxWidth.toFloat()
                val isThirdParty = hero.brief.sourceId != VideoSourceIds.TMDB
                // 背景图：1.3 倍屏宽（requiredWidth 不受父约束截断，超出部分由页面 clipToBounds 裁掉）防止视差移动露边；
                // Crop + TopCenter 保住横版 backdrop 的人物上中部；只有背景图带视差 graphicsLayer，
                // 全程 alpha=1、不做缩放或淡入，前景文字层完全不动额外位移
                Box(
                    modifier = Modifier
                        .requiredWidth(maxWidth * 1.3f)
                        .fillMaxHeight()
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            // 背景净位移 = 页面滑动距离 × 0.3（同向）：页面自身已随 Pager 移动 (page-pos)*屏宽，
                            // 这里反向补 0.7 倍，使背景只走了 0.3 倍距离，形成视差；换源菜单展开时暂停视差位移
                            val pos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                            translationX = if (menuOpenState.value) 0f else 0.7f * (pos - page) * pageWidthPx
                        }
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            // 仅底部一小段平滑收透明，消除图片底边与整页氛围背景之间的硬边；
                            // 不压暗画面主体，避免下半截糊成色块
                            drawRect(
                                brush = heroFadeMaskBrush(0.92f),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                ) {
                    val bgUrl = imageUrl(imageBase, "w1280", hero.brief.backdropPath ?: hero.brief.posterPath)
                    Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0C))) {
                        val backdrop = hero.brief.backdropPath
                        if (isThirdParty && backdrop.isNullOrBlank()) {
                            // 第三方源暂无 TMDB 横版背景：用补全到/源站的竖版海报全屏兜底（不模糊、不做小卡），
                            // 大图候选 + Size.ORIGINAL + FilterQuality.High，Crop + TopCenter 与 TMDB 保持同一布局
                            val rawPoster = hero.brief.posterPath ?: hero.brief.backdropPath
                            if (!rawPoster.isNullOrBlank()) {
                                CmsPosterImage(
                                    rawUrl = rawPoster,
                                    contentDescription = hero.brief.title,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        } else if (!bgUrl.isNullOrBlank()) {
                            // TMDB 横版 backdrop（含为第三方源补全到的 TMDB 背景）：w1280 铺满裁切，保持原样
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(bgUrl)
                                    .apply { if (isThirdParty) crossfade(180) }
                                    .build(),
                                contentDescription = hero.brief.title,
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
                // 底部氛围渐变：终点直接用实色 ambient（alpha=1），与下方分区区域的实色氛围背景衔接；
                // 滑动中两页氛围色插值同步更新，滚动时不会因渐变位置错位露出横线
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val ambient = heroAmbientColorAt(pagerState, heroes, heroAmbientByKey)
                        drawRect(
                            Brush.verticalGradient(
                                0f to Color.Transparent,
                                0.62f to Color.Transparent,
                                0.80f to ambient.copy(alpha = 0.28f),
                                0.92f to ambient.copy(alpha = 0.68f),
                                1f to ambient,
                            ),
                        )
                    },
                )
                // 顶部状态栏压暗
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.16f to Color.Transparent,
                        ),
                    ),
                )
                // 文字区轻压暗，保证白字可读（底边回到透明，不留下边线）
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.50f to Color.Transparent,
                            0.72f to Color.Black.copy(alpha = 0.20f),
                            0.90f to Color.Black.copy(alpha = 0.08f),
                            1f to Color.Transparent,
                        ),
                    ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, bottom = 30.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val logoUrl = imageUrl(imageBase, "w500", hero.logoPath)
                    if (logoUrl != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(logoUrl).crossfade(220).build(),
                            contentDescription = hero.brief.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .widthIn(max = 210.dp)
                                .fillMaxWidth(0.55f)
                                .height(64.dp),
                        )
                    } else {
                        Text(
                            text = hero.brief.title,
                            color = LabelPrimary,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 32.sp,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    HeroMetaRow(hero)
                    if (hero.brief.overview.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = hero.brief.overview,
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        HeroDots(
            count = heroes.size,
            current = pagerState.currentPage.coerceIn(0, heroes.lastIndex),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
        )
    }
}

/**
 * 第三方源海报加载：优先尝试把 URL 里的尺寸标记换成大图规格，加载失败自动回退到原 URL；
 * Coil 显式使用 Size.ORIGINAL（不按控件尺寸下采样）+ FilterQuality.High，保证前景海报清晰。
 */
@Composable
private fun CmsPosterImage(
    rawUrl: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
) {
    if (rawUrl.isBlank()) return
    val context = LocalContext.current
    val candidates = remember(rawUrl) { cmsPosterUrlCandidates(rawUrl) }
    var candidateIndex by remember(rawUrl) { mutableStateOf(0) }
    val currentUrl = candidates.getOrElse(candidateIndex) { rawUrl }
    AsyncImage(
        model = ImageRequest.Builder(context)
            .data(currentUrl)
            .size(Size.ORIGINAL)
            .crossfade(180)
            .build(),
        contentDescription = contentDescription,
        contentScale = contentScale,
        alignment = alignment,
        filterQuality = FilterQuality.High,
        onError = {
            if (candidateIndex < candidates.lastIndex) candidateIndex += 1
        },
        modifier = modifier,
    )
}

/**
 * 生成第三方海报的大图候选 URL（不写死站点规则，仅按常见 URL 形态泛化）：
 * - 路径尺寸段 /w300/、/w500/、/w780/ -> /original/
 * - 小图词缀 _small / -thumb / _thumbnail -> _large、_original
 * - 文件名尺寸后缀 _300x.jpg / -200x300.png -> 去掉尺寸后缀
 * - 查询参数 w=300 / width=300 -> 1200，size=small -> size=large
 * 返回值最后一个始终是原 URL，供加载失败时回退。
 */
internal fun cmsPosterUrlCandidates(raw: String): List<String> {
    val original = raw.trim()
    if (original.isEmpty()) return emptyList()
    val candidates = LinkedHashSet<String>()
    val pathSize = Regex("(?i)(?<=/)w\\d{2,4}(?=/)")
    if (pathSize.containsMatchIn(original)) {
        candidates.add(original.replace(pathSize, "original"))
    }
    val smallWord = Regex("(?i)(?<=[_-])(small|thumb|thumbnail)(?=[._-]|$)")
    if (smallWord.containsMatchIn(original)) {
        candidates.add(original.replace(smallWord, "large"))
        candidates.add(original.replace(smallWord, "original"))
    }
    val dimSuffix = Regex("(?i)[_-]\\d{2,4}x\\d{2,4}(?=\\.[a-z0-9]{2,5}(?:$|[?#]))")
    if (dimSuffix.containsMatchIn(original)) {
        candidates.add(original.replace(dimSuffix, ""))
    }
    val queryWidth = Regex("(?i)([?&](?:w|width)=)\\d{2,4}")
    if (queryWidth.containsMatchIn(original)) {
        candidates.add(queryWidth.replace(original) { "${it.groupValues[1]}1200" })
    }
    val querySize = Regex("(?i)([?&]size=)(?:small|thumb|thumbnail|s|m)")
    if (querySize.containsMatchIn(original)) {
        candidates.add(querySize.replace(original) { "${it.groupValues[1]}large" })
    }
    candidates.remove(original)
    val valid = candidates.filter { it.startsWith("http://", true) || it.startsWith("https://", true) }
    return (valid + original).distinct()
}

/** Hero 信息行：金色评分小徽章 · 年份 · 分级徽章 · 类型中文，全部收在一行 */
@Composable
private fun HeroMetaRow(hero: HeroItem) {
    val score = formatScore(hero.brief.score)
    val year = hero.brief.year.takeIf { it.isNotBlank() }
    val cert = hero.certification?.takeIf { it.isNotBlank() }
    val genreText = hero.genres.filter { it.isNotBlank() }.take(2).joinToString(" · ")
        .ifBlank { hero.brief.mediaType.label }
    if (score == null && year == null && cert == null && genreText.isBlank()) return

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (score != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(1.dp, RatingGold.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SfIcon(systemName = "star.fill", contentDescription = null, tint = RatingGold, size = 11.dp)
                Spacer(Modifier.width(3.dp))
                Text(
                    text = score,
                    color = RatingGold,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        val hasMeta = year != null || cert != null || genreText.isNotBlank()
        if (score != null && hasMeta) {
            Text(
                text = "·",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        if (year != null) {
            Text(
                text = year,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        if (cert != null) {
            if (year != null) {
                Text(
                    text = "·",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            Box(
                modifier = Modifier
                    .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = cert,
                    color = Color.White.copy(alpha = 0.92f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
        if (genreText.isNotBlank()) {
            if (year != null || cert != null) {
                Text(
                    text = "·",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
            }
            Text(
                text = genreText,
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HeroDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val selected = index == current
            val width by animateDpAsState(
                targetValue = if (selected) 18.dp else 6.dp,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
                label = "heroDot",
            )
            Box(
                Modifier
                    .height(6.dp)
                    .width(width)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.45f)),
            )
        }
    }
}

/* ------------------------------ 继续观看 ------------------------------ */

/** 由一条观看进度构造续播请求：播放器按 媒体/季/集 读取已存进度，从上次播放位置继续 */
internal fun watchProgressPlaybackRequest(progress: WatchProgress): PlaybackRequest {
    val mediaType = MediaType.from(progress.mediaType) ?: MediaType.Movie
    val episode = TvEpisode(
        seasonNumber = progress.seasonNumber,
        episodeNumber = progress.episodeNumber,
        name = progress.episodeName.ifBlank { progress.title },
        overview = "",
        stillPath = null,
        runtime = null,
        airDate = null,
        score = null,
        url = progress.episodeUrl,
    )
    return PlaybackRequest(
        mediaType = mediaType,
        tmdbId = progress.tmdbId,
        title = progress.title,
        posterPath = progress.posterPath,
        backdropPath = progress.backdropPath,
        seasonNumber = progress.seasonNumber,
        episodes = listOf(episode),
        episodeIndex = 0,
        sourceId = progress.sourceId.orEmpty().ifBlank { VideoSourceIds.TMDB },
        vodId = progress.vodId.orEmpty(),
    )
}

@Composable
private fun ContinueWatchingSection(
    items: List<WatchProgress>,
    imageBase: String,
    onOpenHistory: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    Column(Modifier.padding(top = 12.dp)) {
        // 标题左，右侧数量 + 箭头，点击进入全部记录
        SectionHeader(
            title = "继续观看",
            trailingText = "${items.size}",
            onTrailingClick = onOpenHistory,
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.key }) { progress ->
                WatchProgressCard(
                    progress = progress,
                    imageBase = imageBase,
                    onClick = { onPlay(watchProgressPlaybackRequest(progress)) },
                    modifier = Modifier.width(200.dp),
                )
            }
        }
    }
}

/** 16:9 观看进度卡：卡上进度条+时长，卡下片名 + S01 · E28 · 集名；首页横滑与全部记录页共用 */
@Composable
internal fun WatchProgressCard(
    progress: WatchProgress,
    imageBase: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.scaleClickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceElevated),
        ) {
            RemoteImage(
                url = imageUrl(imageBase, "w780", progress.backdropPath ?: progress.posterPath),
                contentDescription = progress.title,
                modifier = Modifier.fillMaxSize(),
                corner = 14.dp,
                backgroundColor = SurfaceElevated,
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f)),
                ),
            )
            val fraction = if (progress.durationMs > 0) {
                (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            Text(
                text = "${formatClock(progress.positionMs)} / ${formatClock(progress.durationMs)}",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 17.dp),
            )
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f)),
            ) {
                if (fraction > 0f) {
                    Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(Color.White))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = progress.title,
            color = LabelPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        val subtitle = when {
            progress.mediaType == MediaType.Tv.key -> listOf(
                episodeCode(progress.seasonNumber, progress.episodeNumber),
                progress.episodeName,
            ).filter { it.isNotBlank() }.joinToString(" · ")
            progress.positionMs > 0 -> "已看至 ${formatClock(progress.positionMs)}"
            else -> "电影"
        }
        Text(
            text = subtitle,
            color = LabelSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/* ------------------------------ 分区海报横滑 ------------------------------ */

@Composable
private fun VideoSectionRow(
    section: VideoSection,
    imageBase: String,
    onOpenDetail: (VideoBrief) -> Unit,
    onOpenCategory: (VideoCategory) -> Unit,
    onOpenSourceLibrary: (sourceId: String, categoryId: String, title: String) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 一行约 3 张海报：屏宽减去左右 16dp 边距与两张 10dp 间距后三等分
        val cardWidth = ((maxWidth - 32.dp - 20.dp) / 3).coerceAtLeast(96.dp)
        Column(Modifier.padding(top = 22.dp)) {
            SectionHeader(
                title = section.title,
                trailingText = "更多",
                onTrailingClick = {
                    if (section.sourceId == VideoSourceIds.TMDB) {
                        onOpenCategory(section.category)
                    } else {
                        onOpenSourceLibrary(section.sourceId, section.categoryId, section.title)
                    }
                },
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = section.items,
                    key = { it.sourceKey },
                ) { brief ->
                    PosterCard(
                        brief = brief,
                        imageBase = imageBase,
                        onClick = { onOpenDetail(brief) },
                        modifier = Modifier.width(cardWidth),
                    )
                }
            }
        }
    }
}
