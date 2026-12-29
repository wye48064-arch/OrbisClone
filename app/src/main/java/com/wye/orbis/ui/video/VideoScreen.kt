package com.wye.orbis.ui.video

import android.app.Application
import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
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
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow

/** 无主色可提取时的兜底氛围色（深暖灰，不纯黑） */
internal val AmbientFallback = Color(0xFF141210)

/**
 * 整页唯一一层连续氛围背景：顶部为 Hero 海报主色，沿整屏高度平滑过渡到底部纯黑。
 * 用幂次曲线均匀采样色标，单一竖向渐变完成，不做分段拼接、不叠第二层背景，因此不会出现横线或色块分界。
 */
internal fun ambientPageBrush(ambient: Color): Brush {
    val steps = 24
    val stops = Array(steps + 1) { i ->
        val t = i / steps.toFloat()
        t to lerp(ambient, PureBlack, t.pow(1.35f))
    }
    return Brush.verticalGradient(colorStops = stops)
}

/**
 * Hero 图片层的底部渐隐遮罩（配合 BlendMode.DstIn 使用）：
 * [fadeStart] 以上完全不透明，之后按 smoothstep 平滑衰减，底边 alpha 精确归零，直接透出下方连续氛围背景。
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
                // 最近有进展的排最前；首页展示全部记录，右上角数量与「全部记录」页保持一致
                _uiState.update { it.copy(continueWatching = list.sortedByDescending { p -> p.updatedAt }) }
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
 * Hero（约 55% 屏，底部融入主色氛围底）-> 继续观看（有记录才显示，无记录时下方分区直接上移）-> TMDB 分区（标题右侧「更多」进分类）
 * 左上角玻璃 TMDB 数据源下拉胶囊，右上角玻璃收藏爱心圆钮；内容滚动接底栏滚动收缩
 */
@Composable
fun VideoScreen(
    barLink: OrbisBarScrollLink,
    onOpenDetail: (MediaType, Int) -> Unit,
    onOpenCategory: (VideoCategory) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenHistory: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    val vm: VideoHomeViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val screenHeight = configuration.screenHeightDp.dp
    val heroHeight: Dp = (screenHeight * 0.55f).coerceAtLeast(380.dp)

    DisposableEffect(barLink, listState) {
        barLink.activeScrollState = listState
        onDispose {
            if (barLink.activeScrollState === listState) barLink.activeScrollState = null
        }
    }
    val nestedConnection = barLink.barState?.nestedScrollConnection

    // Hero 轮播状态提升到页面：背景层视差、氛围色插值、自动翻页共享同一个 PagerState
    val heroPagerState = rememberPagerState(pageCount = { state.heroes.size })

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
                        // 整页唯一一层连续氛围背景：主色随滑动进度实时混合，从顶部一路渐变到屏幕底部纯黑
                        val ambient = heroAmbientColorAt(heroPagerState, state.heroes, heroAmbientByKey)
                        drawRect(brush = ambientPageBrush(ambient))
                    },
            ) {
                when {
                    state.loading && state.sections.isEmpty() -> LoadingCenter()
                    state.error != null && state.sections.isEmpty() -> ErrorCenter(state.error.orEmpty(), onRetry = vm::load)
                    else -> {
                        if (state.heroes.isNotEmpty()) {
                            HeroParallaxBackground(
                                heroes = state.heroes,
                                imageBase = state.imageBase,
                                pagerState = heroPagerState,
                                heroHeight = heroHeight,
                                listState = listState,
                            )
                        }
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
                                    pagerState = heroPagerState,
                                    pageScrollInProgress = listState.isScrollInProgress,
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

private fun heroAmbientKey(hero: HeroItem): String =
    "${hero.brief.mediaType.key}:${hero.brief.tmdbId}"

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

/** Hero 背景图向下延伸到「继续观看」区下方的额外高度，底部渐变遮罩融进整页氛围背景 */
private val HeroBgExtraHeight = 300.dp

/**
 * Hero 视差背景层：独立于前景分页器绘制在页面底部，高度延伸到继续观看区下方；
 * 滑动时背景按「页面滑动距离 × 0.3」同方向平移（宽度放大到屏宽 1.3 倍防露边），
 * 与全速横移的前景形成视差；底部用 DstIn 渐变遮罩渐隐为透明，透出连续氛围渐变。
 */
@Composable
private fun HeroParallaxBackground(
    heroes: List<HeroItem>,
    imageBase: String,
    pagerState: PagerState,
    heroHeight: Dp,
    listState: LazyListState,
) {
    if (heroes.isEmpty()) return
    val bgHeight = heroHeight + HeroBgExtraHeight
    val density = LocalDensity.current
    val heroHeightPx = with(density) { heroHeight.toPx() }
    val maxIndex = heroes.lastIndex
    val fadeStart = ((heroHeight / bgHeight) + 0.03f).coerceIn(0.55f, 0.85f)

    val lowerIndex by remember(heroes) {
        derivedStateOf {
            val pos = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, maxIndex.toFloat())
            pos.toInt().coerceIn(0, maxIndex)
        }
    }
    val upperIndex by remember(heroes) {
        derivedStateOf {
            val pos = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, maxIndex.toFloat())
            (pos.toInt() + 1).coerceIn(0, maxIndex)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(bgHeight)
            .graphicsLayer {
                // 纵向跟随首页列表一起滚动，滚过 Hero 时渐隐，避免停在下方分区内容后面影响可读性
                val scroll = if (listState.firstVisibleItemIndex == 0) {
                    listState.firstVisibleItemScrollOffset.toFloat()
                } else {
                    heroHeightPx
                }
                translationY = -scroll
                val fadeFrom = heroHeightPx * 0.55f
                alpha = (1f - ((scroll - fadeFrom) / (heroHeightPx - fadeFrom).coerceAtLeast(1f)))
                    .coerceIn(0f, 1f)
            }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = heroFadeMaskBrush(fadeStart),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        val layerWidth = maxWidth * 1.3f
        val widthPx = constraints.maxWidth.toFloat()
        // 当前页（下层）不透明铺底、目标页（上层）按进度淡入；按页面 key 复用同一条图片节点，
        // 越过整页边界时不会重新创建 AsyncImage/请求，避免吸附瞬间闪黑。
        // 两层均按「滑动距离 × 0.3」同向平移：左移最多 0.3 屏宽，1.3 倍宽刚好不露边。
        val pages = if (upperIndex != lowerIndex) listOf(lowerIndex, upperIndex) else listOf(lowerIndex)
        pages.forEach { index ->
            val isUpper = index != lowerIndex
            key(heroAmbientKey(heroes[index])) {
                HeroBgImage(
                    hero = heroes[index],
                    imageBase = imageBase,
                    modifier = Modifier
                        .width(layerWidth)
                        .height(bgHeight)
                        .graphicsLayer {
                            val pos = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                                .coerceIn(0f, maxIndex.toFloat())
                            translationX = (index - pos) * widthPx * 0.3f
                            alpha = if (isUpper) {
                                (pos - pos.toInt()).coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                        },
                )
            }
        }
        // 继续观看 / 分区所在的图片下半段轻压暗，保证白字可读；底边随遮罩一起渐隐，不留边线
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.56f to Color.Transparent,
                        0.72f to Color.Black.copy(alpha = 0.18f),
                        0.88f to Color.Black.copy(alpha = 0.36f),
                        1f to Color.Black.copy(alpha = 0.48f),
                    ),
                ),
        )
    }
}

