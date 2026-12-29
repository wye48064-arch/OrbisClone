package com.wye.orbis.ui.video

import android.app.Application
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.HeroItem
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.TvEpisode
import com.wye.orbis.data.video.VideoCategory
import com.wye.orbis.data.video.VideoHomeResult
import com.wye.orbis.data.video.VideoSection
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.data.video.WatchProgress
import com.wye.orbis.data.video.imageUrl
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

/** 影库首页 UI 状态 */
data class VideoHomeUiState(
    val loading: Boolean = true,
    val heroes: List<HeroItem> = emptyList(),
    val sections: List<VideoSection> = emptyList(),
    val continueWatching: List<WatchProgress> = emptyList(),
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
    val usedSeed: Boolean = false,
    val error: String? = null,
)

class VideoHomeViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.videoRepository
    private val _uiState = MutableStateFlow(VideoHomeUiState())
    val uiState: StateFlow<VideoHomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.videoSettingsStore.settings.collect { cfg ->
                _uiState.update { it.copy(imageBase = cfg.imageBase) }
            }
        }
        viewModelScope.launch {
            container.videoLibraryStore.progressList.collect { list ->
                _uiState.update { it.copy(continueWatching = list.take(12)) }
            }
        }
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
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
}

/**
 * 影库首页（沉浸式）：
 * Hero 全屏轮播 -> 继续观看（有记录才显示）-> 分类胶囊 -> 今日趋势/热门电影/人气剧集/高分电影/华语电影
 * 内容滚动接入底栏滚动收缩（OrbisBarScrollLink）
 */
@Composable
fun VideoScreen(
    barLink: OrbisBarScrollLink,
    onOpenDetail: (MediaType, Int) -> Unit,
    onOpenCategory: (VideoCategory) -> Unit,
    onOpenSettings: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    val vm: VideoHomeViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    DisposableEffect(barLink, listState) {
        barLink.activeScrollState = listState
        onDispose {
            if (barLink.activeScrollState === listState) barLink.activeScrollState = null
        }
    }
    val nestedConnection = barLink.barState?.nestedScrollConnection

    // 内层玻璃宿主：采样页面（Hero 大图 / 海报流），右上角设置玻璃按钮浮在采样层上方
    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack)) {
                when {
                    state.loading && state.sections.isEmpty() -> LoadingCenter()
                    state.error != null && state.sections.isEmpty() -> ErrorCenter(state.error.orEmpty(), onRetry = vm::load)
                    else -> LazyColumn(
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
                                onOpenDetail = onOpenDetail,
                            )
                        }
                        if (state.continueWatching.isNotEmpty()) {
                            item(key = "continue") {
                                ContinueWatchingSection(
                                    items = state.continueWatching,
                                    imageBase = state.imageBase,
                                    onPlay = onPlay,
                                )
                            }
                        }
                        item(key = "categories") {
                            CategoryChipsRow(onOpenCategory = onOpenCategory)
                        }
                        itemsIndexed(
                            items = state.sections,
                            key = { _, section -> section.category.key },
                        ) { index, section ->
                            EnterItem(index = index) {
                                VideoSectionRow(
                                    section = section,
                                    imageBase = state.imageBase,
                                    onOpenDetail = onOpenDetail,
                                    onOpenCategory = onOpenCategory,
                                )
                            }
                        }
                        item(key = "bottom-space") { Spacer(Modifier.height(132.dp)) }
                    }
                }
            }
        },
        overlayContent = {
            Box(Modifier.fillMaxSize()) {
                // 影库数据源设置入口（服务地址 / 图片域名 / 官方 API Key），不改全局设置页
                VideoGlassIconButton(
                    systemName = "gearshape",
                    contentDescription = "影视数据源设置",
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 6.dp, end = 14.dp),
                )
            }
        },
    )
}

/* ------------------------------ Hero 轮播 ------------------------------ */

