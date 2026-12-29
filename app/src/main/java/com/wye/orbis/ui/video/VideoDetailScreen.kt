package com.wye.orbis.ui.video

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.TvEpisode
import com.wye.orbis.data.video.TvSeasonSummary
import com.wye.orbis.data.video.VideoDetail
import com.wye.orbis.data.video.VideoFavorite
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.data.video.WatchProgress
import com.wye.orbis.data.video.episodeWatchedKey
import com.wye.orbis.data.video.imageUrl
import com.wye.orbis.data.video.movieWatchedKey
import com.wye.orbis.data.video.showWatchedKey
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideoDetailUiState(
    val loading: Boolean = true,
    val detail: VideoDetail? = null,
    val error: String? = null,
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
    val selectedSeason: Int? = null,
    val episodes: List<TvEpisode> = emptyList(),
    val episodesLoading: Boolean = false,
    val selectedEpisode: Int = 1,
    val isFavorite: Boolean = false,
    val isWatched: Boolean = false,
    val watchedKeys: Set<String> = emptySet(),
    val progress: WatchProgress? = null,
)

class VideoDetailViewModel(app: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.videoRepository
    private val mediaType: MediaType = MediaType.from(savedStateHandle.get<String>("mediaType")) ?: MediaType.Movie
    private val tmdbId: Int = savedStateHandle.get<Int>("tmdbId")
        ?: savedStateHandle.get<String>("tmdbId")?.toIntOrNull()
        ?: 0

    private val _uiState = MutableStateFlow(VideoDetailUiState())
    val uiState: StateFlow<VideoDetailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.videoSettingsStore.settings.collect { cfg ->
                _uiState.update { it.copy(imageBase = cfg.imageBase) }
            }
        }
        viewModelScope.launch {
            container.videoLibraryStore.favorites.collect { favorites ->
                _uiState.update {
                    it.copy(
                        isFavorite = favorites.any { f -> f.mediaType == mediaType.key && f.tmdbId == tmdbId },
                    )
                }
            }
        }
        viewModelScope.launch {
            container.videoLibraryStore.watchedKeys.collect { keys ->
                val watched = if (mediaType == MediaType.Movie) {
                    keys.contains(movieWatchedKey(mediaType, tmdbId))
                } else {
                    keys.contains(showWatchedKey(tmdbId))
                }
                _uiState.update { it.copy(watchedKeys = keys, isWatched = watched) }
            }
        }
        viewModelScope.launch {
            container.videoLibraryStore.progressList.collect { list ->
                val p = list.firstOrNull { it.mediaType == mediaType.key && it.tmdbId == tmdbId }
                _uiState.update { it.copy(progress = p) }
            }
        }
        load()
    }

    fun load() {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val detail = runCatching { repository.fetchDetail(mediaType, tmdbId) }.getOrNull()
            if (detail == null) {
                _uiState.update { it.copy(loading = false, error = "无法加载详情，请检查网络后重试") }
                return@launch
            }
            val progress = runCatching {
                container.videoLibraryStore.progressList.first()
                    .firstOrNull { it.mediaType == mediaType.key && it.tmdbId == tmdbId }
            }.getOrNull()
            val seasons = detail.seasons.filter { it.seasonNumber >= 1 }.ifEmpty { detail.seasons }
            val progressSeason = progress?.seasonNumber
            val initialSeason = seasons.firstOrNull { it.seasonNumber == progressSeason }?.seasonNumber
                ?: seasons.firstOrNull()?.seasonNumber
            val initialEpisode = progress
                ?.takeIf { it.seasonNumber == initialSeason && it.episodeNumber > 0 }
                ?.episodeNumber ?: 1
            _uiState.update {
                it.copy(
                    loading = false,
                    detail = detail,
                    selectedSeason = initialSeason,
                    selectedEpisode = initialEpisode,
                    progress = progress,
                    error = null,
                )
            }
            if (mediaType == MediaType.Tv && initialSeason != null) loadSeason(initialSeason)
        }
    }

    private fun loadSeason(seasonNumber: Int) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    episodesLoading = true,
                    episodes = if (it.selectedSeason == seasonNumber) it.episodes else emptyList(),
                )
            }
            val episodes = runCatching { repository.fetchSeason(tmdbId, seasonNumber) }.getOrDefault(emptyList())
            if (_uiState.value.selectedSeason == seasonNumber) {
                val first = episodes.minByOrNull { it.episodeNumber }?.episodeNumber ?: 1
                val keep = episodes.any { it.episodeNumber == _uiState.value.selectedEpisode }
                _uiState.update {
                    it.copy(
                        episodes = episodes,
                        episodesLoading = false,
                        selectedEpisode = if (keep) it.selectedEpisode else first,
                    )
                }
            }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        if (_uiState.value.selectedSeason == seasonNumber) return
        _uiState.update { it.copy(selectedSeason = seasonNumber, selectedEpisode = 1, episodes = emptyList()) }
        loadSeason(seasonNumber)
    }

    fun selectEpisode(episodeNumber: Int) {
        _uiState.update { it.copy(selectedEpisode = episodeNumber) }
    }

    fun refresh() {
        load()
    }

    fun toggleFavorite() {
        val detail = _uiState.value.detail ?: return
        viewModelScope.launch {
            container.videoLibraryStore.toggleFavorite(
                VideoFavorite(
                    mediaType = mediaType.key,
                    tmdbId = tmdbId,
                    title = detail.title,
                    posterPath = detail.posterPath,
                    backdropPath = detail.backdropPath,
                    year = detail.year,
                    score = detail.score,
                    addedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun toggleWatched() {
        val key = if (mediaType == MediaType.Movie) movieWatchedKey(mediaType, tmdbId) else showWatchedKey(tmdbId)
        val target = !_uiState.value.isWatched
        viewModelScope.launch { container.videoLibraryStore.setWatched(key, target) }
    }

    /** 组装播放请求：剧集优先续播上次看到的那一集，否则播放当前选中的集 */
    fun buildPlaybackRequest(): PlaybackRequest? {
        val s = _uiState.value
        val d = s.detail ?: return null
        return if (mediaType == MediaType.Tv) {
            val season = s.selectedSeason ?: 1
            val list = s.episodes
            val progress = s.progress?.takeIf { p ->
                p.mediaType == MediaType.Tv.key && p.seasonNumber == season && p.episodeNumber > 0 &&
                    list.any { it.episodeNumber == p.episodeNumber }
            }
            val targetEp = progress?.episodeNumber ?: s.selectedEpisode
            val episodes = if (list.isNotEmpty()) {
                list
            } else {
                listOf(TvEpisode(season, targetEp, "第 $targetEp 集", d.overview, null, null, null, null))
            }
            val index = episodes.indexOfFirst { it.episodeNumber == targetEp }.let { if (it < 0) 0 else it }
            PlaybackRequest(mediaType, tmdbId, d.title, d.posterPath, d.backdropPath, season, episodes, index)
        } else {
            val ep = TvEpisode(0, 0, d.title, d.overview, d.backdropPath, d.runtimeMinutes, d.releaseDate, d.score)
            PlaybackRequest(mediaType, tmdbId, d.title, d.posterPath, d.backdropPath, 0, listOf(ep), 0)
        }
    }
}

/**
 * 详情页（整页跳转，非抽屉）：
 * 全屏背景 + clearlogo（没有则大标题字）+ 玻璃返回 / 搜索 / 更多
 * 评分分级、时长·日期·清晰度、类型、白色胶囊播放钮（有进度带填充）、已看/收藏、简介
 * 剧集：季选择器 + 集数胶囊 + 横向剧照卡（选中描边 / 已看打勾）
 */
@Composable
fun VideoDetailScreen(
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    val vm: VideoDetailViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    var menuOpen by remember { mutableStateOf(false) }
    val detail = state.detail
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val heroHeight = (screenHeight * 0.56f).coerceAtLeast(430.dp)

    val blurUrl = imageUrl(state.imageBase, "w780", detail?.backdropPath ?: detail?.posterPath)
    val sharpUrl = imageUrl(state.imageBase, "w1280", detail?.backdropPath ?: detail?.posterPath)
    val logoUrl = imageUrl(state.imageBase, "w500", detail?.logoPath)

    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack)) {
                // 背景主色氛围模糊：把整幅背景图放大 + 高斯模糊铺在内容后面，向下渐隐到纯黑，不断层
                if (blurUrl != null && detail != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(blurUrl).crossfade(260).build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(heroHeight + 160.dp)
                            .blur(54.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                            .graphicsLayer {
                                alpha = 0.62f
                                scaleX = 1.3f
                                scaleY = 1.3f
                            },
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .height(heroHeight + 160.dp)
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.45f to PureBlack.copy(alpha = 0.35f),
                                    1f to PureBlack,
                                ),
                            ),
                    )
                }
                when {
                    state.loading && detail == null -> LoadingCenter()
                    detail == null -> ErrorCenter(
                        message = state.error ?: "无法加载详情",
                        onRetry = vm::refresh,
                    )
                    else -> Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState),
                    ) {
                        DetailHero(
                            detail = detail,
                            sharpUrl = sharpUrl,
                            logoUrl = logoUrl,
                            heroHeight = heroHeight,
                            scrollValue = scrollState.value,
                        )
                        DetailInfo(
                            state = state,
                            detail = detail,
                            onPlay = { vm.buildPlaybackRequest()?.let(onPlay) },
                            onToggleWatched = vm::toggleWatched,
                            onToggleFavorite = vm::toggleFavorite,
                        )
                        if (detail.mediaType == MediaType.Tv) {
                            val seasons = detail.seasons.filter { it.seasonNumber >= 1 }.ifEmpty { detail.seasons }
                            if (seasons.isNotEmpty()) {
                                val selectedSeason = state.selectedSeason ?: seasons.first().seasonNumber
                                val seasonName = seasons.firstOrNull { it.seasonNumber == selectedSeason }?.name
                                    ?: "第 $selectedSeason 季"
                                TvEpisodeSection(
                                    state = state,
                                    seasons = seasons,
                                    selectedSeason = selectedSeason,
                                    seasonName = seasonName,
                                    onSelectSeason = vm::selectSeason,
                                    onSelectEpisode = vm::selectEpisode,
                                )
                            }
                        }
                        Spacer(Modifier.navigationBarsPadding().height(56.dp))
                    }
                }
            }
        },
        overlayContent = {
            // 顶部玻璃按钮：返回 / 搜索 / 更多（直接叠在背景图上采样）
            Box(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VideoGlassIconButton(
                        systemName = "chevron.backward",
                        contentDescription = "返回",
                        onClick = onBack,
                    )
                    Spacer(Modifier.weight(1f))
                    VideoGlassIconButton(
                        systemName = "magnifyingglass",
                        contentDescription = "搜索",
                        onClick = onOpenSearch,
                    )
                    Spacer(Modifier.width(8.dp))
                    Box {
                        VideoGlassIconButton(
                            systemName = "ellipsis",
                            contentDescription = "更多",
                            onClick = { menuOpen = true },
                        )
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = SurfaceElevated,
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (state.isFavorite) "取消收藏" else "收藏", color = LabelPrimary) },
                                onClick = {
                                    menuOpen = false
                                    vm.toggleFavorite()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (state.isWatched) "取消已看" else "标记已看", color = LabelPrimary) },
                                onClick = {
                                    menuOpen = false
                                    vm.toggleWatched()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("刷新", color = LabelPrimary) },
                                onClick = {
                                    menuOpen = false
                                    vm.refresh()
                                },
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun DetailHero(
    detail: VideoDetail,
    sharpUrl: String?,
    logoUrl: String?,
    heroHeight: Dp,
    scrollValue: Int,
) {
    Box(Modifier.fillMaxWidth().height(heroHeight).clipToBounds()) {
        if (sharpUrl != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(sharpUrl).crossfade(260).build(),
                contentDescription = detail.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight + 90.dp)
                    .graphicsLayer {
                        // 视差：背景比内容滚动慢
                        translationY = scrollValue * 0.4f
                        scaleX = 1.04f
                        scaleY = 1.04f
                    },
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.30f),
                    0.28f to Color.Transparent,
                    0.60f to Color.Transparent,
                    1f to PureBlack,
                ),
            ),
        )
        if (logoUrl != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(logoUrl).crossfade(260).build(),
                contentDescription = detail.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 34.dp, end = 34.dp, bottom = 16.dp)
                    .fillMaxWidth(0.68f)
                    .height(86.dp),
            )
        } else {
            Text(
                text = detail.title,
                color = LabelPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 36.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 30.dp, vertical = 18.dp),
            )
        }
    }
}

