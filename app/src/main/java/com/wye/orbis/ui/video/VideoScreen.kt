package com.wye.orbis.ui.video

import android.app.Application
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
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
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.absoluteValue

/** 无主色可提取时的兜底氛围色（深暖灰，不纯黑） */
internal val AmbientFallback = Color(0xFF141210)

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
)

class VideoHomeViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.videoRepository
    private val _uiState = MutableStateFlow(VideoHomeUiState())
    val uiState: StateFlow<VideoHomeUiState> = _uiState.asStateFlow()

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
                if (changed) load()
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
 * Hero（约 55% 屏，底部融入主色氛围底）-> 继续观看（有记录才显示）-> 分类胶囊 -> TMDB 分区
 * 左上角玻璃 TMDB 数据源下拉胶囊，右上角玻璃收藏爱心圆钮；内容滚动接底栏滚动收缩
 */
@Composable
fun VideoScreen(
    barLink: OrbisBarScrollLink,
    onOpenDetail: (MediaType, Int) -> Unit,
    onOpenCategory: (VideoCategory) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFavorites: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    val vm: VideoHomeViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val screenHeight = configuration.screenHeightDp.dp
    val heroHeight: Dp = screenHeight * 0.55f
    val heroStop = (heroHeight / screenHeight).coerceIn(0.50f, 0.68f)

    DisposableEffect(barLink, listState) {
        barLink.activeScrollState = listState
        onDispose {
            if (barLink.activeScrollState === listState) barLink.activeScrollState = null
        }
    }
    val nestedConnection = barLink.barState?.nestedScrollConnection

    // Hero 轮播状态提升到页面：主色提取跟随当前页
    val heroPagerState = rememberPagerState(pageCount = { state.heroes.size })
    val heroIndex = heroPagerState.currentPage.coerceIn(0, (state.heroes.size - 1).coerceAtLeast(0))
    val currentHero = state.heroes.getOrNull(heroIndex)
    val heroKey = currentHero?.let { "${it.brief.mediaType.key}:${it.brief.tmdbId}" }

    // 保留上一页的氛围色直到新主色提取完成，避免切换 Hero 时先闪回兜底色
    var ambientTarget by remember { mutableStateOf(AmbientFallback) }
    LaunchedEffect(heroKey, state.imageBase) {
        val hero = currentHero ?: return@LaunchedEffect
        val url = imageUrl(state.imageBase, "w300", hero.brief.backdropPath ?: hero.brief.posterPath)
        extractAmbientColor(context, url)?.let { ambientTarget = it }
    }
    val ambientColor by animateColorAsState(
        targetValue = ambientTarget,
        animationSpec = tween(durationMillis = 650),
        label = "heroAmbient",
    )
    val ambientDeep = lerp(ambientColor, PureBlack, 0.55f)
    val pageBackground = remember(ambientColor, heroStop) {
        Brush.verticalGradient(
            0f to ambientColor,
            heroStop to ambientColor,
            (heroStop + 0.20f).coerceAtMost(0.90f) to ambientDeep,
            1f to PureBlack,
        )
    }

    // 内层玻璃宿主：采样页面（Hero 大图 / 海报流），左上数据源胶囊 + 右上搜索圆钮浮在采样层上方
    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(pageBackground)) {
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
                                heroHeight = heroHeight,
                                ambientColor = ambientColor,
                                pagerState = heroPagerState,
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceSwitcherCapsule(
                    officialMode = state.officialMode,
                    onSelectProxy = { vm.setOfficialMode(false) },
                    onSelectOfficial = {
                        // 没填官方 Key 时先去数据源设置页，避免切到官方后无 Key 拉不到数据
                        if (state.hasApiKey) vm.setOfficialMode(true) else onOpenSettings()
                    },
                    onOpenSettings = onOpenSettings,
                )
                Spacer(Modifier.weight(1f))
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
    officialMode: Boolean,
    onSelectProxy: () -> Unit,
    onSelectOfficial: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = if (officialMode) "TMDB 官方" else "TMDB"
    GlasmioMenu(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        itemCount = 3,
        anchor = { open ->
            GlasmioButton(onClick = open) {
                SfIcon(
                    systemName = "film",
                    contentDescription = null,
                    tint = Color.White,
                    size = 15.dp,
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Spacer(Modifier.width(3.dp))
                SfIcon(
                    systemName = "chevron.down",
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    size = 10.dp,
                )
            }
        },
    ) { backdrop, close ->
        GlasmioMenuItem(
            "TMDB 代理（免 Key）",
            {
                close()
                onSelectProxy()
            },
            backdrop = backdrop,
        )
        GlasmioMenuItem(
            "TMDB 官方（需 Key）",
            {
                close()
                onSelectOfficial()
            },
            backdrop = backdrop,
        )
        GlasmioMenuItem(
            "数据源设置…",
            {
                close()
                onOpenSettings()
            },
            systemName = "gearshape",
            backdrop = backdrop,
        )
    }
}

/* ------------------------------ 主色提取 ------------------------------ */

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

@Composable
private fun HeroCarousel(
    heroes: List<HeroItem>,
    imageBase: String,
    heroHeight: Dp,
    ambientColor: Color,
    pagerState: PagerState,
    onOpenDetail: (MediaType, Int) -> Unit,
) {
    if (heroes.isEmpty()) return

    // 自动轮播：拖动中暂停，每 6.5 秒切下一页
    LaunchedEffect(heroes.size, pagerState) {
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

    BoxWithConstraints(Modifier.fillMaxWidth().height(heroHeight)) {
        val pageWidth = maxWidth
        val pageWidthPx = with(LocalDensity.current) { pageWidth.toPx() }
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            val hero = heroes[page]
            // 页面相对视口中心的偏移：下一页方向为正，用于背景同向视差
            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onOpenDetail(hero.brief.mediaType, hero.brief.tmdbId) },
            ) {
                // 仅背景图做视差：宽度放大到 1.3 倍防露边，前景 logo/评分/简介全速跟随分页器
                val backdropUrl = imageUrl(imageBase, "w1280", hero.brief.backdropPath ?: hero.brief.posterPath)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .requiredWidth(pageWidth * 1.3f)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = -pageOffset * pageWidthPx * 0.3f
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            // 背景图底部淡出，露出底层连续氛围背景，避免 0.85 终点与下层衔接出横线
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Black,
                                    0.82f to Color.Black,
                                    1f to Color.Transparent,
                                ),
                                blendMode = BlendMode.DstIn,
                            )
                        },
                ) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF0B0B0C)))
                    if (!backdropUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(backdropUrl).crossfade(200).build(),
                            contentDescription = hero.brief.title,
                            contentScale = ContentScale.Crop,
                            alignment = Alignment.TopCenter,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                // 顶部状态栏压暗
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.45f),
                            0.16f to Color.Transparent,
                        ),
                    ),
                )
                // 底部融入氛围主色：终点与页面背景顶部同色，无纯黑断层
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.40f to Color.Transparent,
                            0.56f to ambientColor.copy(alpha = 0.28f),
                            0.70f to ambientColor.copy(alpha = 0.60f),
                            0.84f to ambientColor.copy(alpha = 0.78f),
                            1f to ambientColor.copy(alpha = 0.85f),
                        ),
                    ),
                )
                // 文字区轻压暗，保证白字可读
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.48f to Color.Transparent,
                            0.72f to Color.Black.copy(alpha = 0.26f),
                            0.90f to Color.Black.copy(alpha = 0.12f),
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