@Composable
private fun HeroCarousel(
    heroes: List<HeroItem>,
    imageBase: String,
    onOpenDetail: (MediaType, Int) -> Unit,
) {
    if (heroes.isEmpty()) return
    val pagerState = rememberPagerState(pageCount = { heroes.size })
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val heroHeight = (screenHeight * 0.70f).coerceAtLeast(470.dp)

    // 自动轮播：拖动中暂停，每 6.5 秒切下一页
    LaunchedEffect(heroes.size) {
        if (heroes.size > 1) {
            while (true) {
                delay(6500)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % heroes.size
                    pagerState.animateScrollToPage(next)
                }
            }
        }
    }

    Box(Modifier.fillMaxWidth().height(heroHeight)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val hero = heroes[page]
            val distance = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                .absoluteValue.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // 滑动淡入 + 轻微缩放
                        alpha = 1f - 0.55f * distance
                        scaleX = 1.02f - 0.02f * distance
                        scaleY = 1.02f - 0.02f * distance
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onOpenDetail(hero.brief.mediaType, hero.brief.tmdbId) },
            ) {
                RemoteImage(
                    url = imageUrl(imageBase, "w1280", hero.brief.backdropPath ?: hero.brief.posterPath),
                    contentDescription = hero.brief.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    backgroundColor = PureBlack,
                )
                // 上下压暗，底部融进纯黑背景
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.36f),
                            0.22f to Color.Transparent,
                            0.48f to Color.Transparent,
                            0.74f to Color.Black.copy(alpha = 0.70f),
                            1f to PureBlack,
                        ),
                    ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(start = 26.dp, end = 26.dp, bottom = 34.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val logoUrl = imageUrl(imageBase, "w500", hero.logoPath)
                    if (logoUrl != null) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(logoUrl).crossfade(220).build(),
                            contentDescription = hero.brief.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth(0.68f).height(88.dp),
                        )
                    } else {
                        Text(
                            text = hero.brief.title,
                            color = LabelPrimary,
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 40.sp,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = heroMetaLine(hero),
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                    if (hero.brief.overview.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = hero.brief.overview,
                            color = Color.White.copy(alpha = 0.72f),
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
            current = pagerState.currentPage,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
        )
    }
}

private fun heroMetaLine(hero: HeroItem): String {
    val parts = mutableListOf<String>()
    formatScore(hero.brief.score)?.let { parts.add("★ $it") }
    if (hero.brief.year.isNotBlank()) parts.add(hero.brief.year)
    hero.certification?.takeIf { it.isNotBlank() }?.let { parts.add(it) }
    parts.add(hero.genres.firstOrNull() ?: hero.brief.mediaType.label)
    return parts.joinToString("  ·  ")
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
                targetValue = if (selected) 16.dp else 6.dp,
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
                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.35f)),
            )
        }
    }
}

/* ------------------------------ 继续观看 ------------------------------ */

@Composable
private fun ContinueWatchingSection(
    items: List<WatchProgress>,
    imageBase: String,
    onPlay: (PlaybackRequest) -> Unit,
) {
    Column(Modifier.padding(top = 14.dp)) {
        SectionHeader(title = "继续观看")
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items, key = { it.key }) { progress ->
                ContinueCard(
                    progress = progress,
                    imageBase = imageBase,
                    onClick = {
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
                        )
                        onPlay(
                            PlaybackRequest(
                                mediaType = mediaType,
                                tmdbId = progress.tmdbId,
                                title = progress.title,
                                posterPath = progress.posterPath,
                                backdropPath = progress.backdropPath,
                                seasonNumber = progress.seasonNumber,
                                episodes = listOf(episode),
                                episodeIndex = 0,
                            ),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ContinueCard(
    progress: WatchProgress,
    imageBase: String,
    onClick: () -> Unit,
) {
    Column(Modifier.width(264.dp).scaleClickable(onClick = onClick)) {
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

/* ------------------------------ 分类胶囊 ------------------------------ */

@Composable
private fun CategoryChipsRow(onOpenCategory: (VideoCategory) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 18.dp),
    ) {
        items(VideoCategory.entries) { category ->
            Text(
                text = category.title,
                color = LabelPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .scaleClickable { onOpenCategory(category) }
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(50))
                    .padding(horizontal = 15.dp, vertical = 8.dp),
            )
        }
    }
}

/* ------------------------------ 分区海报横滑 ------------------------------ */

@Composable
private fun VideoSectionRow(
    section: VideoSection,
    imageBase: String,
    onOpenDetail: (MediaType, Int) -> Unit,
    onOpenCategory: (VideoCategory) -> Unit,
) {
    Column(Modifier.padding(top = 22.dp)) {
        SectionHeader(
            title = section.category.title,
            trailingText = "更多",
            onTrailingClick = { onOpenCategory(section.category) },
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                items = section.items,
                key = { "${section.category.key}-${it.mediaType.key}-${it.tmdbId}" },
            ) { brief ->
                PosterCard(
                    brief = brief,
                    imageBase = imageBase,
                    onClick = { onOpenDetail(brief.mediaType, brief.tmdbId) },
                    modifier = Modifier.width(116.dp),
                )
            }
        }
    }
}