@Composable
private fun DetailInfo(
    state: VideoDetailUiState,
    detail: VideoDetail,
    onPlay: () -> Unit,
    onToggleWatched: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    var introExpanded by rememberSaveable(detail.tmdbId) { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 评分 + 分级
        Row(verticalAlignment = Alignment.CenterVertically) {
            val score = formatScore(detail.score)
            if (score != null) {
                SfIcon(systemName = "star.fill", contentDescription = null, tint = Color.White, size = 13.dp)
                Spacer(Modifier.width(4.dp))
                Text(score, color = LabelPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            val cert = detail.certification
            if (!cert.isNullOrBlank()) {
                if (score != null) Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(cert, color = Color.White.copy(alpha = 0.9f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        // 时长 · 日期 · 清晰度
        Text(
            text = detailMetaLine(detail.runtimeMinutes, detail.releaseDate, detail.year),
            color = Color.White.copy(alpha = 0.86f),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        // 类型
        if (detail.genres.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = detail.genres.joinToString(" · "),
                color = Color.White.copy(alpha = 0.92f),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(18.dp))
        // 白色胶囊播放钮：有观看进度时胶囊内按比例填充
        val progress = state.progress
        val fraction = if (progress != null && progress.durationMs > 0) {
            (progress.positionMs.toFloat() / progress.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val hasProgress = fraction > 0.01f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 2.dp)
                .scaleClickable(onClick = onPlay)
                .clip(RoundedCornerShape(50))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            if (hasProgress) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(SystemBlue))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SfIcon(systemName = "play.fill", contentDescription = null, tint = PureBlack, size = 16.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (hasProgress) "继续播放" else "播放",
                    color = PureBlack,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        // 已看 / 收藏
        Row(
            horizontalArrangement = Arrangement.spacedBy(44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(44.dp).scaleClickable(onClick = onToggleWatched),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = if (state.isWatched) "checkmark.circle.fill" else "checkmark.circle",
                    contentDescription = "已看",
                    tint = if (state.isWatched) SystemBlue else Color.White.copy(alpha = 0.85f),
                    size = 26.dp,
                )
            }
            Box(
                modifier = Modifier.size(44.dp).scaleClickable(onClick = onToggleFavorite),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = if (state.isFavorite) "heart.fill" else "heart",
                    contentDescription = "收藏",
                    tint = if (state.isFavorite) SystemBlue else Color.White.copy(alpha = 0.85f),
                    size = 26.dp,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        // 简介
        val overview = detail.overview.ifBlank { "暂无简介" }
        Column(Modifier.fillMaxWidth()) {
            Text(
                text = overview,
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 14.sp,
                lineHeight = 21.sp,
                maxLines = if (introExpanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (overview.length > 90) {
                Text(
                    text = if (introExpanded) "收起" else "展开",
                    color = SystemBlue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .scaleClickable { introExpanded = !introExpanded }
                        .padding(vertical = 6.dp),
                )
            }
        }
    }
}

/* ------------------------------ 剧集：季选择 + 集数胶囊 + 剧照卡 ------------------------------ */

@Composable
private fun TvEpisodeSection(
    state: VideoDetailUiState,
    seasons: List<TvSeasonSummary>,
    selectedSeason: Int,
    seasonName: String,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisode: (Int) -> Unit,
) {
    val episodes = state.episodes
    var seasonMenuOpen by remember { mutableStateOf(false) }
    val capsuleState = rememberLazyListState()
    val stillState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val tmdbId = state.detail?.tmdbId ?: 0
    val showWatchedAll = state.isWatched

    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                Row(
                    modifier = Modifier.scaleClickable { seasonMenuOpen = true }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(seasonName, color = LabelPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    SfIcon(systemName = "chevron.down", contentDescription = "选择季", tint = LabelPrimary, size = 12.dp)
                }
                DropdownMenu(
                    expanded = seasonMenuOpen,
                    onDismissRequest = { seasonMenuOpen = false },
                    containerColor = SurfaceElevated,
                ) {
                    seasons.forEach { season ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = season.name + if (season.episodeCount > 0) "（${season.episodeCount} 集）" else "",
                                    color = if (season.seasonNumber == selectedSeason) SystemBlue else LabelPrimary,
                                )
                            },
                            onClick = {
                                seasonMenuOpen = false
                                onSelectSeason(season.seasonNumber)
                            },
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            val countText = when {
                state.episodesLoading -> "加载中…"
                episodes.isNotEmpty() -> "共 ${episodes.size} 集"
                else -> ""
            }
            if (countText.isNotEmpty()) {
                Text(countText, color = LabelSecondary, fontSize = 13.sp)
            }
        }

        if (episodes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            LazyRow(
                state = capsuleState,
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(episodes, key = { _, ep -> ep.episodeNumber }) { index, ep ->
                    val selected = ep.episodeNumber == state.selectedEpisode
                    val watched = showWatchedAll ||
                        state.watchedKeys.contains(episodeWatchedKey(tmdbId, ep.seasonNumber, ep.episodeNumber))
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .scaleClickable {
                                    onSelectEpisode(ep.episodeNumber)
                                    scope.launch {
                                        capsuleState.animateScrollToItem(index)
                                        stillState.animateScrollToItem(index)
                                    }
                                }
                                .clip(CircleShape)
                                .background(if (selected) Color.White else Color.White.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = ep.episodeNumber.toString(),
                                color = if (selected) PureBlack else LabelPrimary,
                                fontSize = 14.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                        if (watched && !selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(13.dp)
                                    .clip(CircleShape)
                                    .background(SystemBlue),
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon(systemName = "checkmark", contentDescription = "已看", tint = Color.White, size = 7.dp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            LazyRow(
                state = stillState,
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(episodes, key = { _, ep -> "still-${ep.episodeNumber}" }) { index, ep ->
                    val watched = showWatchedAll ||
                        state.watchedKeys.contains(episodeWatchedKey(tmdbId, ep.seasonNumber, ep.episodeNumber))
                    EpisodeStillCard(
                        episode = ep,
                        imageBase = state.imageBase,
                        selected = ep.episodeNumber == state.selectedEpisode,
                        watched = watched,
                        onClick = {
                            onSelectEpisode(ep.episodeNumber)
                            scope.launch {
                                capsuleState.animateScrollToItem(index)
                                stillState.animateScrollToItem(index)
                            }
                        },
                    )
                }
            }
        } else if (!state.episodesLoading && state.detail?.fromSeed == true) {
            // 种子兜底时 TMDB 不可用拿不到集数，这里不展示空壳占位
        }
    }
}

@Composable
private fun EpisodeStillCard(
    episode: TvEpisode,
    imageBase: String,
    selected: Boolean,
    watched: Boolean,
    onClick: () -> Unit,
) {
    Column(Modifier.width(232.dp).scaleClickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            RemoteImage(
                url = imageUrl(imageBase, "w500", episode.stillPath),
                contentDescription = episode.name,
                modifier = Modifier.fillMaxSize(),
                corner = 12.dp,
                backgroundColor = SurfaceElevated,
            )
            if (selected) {
                Box(Modifier.matchParentSize().border(2.dp, Color.White, RoundedCornerShape(12.dp)))
            }
            if (watched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f)),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(systemName = "checkmark", contentDescription = "已看", tint = Color.White, size = 11.dp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "E${episode.episodeNumber.toString().padStart(2, '0')} · ${episode.name}",
            color = LabelPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (episode.overview.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = episode.overview,
                color = LabelSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}