@Composable
private fun ContinueWatchingSection(
    items: List<WatchProgress>,
    imageBase: String,
    onPlay: (PlaybackRequest) -> Unit,
) {
    Column(Modifier.padding(top = 14.dp)) {
        SectionHeader(title = "继续观看", trailingText = "${items.size} 部")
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
        modifier = Modifier.padding(top = 14.dp),
    ) {
        items(VideoCategory.entries) { category ->
            VideoCategoryPill(
                text = category.title,
                selected = false,
                onClick = { onOpenCategory(category) },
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
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 一行约 3 张海报：屏宽减去左右 16dp 边距与两张 10dp 间距后三等分
        val cardWidth = ((maxWidth - 32.dp - 20.dp) / 3).coerceAtLeast(96.dp)
        Column(Modifier.padding(top = 22.dp)) {
            SectionHeader(
                title = section.category.title,
                trailingText = "更多",
                onTrailingClick = { onOpenCategory(section.category) },
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = section.items,
                    key = { "${section.category.key}-${it.mediaType.key}-${it.tmdbId}" },
                ) { brief ->
                    PosterCard(
                        brief = brief,
                        imageBase = imageBase,
                        onClick = { onOpenDetail(brief.mediaType, brief.tmdbId) },
                        modifier = Modifier.width(cardWidth),
                    )
                }
            }
        }
    }
}
