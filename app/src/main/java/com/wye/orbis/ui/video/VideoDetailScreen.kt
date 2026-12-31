package com.wye.orbis.ui.video

import com.wye.orbis.ui.components.headerEdge

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import com.wye.orbis.ui.components.OrbisDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.VideoCast
import com.wye.orbis.data.video.VideoDetail
import com.wye.orbis.data.video.VideoFavorite
import com.wye.orbis.data.video.VideoSource
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.data.video.VideoMetadata
import com.wye.orbis.data.video.VideoMetadataEnricher
import com.wye.orbis.data.video.VideoSourceIds
import com.wye.orbis.data.video.VideoSourcePreference
import com.wye.orbis.data.video.SourceSearchProgress
import com.wye.orbis.data.video.VideoSourceSearchRow
import com.wye.orbis.data.video.WatchProgress
import com.wye.orbis.data.video.episodeWatchedKey
import com.wye.orbis.data.video.imageUrl
import com.wye.orbis.data.video.matchesFilm
import com.wye.orbis.data.video.movieWatchedKey
import com.wye.orbis.data.video.searchAllVideoSources
import com.wye.orbis.data.video.showWatchedKey
import com.wye.orbis.data.video.sortVideoSourceRows
import com.wye.orbis.data.video.titleIdentityKey
import com.wye.orbis.data.video.tmdbIdentityKey
import com.wye.orbis.ui.components.GlassMenuEntry
import com.wye.orbis.ui.components.GlassPopupMenu
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.components.PageGlassHost
import com.wye.orbis.ui.components.OrbisIconButton
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 媒体信息卡一行（视频 / 音频轨道），只有接了播放源读到 Media3 轨道后才会有数据 */
data class MediaTrackRow(val label: String, val value: String)

/** 媒体信息双卡：视频 / 音频；没接播放源时为 null，整区隐藏不编造 */
data class MediaInfoCards(
    val video: List<MediaTrackRow> = emptyList(),
    val audio: List<MediaTrackRow> = emptyList(),
)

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
    val mediaInfo: MediaInfoCards? = null,
    val metadata: VideoMetadata? = null,
    /** 当前选中的播放源（TMDB 或某个已导入源）/ vodId */
    val selectedSourceId: String = VideoSourceIds.TMDB,
    val selectedSourceName: String = VideoSourceIds.TMDB_NAME,
    val selectedVodId: String = "",
    /** 统一影片身份：能匹配 TMDB 时为 mediaType:tmdbId，否则 title:mediaType:规范化片名:年份 */
    val canonicalTmdbId: Int = 0,
    val canonicalIdentityKey: String = "",
    val canonicalYear: String = "",
    val hasTmdbIdentity: Boolean = false,
    /** 资源来源切源请求进行中 */
    val sourceSwitching: Boolean = false,
    /** TMDB 点播放自动找源进行中（显示「正在寻找最佳资源…」） */
    val autoSourceSearching: Boolean = false,
    /** 自动找源失败/无结果提示 */
    val autoSourceMessage: String? = null,
    /** TMDB 详情页「资源来源」：已导入第三方源数量 / 搜索进度 / 搜到一个先显示一个的结果 */
    val importedSourcesCount: Int = 0,
    val sourceSearchRows: List<VideoSourceSearchRow> = emptyList(),
    val sourceProgress: SourceSearchProgress? = null,
    val sourceSearchLoading: Boolean = false,
    val sourceSearchFinished: Boolean = false,
)