@Composable
private fun HeroBgImage(
    hero: HeroItem,
    imageBase: String,
    modifier: Modifier,
) {
    Box(modifier.background(Color(0xFF0B0B0C))) {
        val url = imageUrl(imageBase, "w1280", hero.brief.backdropPath ?: hero.brief.posterPath)
        if (!url.isNullOrBlank()) {
            // 不使用 Coil 自带 crossfade：换页时的渐隐由视差层的上层 alpha 统一处理，避免吸附瞬间叠出旧图残影
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun HeroCarousel(
    heroes: List<HeroItem>,
    imageBase: String,
    heroHeight: Dp,
    pagerState: PagerState,
    pageScrollInProgress: Boolean,
    onOpenDetail: (MediaType, Int) -> Unit,
) {
    if (heroes.isEmpty()) return

    val context = LocalContext.current
    var isTouching by remember { mutableStateOf(false) }
    val pageScrollState = rememberUpdatedState(pageScrollInProgress)

    // 5 秒无操作自动滑到下一页：手指按住、分页滑动或页面纵向滚动时暂停并重新计时；
    // 离开影库 Tab（切 Tab 或进详情）时本页离场，LaunchedEffect 取消，自动轮播停止。
    LaunchedEffect(heroes.size, pagerState) {
        if (heroes.size <= 1) return@LaunchedEffect
        while (true) {
            // 先等交互完全结束（手指离开、分页与页面都不在滚动）
            snapshotFlow { isTouching || pagerState.isScrollInProgress || pageScrollState.value }
                .first { !it }
            // 连续空闲 5 秒才自动翻页；期间任何触摸 / 滚动都会打断并重新计时
            val interrupted = withTimeoutOrNull(5000L) {
                snapshotFlow { isTouching || pagerState.isScrollInProgress || pageScrollState.value }
                    .first { it }
            }
            if (interrupted == null) {
                val next = (pagerState.currentPage + 1) % heroes.size
                pagerState.animateScrollToPage(next)
            }
        }
    }

    // 预加载当前页与前后相邻页的视差背景图（w1280，尺寸与背景层 1.3 倍屏宽 × 延伸高度一致），
    // 快速连滑 / 自动轮播时下一页已就绪不白闪
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val targetWidth = with(density) { (screenWidthDp * 1.3f).roundToPx() }.coerceAtLeast(1)
    val targetHeight = with(density) { (heroHeight + HeroBgExtraHeight).roundToPx() }.coerceAtLeast(1)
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onOpenDetail(hero.brief.mediaType, hero.brief.tmdbId) },
            ) {
                // 前景页只放 logo / 评分行 / 简介（整页随 Pager 全速横移）；
                // 背景图由后方 HeroParallaxBackground 以 0.3 倍速视差绘制，底部遮罩渐隐进整页氛围背景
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
                            0.46f to Color.Transparent,
                            0.70f to Color.Black.copy(alpha = 0.26f),
                            0.88f to Color.Black.copy(alpha = 0.12f),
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
    )
}

@Composable
private fun ContinueWatchingSection(
    items: List<WatchProgress>,
    imageBase: String,
    onOpenHistory: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    Column(Modifier.padding(top = 18.dp)) {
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
                    modifier = Modifier.width(264.dp),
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