class VideoDetailViewModel(app: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.videoRepository
    private val mediaType: MediaType = MediaType.from(savedStateHandle.get<String>("mediaType")) ?: MediaType.Movie
    private val tmdbId: Int = savedStateHandle.get<Int>("tmdbId")
        ?: savedStateHandle.get<String>("tmdbId")?.toIntOrNull()
        ?: 0
    private val initialSourceId: String = savedStateHandle.get<String>("sourceId")?.takeIf { it.isNotBlank() }
        ?: VideoSourceIds.TMDB
    private val initialVodId: String = savedStateHandle.get<String>("vodId").orEmpty()
    private val isTmdbRoute: Boolean get() = initialSourceId == VideoSourceIds.TMDB

    private val _uiState = MutableStateFlow(VideoDetailUiState())
    val uiState: StateFlow<VideoDetailUiState> = _uiState.asStateFlow()
    private var sourceSearchJob: Job? = null
    private var sourceSearchSignature: String? = null
    private var sourceSwitchJob: Job? = null
    private var autoPlayJob: Job? = null
    private var preferredAppliedIdentity: String? = null

    init {
        viewModelScope.launch {
            container.videoSourceStore.state.collect { src ->
                val imported = src.imported
                _uiState.update { it.copy(importedSourcesCount = imported.size) }
                val d = _uiState.value.detail
                if (d != null) {
                    startSourceSearch(d, imported)
                }
            }
        }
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
                _uiState.update { st ->
                    val d = st.detail
                    val p = list.firstOrNull {
                        it.matchesFilm(
                            mediaTypeKey = d?.mediaType?.key ?: mediaType.key,
                            identityKey = st.canonicalIdentityKey,
                            title = d?.title.orEmpty(),
                            year = st.canonicalYear.ifBlank { d?.year },
                        )
                    }
                    st.copy(progress = p)
                }
            }
        }
        load()
    }

    fun load() {
        preferredAppliedIdentity = null
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val detail = if (initialSourceId != VideoSourceIds.TMDB && initialVodId.isNotBlank()) {
                val source = container.videoSourceStore.snapshot().find(initialSourceId)
                if (source == null) {
                    null
                } else {
                    runCatching { container.videoCmsRepository.fetchDetail(source, initialVodId) }.getOrNull()
                }
            } else {
                runCatching { repository.fetchDetail(mediaType, tmdbId) }.getOrNull()
            }
            if (detail == null) {
                _uiState.update { it.copy(loading = false, error = "无法加载详情，请检查片源或网络后重试") }
                return@launch
            }
            val initialKey = if (isTmdbRoute) {
                tmdbIdentityKey(mediaType, tmdbId)
            } else {
                titleIdentityKey(detail.mediaType, detail.title, detail.year)
            }
            val initialTmdbId = if (isTmdbRoute) tmdbId else 0
            val progress = runCatching {
                container.videoLibraryStore.progressList.first().firstOrNull {
                    it.matchesFilm(detail.mediaType.key, initialKey, detail.title, detail.year)
                }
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
                    selectedSourceId = if (detail.isCms) detail.sourceId else VideoSourceIds.TMDB,
                    selectedSourceName = if (detail.isCms) detail.sourceName else VideoSourceIds.TMDB_NAME,
                    selectedVodId = detail.vodId,
                    canonicalTmdbId = initialTmdbId,
                    canonicalIdentityKey = initialKey,
                    canonicalYear = detail.year,
                    hasTmdbIdentity = isTmdbRoute,
                )
            }
            if (mediaType == MediaType.Tv && initialSeason != null) loadSeason(initialSeason)
            val imported = container.videoSourceStore.snapshot().imported
            _uiState.update { it.copy(importedSourcesCount = imported.size) }
            startSourceSearch(detail, imported)
            maybeApplyPreferredSource(initialKey)
            if (detail.isCms) {
                // 先展示片源数据，再后台补 TMDB 横版背景 / 剧照 / 演员头像 / 简介空缺，同时把 TMDB id 作为统一身份
                viewModelScope.launch {
                    val meta = container.videoMetadataEnricher.enrich(
                        title = detail.title,
                        year = detail.year.takeIf { it.isNotBlank() },
                        posterUrl = detail.posterPath,
                        mediaTypeHint = detail.mediaType,
                    )
                    val curBefore = _uiState.value
                    val matchedId = meta.tmdbId?.takeIf { it > 0 }
                    val metaType = MediaType.from(meta.tmdbMediaType) ?: detail.mediaType
                    val canonicalKey = if (matchedId != null) {
                        tmdbIdentityKey(metaType, matchedId)
                    } else {
                        titleIdentityKey(detail.mediaType, meta.title ?: detail.title, meta.year ?: detail.year)
                    }
                    val canonicalYear = meta.year?.takeIf { it.isNotBlank() } ?: detail.year
                    val matchedProgress = runCatching {
                        container.videoLibraryStore.progressList.first().firstOrNull {
                            it.matchesFilm(detail.mediaType.key, canonicalKey, detail.title, canonicalYear)
                        }
                    }.getOrNull()
                    _uiState.update { st ->
                        val cur = st.detail
                        if (cur == null || cur.vodId != detail.vodId) {
                            st
                        } else {
                            st.copy(
                                metadata = meta,
                                detail = VideoMetadataEnricher.applyToDetail(cur, meta),
                                canonicalTmdbId = matchedId ?: st.canonicalTmdbId,
                                canonicalIdentityKey = if (matchedId != null) canonicalKey else st.canonicalIdentityKey,
                                canonicalYear = canonicalYear,
                                hasTmdbIdentity = matchedId != null || st.hasTmdbIdentity,
                                progress = matchedProgress ?: st.progress,
                            )
                        }
                    }
                    if (matchedId != null && curBefore.canonicalIdentityKey != canonicalKey) {
                        maybeApplyPreferredSource(canonicalKey)
                    }
                }
            }
        }
    }

    /** 如果这部片之前记住过播放源（自动找源或手动换源），进详情后直接切到该源 */
    private fun maybeApplyPreferredSource(identityKey: String) {
        val key = identityKey.takeIf { it.isNotBlank() } ?: return
        if (preferredAppliedIdentity == key) return
        preferredAppliedIdentity = key
        viewModelScope.launch {
            val pref = runCatching { container.videoLibraryStore.sourcePrefs.first()[key] }.getOrNull() ?: return@launch
            if (pref.sourceId.isBlank() || pref.sourceId == VideoSourceIds.TMDB || pref.vodId.isBlank()) return@launch
            val st = _uiState.value
            if (st.selectedSourceId == pref.sourceId && st.selectedVodId == pref.vodId) return@launch
            switchToSourceInternal(pref.sourceId, pref.vodId, pref.sourceName, savePreference = false)
        }
    }

    /**
     * 「资源来源」：在所有已导入第三方源里并发搜索片名（+年份），每轮单源最多等 10 秒；
     * 每搜到一个立即更新列表（先显示先到的），结果按匹配分排序并写入内存缓存；
     * 当前片源自己的那一行始终保留（第三方详情页也能看到并切换到其他源）。
     */
    private fun startSourceSearch(detail: VideoDetail, imported: List<VideoSource>, forPlayback: Boolean = false) {
        val signature = imported.joinToString("|") { "${it.id}:${it.api}" } +
            "|${detail.title}|${detail.year}|${detail.sourceId}|${detail.vodId}"
        // 点播放时复用详情页正在进行的搜索，已结束的空搜索必须重新发起。
        if (signature == sourceSearchSignature && (!forPlayback || sourceSearchJob?.isActive == true)) return
        sourceSearchSignature = signature
        sourceSearchJob?.cancel()
        val currentRow = if (detail.isCms) {
            VideoSourceSearchRow(
                sourceId = detail.sourceId,
                sourceName = detail.sourceName,
                brief = VideoBrief(
                    mediaType = detail.mediaType,
                    tmdbId = detail.tmdbId,
                    title = detail.title,
                    posterPath = detail.posterPath,
                    backdropPath = detail.backdropPath,
                    year = detail.year,
                    score = detail.score,
                    overview = detail.overview,
                    sourceId = detail.sourceId,
                    sourceName = detail.sourceName,
                    vodId = detail.vodId,
                ),
                matchScore = 120,
            )
        } else {
            null
        }
        _uiState.update {
            it.copy(
                importedSourcesCount = imported.size,
                sourceSearchRows = listOfNotNull(currentRow),
                sourceSearchLoading = imported.isNotEmpty(),
                sourceProgress = null,
                sourceSearchFinished = imported.isEmpty(),
            )
        }
        if (imported.isEmpty()) return
        val title = detail.title
        val year = detail.year
        sourceSearchJob = viewModelScope.launch {
            val rows = searchAllVideoSources(
                container.videoCmsRepository, imported, title, year,
                onProgress = { progress -> _uiState.update { it.copy(sourceProgress = progress) } },
            ) { row ->
                _uiState.update { st ->
                    val list = (st.sourceSearchRows.filterNot {
                        it.sourceId == row.sourceId && it.brief.vodId == row.brief.vodId
                    } + row).sortedWith(
                        compareByDescending<VideoSourceSearchRow> { it.matchScore }
                            .thenBy { it.sourceName },
                    )
                    st.copy(sourceSearchRows = list)
                }
            }
            _uiState.update { st ->
                val merged = (st.sourceSearchRows + rows).distinctBy { it.sourceId to it.brief.vodId }
                    .sortedWith(compareByDescending<VideoSourceSearchRow> { it.matchScore }.thenBy { it.sourceName })
                st.copy(sourceSearchRows = merged, sourceSearchLoading = false, sourceSearchFinished = true)
            }
        }
    }

    /** 原地切换到某个资源来源：不新开详情页，保留 TMDB 展示元数据并把选集/线路换成该源数据 */
    fun selectSourceRow(row: VideoSourceSearchRow) {
        val s = _uiState.value
        if (s.sourceSwitching) return
        if (s.selectedSourceId == row.sourceId && s.selectedVodId == row.brief.vodId) return
        sourceSwitchJob?.cancel()
        sourceSwitchJob = viewModelScope.launch {
            _uiState.update { it.copy(sourceSwitching = true) }
            val ok = switchToSourceInternal(
                sourceId = row.sourceId,
                vodId = row.brief.vodId,
                sourceName = row.sourceName,
                savePreference = true,
            )
            if (!ok) {
                _uiState.update { it.copy(sourceSwitching = false, autoSourceMessage = "该资源暂时无法加载，请换一个来源试试") }
            }
        }
    }

    private suspend fun switchToSourceInternal(
        sourceId: String,
        vodId: String,
        sourceName: String,
        savePreference: Boolean,
    ): Boolean {
        val source = container.videoSourceStore.snapshot().find(sourceId) ?: return false
        val cms = runCatching { container.videoCmsRepository.fetchDetail(source, vodId) }.getOrNull() ?: return false
        val cur = _uiState.value.detail ?: return false
        if (cms.playLines.isEmpty()) return false
        val merged = mergeDetailWithSource(cur, cms)
        val seasons = merged.seasons.filter { it.seasonNumber >= 1 }.ifEmpty { merged.seasons }
        val stNow = _uiState.value
        val progress = runCatching {
            container.videoLibraryStore.progressList.first().firstOrNull {
                it.matchesFilm(merged.mediaType.key, stNow.canonicalIdentityKey, merged.title, stNow.canonicalYear.ifBlank { merged.year })
            }
        }.getOrNull()
        val targetSeason = seasons.firstOrNull { it.seasonNumber == progress?.seasonNumber }?.seasonNumber
            ?: seasons.firstOrNull()?.seasonNumber
        val lineIndex = ((targetSeason ?: 1) - 1).coerceAtLeast(0)
        val episodes = buildCmsEpisodes(merged, targetSeason ?: 1, lineIndex)
        val wantedEp = progress?.takeIf { it.seasonNumber == (targetSeason ?: 1) }?.episodeNumber ?: 1
        val chosenEp = episodes.firstOrNull { it.episodeNumber == wantedEp }?.episodeNumber
            ?: episodes.firstOrNull()?.episodeNumber ?: 1
        _uiState.update {
            it.copy(
                detail = merged,
                selectedSeason = targetSeason,
                selectedEpisode = chosenEp,
                episodes = episodes,
                episodesLoading = false,
                selectedSourceId = source.id,
                selectedSourceName = source.name.ifBlank { sourceName },
                selectedVodId = vodId,
                sourceSwitching = false,
                error = null,
            )
        }
        if (savePreference) {
            val key = _uiState.value.canonicalIdentityKey
            if (key.isNotBlank()) {
                runCatching {
                    container.videoLibraryStore.savePreferredSource(
                        key,
                        VideoSourcePreference(
                            sourceId = source.id,
                            vodId = vodId,
                            sourceName = source.name.ifBlank { sourceName },
                        ),
                    )
                }
            }
        }
        // 后台补剧照/元数据（不阻塞切源）
        if (merged.mediaType == MediaType.Tv && targetSeason != null) loadSeason(targetSeason)
        return true
    }

    private fun mergeDetailWithSource(current: VideoDetail, cms: VideoDetail): VideoDetail =
        current.copy(
            sourceId = cms.sourceId,
            sourceName = cms.sourceName,
            vodId = cms.vodId,
            seasons = cms.seasons,
            numberOfEpisodes = cms.numberOfEpisodes,
            playLines = cms.playLines,
            posterPath = current.posterPath?.takeIf { it.isNotBlank() } ?: cms.posterPath,
            backdropPath = current.backdropPath?.takeIf { it.isNotBlank() } ?: cms.backdropPath,
            overview = current.overview.ifBlank { cms.overview },
            year = current.year.ifBlank { cms.year },
            genres = current.genres.ifEmpty { cms.genres },
            cast = current.cast.ifEmpty { cms.cast },
        )

    private fun buildCmsEpisodes(detail: VideoDetail, seasonNumber: Int, lineIndex: Int = seasonNumber - 1): List<TvEpisode> {
        val line = detail.playLines.getOrNull(lineIndex.coerceAtLeast(0)) ?: detail.playLines.firstOrNull()
        val poster = detail.posterPath?.takeIf { it.isNotBlank() }
        return line?.episodes.orEmpty().mapIndexed { index, ep ->
            TvEpisode(
                seasonNumber = seasonNumber,
                episodeNumber = index + 1,
                name = ep.title,
                overview = "",
                stillPath = poster,
                runtime = null,
                airDate = null,
                score = null,
                url = ep.url,
            )
        }
    }

    /**
     * 点播放：已选源直接播；TMDB 未选源时自动在所有已导入源里并发搜索（片名+年份），
     * 按匹配度、清晰度和响应速度选最佳并原地切源；全程显示「正在寻找最佳资源…」。
     */
    private fun fallbackCandidates(): List<VideoSourceSearchRow> =
        sortVideoSourceRows(_uiState.value.sourceSearchRows)

    fun requestPlay(fromStart: Boolean = false, onReady: (PlaybackRequest) -> Unit) {
        val s = _uiState.value
        val detail = s.detail ?: return
        val hasSelectedSource = s.selectedSourceId != VideoSourceIds.TMDB && detail.playLines.isNotEmpty()
        if (hasSelectedSource) {
            buildPlaybackRequest(fromStart)?.copy(fallbackSources = fallbackCandidates())?.let(onReady)
            return
        }
        if (autoPlayJob?.isActive == true) return
        autoPlayJob = viewModelScope.launch {
            _uiState.update { it.copy(autoSourceSearching = true, autoSourceMessage = null) }
            try {
                val imported = container.videoSourceStore.snapshot().imported
                if (imported.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            autoSourceSearching = false,
                            autoSourceMessage = "还没有导入任何片源，请先导入片源后再播放。",
                        )
                    }
                    return@launch
                }
                val key = _uiState.value.canonicalIdentityKey
                val pref = runCatching { container.videoLibraryStore.sourcePrefs.first()[key] }.getOrNull()
                if (pref != null && pref.sourceId != VideoSourceIds.TMDB && pref.vodId.isNotBlank()) {
                    if (switchToSourceInternal(pref.sourceId, pref.vodId, pref.sourceName, savePreference = false)) {
                        val req = buildPlaybackRequest(fromStart)?.copy(fallbackSources = fallbackCandidates())
                        if (req != null) {
                            _uiState.update { it.copy(autoSourceSearching = false) }
                            onReady(req)
                            return@launch
                        }
                    }
                }
                val searchDetail = _uiState.value.detail ?: detail
                startSourceSearch(searchDetail, imported, forPlayback = true)
                // 导入列表若在搜索中更新，继续等新一轮完成。
                while (sourceSearchJob?.isActive == true) sourceSearchJob?.join()
                val ranked = sortVideoSourceRows(_uiState.value.sourceSearchRows)
                var chosen: VideoSourceSearchRow? = null
                for (row in ranked) {
                    if (switchToSourceInternal(row.sourceId, row.brief.vodId, row.sourceName, savePreference = false)) {
                        chosen = row
                        break
                    }
                }
                if (chosen == null) {
                    _uiState.update {
                        it.copy(
                            autoSourceSearching = false,
                            autoSourceMessage = if (ranked.isEmpty()) {
                                "已导入源中暂无此资源，可在详情页「资源来源」里换源或重新导入片源。"
                            } else {
                                "已找到资源，但未能读取播放线路，请换源或重试。"
                            },
                        )
                    }
                    return@launch
                }
                val chosenKey = _uiState.value.canonicalIdentityKey.ifBlank { key }
                if (chosenKey.isNotBlank()) {
                    runCatching {
                        container.videoLibraryStore.savePreferredSource(
                            chosenKey,
                            VideoSourcePreference(chosen.sourceId, chosen.brief.vodId, chosen.sourceName),
                        )
                    }
                }
                val req = buildPlaybackRequest(fromStart)?.copy(fallbackSources = ranked)
                _uiState.update { it.copy(autoSourceSearching = false) }
                if (req != null) {
                    onReady(req)
                } else {
                    _uiState.update {
                        it.copy(autoSourceMessage = "当前资源没有可播放的剧集，请换源或重试。")
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (_: Throwable) {
                _uiState.update {
                    it.copy(
                        autoSourceSearching = false,
                        autoSourceMessage = "搜索或加载片源失败，请稍后重试。",
                    )
                }
            }
        }
    }

    fun dismissAutoSourceMessage() {
        _uiState.update { it.copy(autoSourceMessage = null) }
    }

    private fun loadSeason(seasonNumber: Int) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    episodesLoading = true,
                    episodes = if (it.selectedSeason == seasonNumber) it.episodes else emptyList(),
                )
            }
            val currentDetail = _uiState.value.detail
            if (currentDetail?.isCms == true) {
                // 先立刻展示片源集数（用片源海报兜底），再后台补 TMDB 剧照，避免切换季时干等网络
                val line = currentDetail.playLines.getOrNull(seasonNumber - 1)
                val sourcePoster = currentDetail.posterPath?.takeIf { it.isNotBlank() }
                val sourceEpisodes = line?.episodes.orEmpty().mapIndexed { index, ep ->
                    TvEpisode(
                        seasonNumber = seasonNumber,
                        episodeNumber = index + 1,
                        name = ep.title,
                        overview = "",
                        stillPath = sourcePoster,
                        runtime = null,
                        airDate = null,
                        score = null,
                        url = ep.url,
                    )
                }
                if (_uiState.value.selectedSeason == seasonNumber) {
                    val first = sourceEpisodes.minByOrNull { it.episodeNumber }?.episodeNumber ?: 1
                    val keep = sourceEpisodes.any { it.episodeNumber == _uiState.value.selectedEpisode }
                    _uiState.update {
                        it.copy(
                            episodes = sourceEpisodes,
                            episodesLoading = false,
                            selectedEpisode = if (keep) it.selectedEpisode else first,
                        )
                    }
                }
                if (sourceEpisodes.isNotEmpty()) {
                    viewModelScope.launch {
                        val meta = runCatching {
                            container.videoMetadataEnricher.enrich(
                                title = currentDetail.title,
                                year = currentDetail.year.takeIf { it.isNotBlank() },
                                posterUrl = currentDetail.posterPath,
                                mediaTypeHint = currentDetail.mediaType,
                            )
                        }.getOrNull()
                        val stills = if (meta != null) {
                            runCatching { container.videoMetadataEnricher.stillsForSeason(meta, seasonNumber) }.getOrDefault(emptyMap())
                        } else {
                            emptyMap()
                        }
                        val fallbackPoster = sourcePoster ?: meta?.posterPath?.takeIf { it.isNotBlank() }
                        if (stills.isEmpty() && fallbackPoster == sourcePoster) return@launch
                        _uiState.update { st ->
                            val cur = st.detail
                            if (st.selectedSeason != seasonNumber || cur == null || cur.vodId != currentDetail.vodId) {
                                st
                            } else {
                                st.copy(
                                    episodes = st.episodes.map { ep ->
                                        val next = stills[ep.episodeNumber]?.takeIf { it.isNotBlank() } ?: fallbackPoster
                                        if (ep.stillPath == next) ep else ep.copy(stillPath = next)
                                    },
                                )
                            }
                        }
                    }
                }
                return@launch
            }
            val episodes: List<TvEpisode> = runCatching { repository.fetchSeason(tmdbId, seasonNumber) }.getOrDefault(emptyList())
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

    fun refreshSeason() {
        val season = _uiState.value.selectedSeason ?: return
        loadSeason(season)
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
                    sourceId = detail.sourceId,
                    vodId = detail.vodId,
                ),
            )
        }
    }

    fun toggleWatched() {
        val key = if (mediaType == MediaType.Movie) movieWatchedKey(mediaType, tmdbId) else showWatchedKey(tmdbId)
        val target = !_uiState.value.isWatched
        viewModelScope.launch { container.videoLibraryStore.setWatched(key, target) }
    }

    /** 剧集「更多」：把当前季全部集标记为已看 / 取消已看 */
    fun toggleSeasonWatched() {
        val s = _uiState.value
        val season = s.selectedSeason ?: return
        val eps = s.episodes
        if (eps.isEmpty()) return
        val keys = eps.map { episodeWatchedKey(tmdbId, season, it.episodeNumber) }
        val allWatched = keys.all { s.watchedKeys.contains(it) }
        viewModelScope.launch {
            keys.forEach { key -> container.videoLibraryStore.setWatched(key, !allWatched) }
        }
    }

    /**
     * 组装播放请求：剧集优先续播上次看到的那一集，否则播放当前选中的集。
     * fromStart = true 时忽略已存进度从 0 播放（重播）。
     */
    fun buildPlaybackRequest(fromStart: Boolean = false): PlaybackRequest? {
        val s = _uiState.value
        val d = s.detail ?: return null
        val canonicalId = s.canonicalTmdbId.takeIf { it > 0 } ?: d.tmdbId
        val canonicalKey = s.canonicalIdentityKey.ifBlank { tmdbIdentityKey(mediaType, canonicalId) }
        val canonicalYear = s.canonicalYear.ifBlank { d.year }
        return if (mediaType == MediaType.Tv) {
            val season = s.selectedSeason ?: 1
            val list = s.episodes
            val progress = if (!fromStart) s.progress?.takeIf { p ->
                p.mediaType == MediaType.Tv.key && p.seasonNumber == season && p.episodeNumber > 0 &&
                    (list.isEmpty() || list.any { it.episodeNumber == p.episodeNumber })
            } else {
                null
            }
            val targetEp = if (fromStart) s.selectedEpisode else (progress?.episodeNumber ?: s.selectedEpisode)
            val episodes = if (list.isNotEmpty()) {
                list
            } else {
                listOf(TvEpisode(season, targetEp, "第 $targetEp 集", d.overview, null, null, null, null))
            }
            val index = episodes.indexOfFirst { it.episodeNumber == targetEp }.let { if (it < 0) 0 else it }
            PlaybackRequest(
                mediaType = mediaType,
                tmdbId = canonicalId,
                title = d.title,
                posterPath = d.posterPath,
                backdropPath = d.backdropPath,
                seasonNumber = season,
                episodes = episodes,
                episodeIndex = index,
                fromStart = fromStart,
                sourceId = d.sourceId,
                vodId = d.vodId,
                playLines = d.playLines,
                year = canonicalYear,
                identityKey = canonicalKey,
                sourceName = d.sourceName,
            )
        } else {
            val movieLine = d.playLines.firstOrNull { it.episodes.isNotEmpty() } ?: d.playLines.firstOrNull()
            val movieUrl = movieLine?.episodes?.firstOrNull()?.url?.takeIf { it.isNotBlank() }
            val ep = TvEpisode(
                seasonNumber = 0,
                episodeNumber = 0,
                name = d.title,
                overview = d.overview,
                stillPath = d.backdropPath,
                runtime = d.runtimeMinutes,
                airDate = d.releaseDate,
                score = d.score,
                url = movieUrl,
            )
            PlaybackRequest(
                mediaType = mediaType,
                tmdbId = canonicalId,
                title = d.title,
                posterPath = d.posterPath,
                backdropPath = d.backdropPath,
                seasonNumber = 0,
                episodes = listOf(ep),
                episodeIndex = 0,
                fromStart = fromStart,
                sourceId = d.sourceId,
                vodId = d.vodId,
                playLines = d.playLines,
                year = canonicalYear,
                identityKey = canonicalKey,
                sourceName = d.sourceName,
            )
        }
    }

    /** 点击剧照卡直接播放这一集 */
    fun playEpisode(episodeNumber: Int): PlaybackRequest? {
        _uiState.update { it.copy(selectedEpisode = episodeNumber) }
        val s = _uiState.value
        val d = s.detail ?: return null
        if (mediaType != MediaType.Tv) return null
        val season = s.selectedSeason ?: 1
        val list = s.episodes
        val episodes = if (list.isNotEmpty()) {
            list
        } else {
            listOf(TvEpisode(season, episodeNumber, "第 $episodeNumber 集", d.overview, null, null, null, null))
        }
        val index = episodes.indexOfFirst { it.episodeNumber == episodeNumber }.let { if (it < 0) 0 else it }
        val canonicalId = s.canonicalTmdbId.takeIf { it > 0 } ?: d.tmdbId
        return PlaybackRequest(
            mediaType = mediaType,
            tmdbId = canonicalId,
            title = d.title,
            posterPath = d.posterPath,
            backdropPath = d.backdropPath,
            seasonNumber = season,
            episodes = episodes,
            episodeIndex = index,
            sourceId = d.sourceId,
            vodId = d.vodId,
            playLines = d.playLines,
            year = s.canonicalYear.ifBlank { d.year },
            identityKey = s.canonicalIdentityKey.ifBlank { tmdbIdentityKey(mediaType, canonicalId) },
            sourceName = d.sourceName,
        )
    }
}

/**
 * 详情页（整页跳转，非抽屉）：
 * 全屏背景 + clearlogo（没有则大标题字）+ 玻璃返回 / 搜索 / 更多
 * ★评分 + 分级徽章、时长·日期·清晰度、类型中文、白色播放胶囊（带进度填充 + 已播时间）
 * 图标排：重播 / 已看 / 收藏 / 评论（占位提示）；简介带 [片名·第x/y季·第x集] 前缀
 * 剧集：季名下拉 + 左右箭头 + 更多、集数胶囊、剧照卡（选中描边 / 已看蓝勾 / 评分 / 进度）
 * 演职人员、类似作品、外链胶囊、媒体信息双卡（未接源整区隐藏）
 * 背景主色氛围全页延续 + 滚动视差，玻璃钮悬浮固定
 */
@Composable
fun VideoDetailScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDetail: (VideoBrief) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onOpenSources: () -> Unit,
) {
    val vm: VideoDetailViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    val detail = state.detail
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val heroHeight = (screenHeight * 0.56f).coerceAtLeast(430.dp)
    val context = LocalContext.current

    val sharpUrl = imageUrl(state.imageBase, "w1280", detail?.backdropPath ?: detail?.posterPath)
    val logoUrl = imageUrl(state.imageBase, "w500", detail?.logoPath)
    val ambientUrl = imageUrl(state.imageBase, "w300", detail?.backdropPath ?: detail?.posterPath)

    // 背景主色提取 -> 压暗氛围色（全页背景连续，不出现纯黑断层）
    var ambientTarget by remember { mutableStateOf(AmbientFallback) }
    LaunchedEffect(ambientUrl) {
        extractAmbientColor(context, ambientUrl)?.let { ambientTarget = it }
    }
    val ambientColor by animateColorAsState(
        targetValue = ambientTarget,
        animationSpec = tween(durationMillis = 650),
        label = "detailAmbient",
    )
    val heroFrac = (heroHeight / screenHeight).coerceIn(0.25f, 0.75f)
    val fadeMidFrac = (heroFrac + 0.14f).coerceAtMost(0.88f)
    val fadeDeepFrac = (heroFrac + 0.30f).coerceAtMost(0.95f)
    val baseColor = PureBlack
    val pageBackground = remember(baseColor, ambientColor, heroFrac, fadeMidFrac, fadeDeepFrac) {
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to ambientColor,
                heroFrac to ambientColor,
                fadeMidFrac to lerp(ambientColor, baseColor, 0.28f),
                fadeDeepFrac to lerp(ambientColor, baseColor, 0.72f),
                1f to baseColor,
            ),
        )
    }

    PageGlassHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            // 整页只有这一个连续氛围背景：顶部主色一路渐变到底部纯黑，不再叠加分段模糊层
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(pageBackground),
            ) {
                when {
                    state.loading && detail == null -> LoadingCenter()
                    detail == null -> ErrorCenter(
                        message = state.error ?: "无法加载详情",
                        onRetry = vm::refresh,
                    )
                    else -> {
                        val seasons = detail.seasons.filter { it.seasonNumber >= 1 }.ifEmpty { detail.seasons }
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .headerEdge { scrollState.value }.verticalScroll(scrollState),
                        ) {
                            DetailHero(
                                detail = detail,
                                sharpUrl = sharpUrl,
                                logoUrl = logoUrl,
                                heroHeight = heroHeight,
                                scrollValue = scrollState.value,
                                ambientColor = ambientColor,
                            )
                            DetailInfo(
                                state = state,
                                detail = detail,
                                seasons = seasons,
                                selectedSeason = state.selectedSeason,
                                onPlay = { vm.requestPlay(onReady = onPlay) },
                                onReplay = { vm.requestPlay(fromStart = true, onReady = onPlay) },
                                onToggleWatched = vm::toggleWatched,
                                onToggleFavorite = vm::toggleFavorite,
                            )
                            if (detail.mediaType == MediaType.Tv && seasons.isNotEmpty()) {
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
                                    onPlayEpisode = { ep -> vm.playEpisode(ep)?.let(onPlay) },
                                    onToggleSeasonWatched = vm::toggleSeasonWatched,
                                    onRefreshSeason = vm::refreshSeason,
                                )
                            }
                            if (detail.cast.isNotEmpty()) {
                                CastSection(cast = detail.cast, imageBase = state.imageBase)
                            }
                            if (detail.similar.isNotEmpty()) {
                                SimilarSection(
                                    items = detail.similar,
                                    imageBase = state.imageBase,
                                    onOpenDetail = onOpenDetail,
                                )
                            }
                            SourceResourcesSection(
                                importedCount = state.importedSourcesCount,
                                loading = state.sourceSearchLoading,
                                progress = state.sourceProgress,
                                finished = state.sourceSearchFinished,
                                rows = state.sourceSearchRows,
                                selectedSourceId = state.selectedSourceId,
                                selectedVodId = state.selectedVodId,
                                switching = state.sourceSwitching,
                                onSelectSource = vm::selectSourceRow,
                                onOpenSources = onOpenSources,
                            )
                            ExternalLinksRow(
                                detail = detail,
                                showTmdb = state.hasTmdbIdentity,
                                canonicalTmdbId = state.canonicalTmdbId.takeIf { it > 0 } ?: detail.tmdbId,
                            )
                            state.mediaInfo?.let { MediaInfoSection(it) }
                            Spacer(Modifier.navigationBarsPadding().height(56.dp))
                        }
                    }
                }
            }
        },
        overlayContent = {
            // 顶部玻璃按钮：返回 / 设置 / 更多（固定在采样层上方，随滚动悬浮）
            Box(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VideoGlassIconButton(
                        systemName = "chevron.backward",
                        contentDescription = "返回",
                        onClick = onBack,
                    )
                    Spacer(Modifier.weight(1f))
                    Box {
                        VideoGlassIconButton(
                            systemName = "ellipsis",
                            contentDescription = "更多",
                            onClick = { menuOpen = true },
                        )
                        GlassPopupMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            entries = listOf(
                                GlassMenuEntry(if (state.isFavorite) "取消收藏" else "收藏") {
                                    menuOpen = false
                                    vm.toggleFavorite()
                                },
                                GlassMenuEntry(if (state.isWatched) "取消已看" else "标记已看") {
                                    menuOpen = false
                                    vm.toggleWatched()
                                },
                                GlassMenuEntry("刷新") {
                                    menuOpen = false
                                    vm.refresh()
                                },
                            ),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
                }
            }
        },
    )

    state.autoSourceMessage?.let { message ->
        OrbisDialog(
            onDismissRequest = vm::dismissAutoSourceMessage,
            containerColor = SurfaceElevated,
            titleContentColor = LabelPrimary,
            textContentColor = LabelSecondary,
            title = { Text("暂时无法播放", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text(message, fontSize = 14.sp, lineHeight = 20.sp) },
            confirmButton = {
                if (state.importedSourcesCount == 0) {
                    TextButton(onClick = {
                        vm.dismissAutoSourceMessage()
                        onOpenSources()
                    }) {
                        Text("导入片源", color = SystemBlue, fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    TextButton(onClick = {
                        vm.dismissAutoSourceMessage()
                        scope.launch { scrollState.animateScrollTo(scrollState.maxValue) }
                    }) {
                        Text("查看资源来源", color = SystemBlue, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                if (state.importedSourcesCount > 0) {
                    TextButton(onClick = {
                        vm.dismissAutoSourceMessage()
                        onOpenSources()
                    }) {
                        Text("导入片源", color = LabelSecondary)
                    }
                } else {
                    TextButton(onClick = vm::dismissAutoSourceMessage) {
                        Text("取消", color = LabelSecondary)
                    }
                }
            },
        )
    }
}

@Composable
private fun DetailHero(
    detail: VideoDetail,
    sharpUrl: String?,
    logoUrl: String?,
    heroHeight: Dp,
    scrollValue: Int,
    ambientColor: Color,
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
        // 顶部轻压暗；底部渐隐隐入氛围主色（不是纯黑），与页面背景无缝衔接
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.30f),
                    0.28f to Color.Transparent,
                    0.56f to Color.Transparent,
                    0.76f to ambientColor.copy(alpha = 0.50f),
                    0.90f to ambientColor.copy(alpha = 0.92f),
                    1f to ambientColor,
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
    seasons: List<TvSeasonSummary>,
    selectedSeason: Int?,
    onPlay: () -> Unit,
    onReplay: () -> Unit,
    onToggleWatched: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    var introExpanded by rememberSaveable(detail.tmdbId) { mutableStateOf(false) }
    var commentHintOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // ★评分（金色）+ 分级徽章
        val score = formatScore(detail.score)
        val cert = detail.certification
        if (score != null || !cert.isNullOrBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (score != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SfIcon(systemName = "star.fill", contentDescription = null, tint = RatingGold, size = 14.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(score, color = RatingGold, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (!cert.isNullOrBlank()) {
                    if (score != null) Spacer(Modifier.width(10.dp))
                    Box(
                        Modifier
                            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(cert, color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        // 时长 · 日期 · 清晰度（SDR / 帧率 / 大小需播放源读到轨道后才显示，不编造）
        Text(
            text = detailMetaLine(detail.runtimeMinutes, detail.releaseDate, detail.year, state.mediaInfo),
            color = Color.White.copy(alpha = 0.86f),
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        // 类型中文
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
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).align(Alignment.CenterStart).background(SystemBlue.copy(alpha = 0.30f)))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.autoSourceSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = PureBlack,
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.sourceSearchLoading) {
                            state.sourceProgress?.label ?: "正在寻找最佳资源…"
                        } else "正在读取播放线路…",
                        color = PureBlack,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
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
        }
        if (hasProgress && progress != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "已播 ${formatClock(progress.positionMs)} · 共 ${formatClock(progress.durationMs)}",
                color = LabelSecondary,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.height(14.dp))
        // 图标排：重播 / 已看 / 收藏 / 评论
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Top,
        ) {
            DetailAction(systemName = "arrow.counterclockwise", label = "重播", active = false, onClick = onReplay)
            DetailAction(
                systemName = if (state.isWatched) "checkmark.circle.fill" else "checkmark.circle",
                label = "已看",
                active = state.isWatched,
                onClick = onToggleWatched,
            )
            DetailAction(
                systemName = if (state.isFavorite) "heart.fill" else "heart",
                label = "收藏",
                active = state.isFavorite,
                onClick = onToggleFavorite,
            )
            DetailAction(
                systemName = "bubble.left",
                label = "评论",
                active = false,
                onClick = { commentHintOpen = true },
            )
        }
        Spacer(Modifier.height(10.dp))
        // 简介：[片名·第x/y季·第x集] 前缀
        val prefix = if (detail.mediaType == MediaType.Tv && seasons.isNotEmpty()) {
            val seasonIdx = seasons.indexOfFirst { it.seasonNumber == selectedSeason }.let { if (it < 0) 0 else it } + 1
            "[${detail.title}·第${seasonIdx}/${seasons.size}季·第${state.selectedEpisode}集]"
        } else {
            "[${detail.title}]"
        }
        val overviewRest = detail.overview.ifBlank { "暂无简介" }
        val overviewText = buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.62f))) { append(prefix) }
            append(" ")
            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.86f))) { append(overviewRest) }
        }
        Column(Modifier.fillMaxWidth()) {
            Text(
                text = overviewText,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                maxLines = if (introExpanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (overviewRest.length > 90) {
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

    if (commentHintOpen) {
        OrbisDialog(
            onDismissRequest = { commentHintOpen = false },
            containerColor = SurfaceElevated,
            title = {
                Text("评论暂未开放", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            },
            text = {
                Text(
                    text = "还没有接入账号体系，评论功能先占位，接入后可以在这里查看和发表评论。",
                    color = LabelSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { commentHintOpen = false }) {
                    Text("知道了", color = SystemBlue, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            },
        )
    }
}

@Composable
private fun DetailAction(
    systemName: String,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(64.dp)
            .scaleClickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = label,
            tint = if (active) SystemBlue else Color.White.copy(alpha = 0.88f),
            size = 25.dp,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = label,
            color = if (active) SystemBlue else LabelSecondary,
            fontSize = 11.sp,
            maxLines = 1,
        )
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
    onPlayEpisode: (Int) -> Unit,
    onToggleSeasonWatched: () -> Unit,
    onRefreshSeason: () -> Unit,
) {
    val episodes = state.episodes
    var seasonMenuOpen by remember { mutableStateOf(false) }
    var moreMenuOpen by remember { mutableStateOf(false) }
    val capsuleState = rememberLazyListState()
    val stillState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val tmdbId = state.detail?.tmdbId ?: 0
    val showWatchedAll = state.isWatched
    val seasonIndex = seasons.indexOfFirst { it.seasonNumber == selectedSeason }.coerceAtLeast(0)
    val allEpisodesWatched = episodes.isNotEmpty() && episodes.all { ep ->
        showWatchedAll || state.watchedKeys.contains(episodeWatchedKey(tmdbId, selectedSeason, ep.episodeNumber))
    }

    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 左箭头：上一季
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .scaleClickable(enabled = seasonIndex > 0) {
                        onSelectSeason(seasons[seasonIndex - 1].seasonNumber)
                    },
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "chevron.left",
                    contentDescription = "上一季",
                    tint = if (seasonIndex > 0) LabelPrimary else LabelPrimary.copy(alpha = 0.25f),
                    size = 16.dp,
                )
            }
            // 季名下拉
            Box {
                Row(
                    modifier = Modifier.scaleClickable { seasonMenuOpen = true }.padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(seasonName, color = LabelPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(4.dp))
                    SfIcon(systemName = "chevron.down", contentDescription = "选择季", tint = LabelPrimary, size = 12.dp)
                }
                GlassPopupMenu(
                    expanded = seasonMenuOpen,
                    onDismissRequest = { seasonMenuOpen = false },
                    entries = seasons.map { season ->
                        GlassMenuEntry(
                            label = season.name + if (season.episodeCount > 0) "（${season.episodeCount} 集）" else "",
                            selected = season.seasonNumber == selectedSeason,
                            onClick = {
                                seasonMenuOpen = false
                                onSelectSeason(season.seasonNumber)
                            },
                        )
                    },
                )
            }
            // 右箭头：下一季
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .scaleClickable(enabled = seasonIndex < seasons.lastIndex) {
                        onSelectSeason(seasons[seasonIndex + 1].seasonNumber)
                    },
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "chevron.right",
                    contentDescription = "下一季",
                    tint = if (seasonIndex < seasons.lastIndex) LabelPrimary else LabelPrimary.copy(alpha = 0.25f),
                    size = 16.dp,
                )
            }
            Spacer(Modifier.weight(1f))
            val countText = when {
                state.episodesLoading -> "加载中…"
                episodes.isNotEmpty() -> "共 ${episodes.size} 集"
                else -> ""
            }
            if (countText.isNotEmpty()) {
                Text(countText, color = LabelSecondary, fontSize = 13.sp)
                Spacer(Modifier.width(2.dp))
            }
            // 更多：标记本季已看 / 刷新本季
            Box {
                Box(
                    modifier = Modifier.size(38.dp).scaleClickable { moreMenuOpen = true },
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(systemName = "ellipsis", contentDescription = "本季更多", tint = LabelPrimary, size = 18.dp)
                }
                GlassPopupMenu(
                    expanded = moreMenuOpen,
                    onDismissRequest = { moreMenuOpen = false },
                    entries = listOf(
                        GlassMenuEntry(if (allEpisodesWatched) "取消本季已看" else "标记本季已看") {
                            moreMenuOpen = false
                            onToggleSeasonWatched()
                        },
                        GlassMenuEntry("刷新本季") {
                            moreMenuOpen = false
                            onRefreshSeason()
                        },
                    ),
                )
            }
        }

        if (episodes.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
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
                    val p = state.progress?.takeIf { prog ->
                        prog.mediaType == MediaType.Tv.key &&
                            prog.seasonNumber == ep.seasonNumber &&
                            prog.episodeNumber == ep.episodeNumber &&
                            prog.durationMs > 0
                    }
                    val progressFraction = p?.let {
                        (it.positionMs.toFloat() / it.durationMs.toFloat()).coerceIn(0f, 1f)
                    }
                    EpisodeStillCard(
                        episode = ep,
                        imageBase = state.imageBase,
                        selected = ep.episodeNumber == state.selectedEpisode,
                        watched = watched,
                        progressFraction = progressFraction,
                        onClick = {
                            onSelectEpisode(ep.episodeNumber)
                            scope.launch {
                                capsuleState.animateScrollToItem(index)
                                stillState.animateScrollToItem(index)
                            }
                            onPlayEpisode(ep.episodeNumber)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeStillCard(
    episode: TvEpisode,
    imageBase: String,
    selected: Boolean,
    watched: Boolean,
    progressFraction: Float?,
    onClick: () -> Unit,
) {
    Column(Modifier.width(232.dp).scaleClickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
            val stillUrl = imageUrl(imageBase, "w500", episode.stillPath)
        if (stillUrl != null) {
            RemoteImage(
                url = stillUrl,
                contentDescription = episode.name,
                modifier = Modifier.fillMaxSize(),
                corner = 12.dp,
                backgroundColor = SurfaceElevated,
            )
        } else {
            // 没有补全剧照也没有本片海报：纯色底 + 集数文字，不留纯黑空卡
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceElevated),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "第 ${episode.episodeNumber} 集",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
            if (selected) {
                Box(Modifier.matchParentSize().border(2.dp, Color.White, RoundedCornerShape(12.dp)))
            }
            // 本集评分角标（左上）
            val score = formatScore(episode.score)
            if (score != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.64f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SfIcon(systemName = "star.fill", contentDescription = null, tint = RatingGold, size = 9.dp)
                    Spacer(Modifier.width(2.dp))
                    Text(score, color = RatingGold, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            // 已看：蓝色圆底白勾（右上）
            if (watched) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(SystemBlue),
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(systemName = "checkmark", contentDescription = "已看", tint = Color.White, size = 11.dp)
                }
            }
            // 本集观看进度条
            if (progressFraction != null && progressFraction > 0.005f) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.30f)),
                ) {
                    Box(Modifier.fillMaxWidth(progressFraction).fillMaxHeight().background(Color.White))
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

/* ------------------------------ 演职人员 ------------------------------ */

@Composable
private fun CastSection(cast: List<VideoCast>, imageBase: String) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        SectionHeader(title = "演职人员")
        Spacer(Modifier.height(12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            itemsIndexed(cast) { _, person ->
                Column(Modifier.width(72.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val url = imageUrl(imageBase, "w185", person.profilePath)
                    if (url != null) {
                        Box(
                            modifier = Modifier.size(64.dp).clip(CircleShape).background(SurfaceElevated),
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(180).build(),
                                contentDescription = person.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    } else {
                        // 没有头像时不留灰色占位圆，只保留姓名 + 角色文字
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(
                        text = person.name,
                        color = LabelPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        lineHeight = 15.sp,
                    )
                    val role = person.character.ifBlank { "演员" }
                    Text(
                        text = role,
                        color = LabelSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/* ------------------------------ 资源来源（TMDB 详情页聚合已导入第三方源） ------------------------------ */

@Composable
private fun SourceResourcesSection(
    importedCount: Int,
    loading: Boolean,
    progress: SourceSearchProgress?,
    finished: Boolean,
    rows: List<VideoSourceSearchRow>,
    selectedSourceId: String,
    selectedVodId: String,
    switching: Boolean,
    onSelectSource: (VideoSourceSearchRow) -> Unit,
    onOpenSources: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("资源来源", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (switching) {
                CircularProgressIndicator(modifier = Modifier.size(13.dp), color = LabelSecondary, strokeWidth = 1.6.dp)
                Spacer(Modifier.width(6.dp))
                Text("正在切换资源…", color = LabelSecondary, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        when {
            importedCount == 0 -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceElevated.copy(alpha = 0.55f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "导入片源后可在此查看资源",
                        color = LabelSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "导入片源",
                        color = SystemBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(SystemBlue.copy(alpha = 0.16f))
                            .clickable(onClick = onOpenSources)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            rows.isNotEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rows.forEach { row ->
                        val selected = row.sourceId == selectedSourceId && row.brief.vodId == selectedVodId
                        SourceResourceRow(
                            row = row,
                            selected = selected,
                            onClick = { onSelectSource(row) },
                        )
                    }
                    if (loading) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                color = LabelSecondary,
                                strokeWidth = 1.6.dp,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(progress?.label ?: "正在搜索其他片源…", color = LabelSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
            loading -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        color = LabelSecondary,
                        strokeWidth = 1.8.dp,
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(progress?.label ?: "正在搜索已导入的片源…", color = LabelSecondary, fontSize = 13.sp)
                }
            }
            finished -> {
                Text(
                    text = "已导入源中暂无资源",
                    color = LabelSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun SourceResourceRow(
    row: VideoSourceSearchRow,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f),
        label = "sourceRowPressScale",
    )
    val background by animateColorAsState(
        targetValue = when {
            pressed -> SystemBlue.copy(alpha = 0.22f)
            selected -> SystemBlue.copy(alpha = 0.16f)
            else -> SurfaceElevated.copy(alpha = 0.55f)
        },
        animationSpec = tween(durationMillis = 110),
        label = "sourceRowPressBg",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) SystemBlue.copy(alpha = 0.65f) else Color.Transparent,
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.sourceName,
                    color = if (selected) SystemBlue else LabelSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "当前源",
                        color = SystemBlue,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(SystemBlue.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = row.brief.title,
                color = LabelPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                row.brief.year.takeIf { it.isNotBlank() },
                row.brief.remarks.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = meta,
                    color = LabelSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        if (selected) {
            SfIcon(
                systemName = "checkmark.circle.fill",
                contentDescription = "当前选中的源",
                tint = SystemBlue,
                size = 18.dp,
            )
        } else {
            SfIcon(
                systemName = "chevron.right",
                contentDescription = null,
                tint = LabelSecondary,
                size = 13.dp,
            )
        }
    }
}

/* ------------------------------ 类似作品 ------------------------------ */

@Composable
private fun SimilarSection(
    items: List<VideoBrief>,
    imageBase: String,
    onOpenDetail: (VideoBrief) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 24.dp)) {
        val cardWidth = ((maxWidth - 40.dp - 20.dp) / 3).coerceAtLeast(96.dp)
        Column {
            SectionHeader(title = "类似作品")
            Spacer(Modifier.height(10.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(items, key = { _, b -> "${b.mediaType.key}-${b.tmdbId}" }) { _, brief ->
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

/* ------------------------------ 外链胶囊：豆瓣 / IMDb / TheMovieDb ------------------------------ */

@Composable
private fun ExternalLinksRow(detail: VideoDetail, showTmdb: Boolean, canonicalTmdbId: Int) {
    val context = LocalContext.current
    val links = remember(detail.tmdbId, detail.title, detail.imdbId, detail.mediaType, showTmdb, canonicalTmdbId) {
        buildList {
            if (detail.title.isNotBlank()) {
                add(
                    "豆瓣" to
                        "https://search.douban.com/movie/subject_search?search_text=${Uri.encode(detail.title)}",
                )
            }
            val imdb = detail.imdbId?.takeIf { it.isNotBlank() }
            if (imdb != null) {
                add("IMDb" to "https://www.imdb.com/title/$imdb/")
            }
            if (showTmdb && canonicalTmdbId > 0) {
                add("TheMovieDb" to "https://www.themoviedb.org/${detail.mediaType.key}/$canonicalTmdbId")
            }
        }
    }
    if (links.isEmpty()) return
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
    ) {
        itemsIndexed(links) { _, link ->
            val label = link.first
            val url = link.second
            Text(
                text = label,
                color = LabelPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .scaleClickable {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            )
        }
    }
}

/* ------------------------------ 媒体信息双卡（未接播放源整区隐藏） ------------------------------ */

@Composable
private fun MediaInfoSection(info: MediaInfoCards) {
    if (info.video.isEmpty() && info.audio.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 22.dp)) {
        SectionHeader(title = "媒体信息")
        Spacer(Modifier.height(10.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (info.video.isNotEmpty()) {
                item(key = "video") {
                    MediaInfoCard(title = "视频", rows = info.video, modifier = Modifier.width(232.dp))
                }
            }
            if (info.audio.isNotEmpty()) {
                item(key = "audio") {
                    MediaInfoCard(title = "音频", rows = info.audio, modifier = Modifier.width(232.dp))
                }
            }
        }
    }
}

@Composable
private fun MediaInfoCard(
    title: String,
    rows: List<MediaTrackRow>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(14.dp),
    ) {
        Text(title, color = LabelPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        rows.forEach { row ->
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(row.label, color = LabelSecondary, fontSize = 12.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = row.value,
                    color = LabelPrimary.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
