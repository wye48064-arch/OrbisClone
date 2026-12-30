package com.wye.orbis.ui.video

import android.app.Activity
import android.app.Application
import android.app.PictureInPictureParams
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Rational
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.wye.orbis.CrashLogger
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.ResolvedPlaySource
import com.wye.orbis.data.video.TvEpisode
import com.wye.orbis.data.video.VideoDefaultOrientation
import com.wye.orbis.data.video.VideoDetail
import com.wye.orbis.data.video.VideoPlayerPrefs
import com.wye.orbis.data.video.VideoSource
import com.wye.orbis.data.video.VideoPlayLine
import com.wye.orbis.data.video.VideoSourceIds
import com.wye.orbis.data.video.VideoSourcePreference
import com.wye.orbis.data.video.VideoSourceSearchRow
import com.wye.orbis.data.video.WatchProgress
import com.wye.orbis.data.video.matchesFilm
import com.wye.orbis.data.video.searchAllVideoSources
import com.wye.orbis.data.video.sortVideoSourceRows
import com.wye.orbis.data.video.watchedKeyFor
import com.wye.orbis.playback.ExternalVideoPlayer
import com.wye.orbis.playback.PipController
import com.wye.orbis.playback.VideoPlaybackHolder
import com.wye.orbis.playback.VideoPlaybackService
import com.wye.orbis.ui.components.GlassMenuEntry
import com.wye.orbis.ui.components.GlassPopupMenu
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt

data class VideoTrackOption(
    val id: String,
    val label: String,
    val groupIndex: Int,
    val trackIndex: Int,
)

data class PlayerUiState(
    val request: PlaybackRequest? = null,
    val episodeIndex: Int = 0,
    val sourceResolved: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val speed: Float = 1f,
    val error: String? = null,
    val resizeMode: Int = 0, // 0 适应 / 1 裁切铺满 / 2 拉伸
    val ended: Boolean = false,
    val autoNextCountdown: Int? = null,
    val audioTracks: List<VideoTrackOption> = emptyList(),
    val subtitleTracks: List<VideoTrackOption> = emptyList(),
    val selectedAudioId: String? = null,
    val selectedSubtitleId: String? = null,
    val subtitleEnabled: Boolean = false,
    val subtitleDelayMs: Long = 0L,
    val subtitleSizeLevel: Int = 1, // 0 小 / 1 中 / 2 大
    val cueText: String = "",
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val frameRate: Float? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val bitrate: Int? = null,
    val currentLineName: String = "默认线路",
    val prefs: VideoPlayerPrefs = VideoPlayerPrefs(),
    val sleepTimerLabel: String? = null,
    val exitRequested: Boolean = false,
    /** 播放页「换源」候选列表（已导入源搜索得到） */
    val sourceOptions: List<VideoSourceSearchRow> = emptyList(),
    val sourceSearchLoading: Boolean = false,
    val sourceSearchFinished: Boolean = false,
    val switchingSource: Boolean = false,
    val statusMessage: String? = null,
    val errorNeedsManualSource: Boolean = false,
)

/**
 * 播放页 ViewModel（Media3 ExoPlayer + 共享后台播放器）：
 * - 支持 CMS 多线路切换保持进度、选集、音轨/字幕、倍速、睡眠定时、自动连播倒计时；
 * - 进度记忆继续沿用原逻辑（每 5 秒 / 暂停 / 切集 / 退出写继续观看）。
 */
@OptIn(UnstableApi::class)
class VideoPlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val orbisApp = app as OrbisApplication
    private val container = orbisApp.container
    private val store = container.videoLibraryStore
    private val resolver = container.videoSourceResolver
    private val crashHandler = orbisApp.coroutineExceptionHandler()

    private val _uiState = MutableStateFlow(PlayerUiState(request = container.pendingPlayback))
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playerState = MutableStateFlow<ExoPlayer?>(null)
    val playerState: StateFlow<ExoPlayer?> = _playerState.asStateFlow()

    private var exoPlayer: ExoPlayer? = null
    private var playerListener: Player.Listener? = null
    private var lastSavedPosition = 0L
    private var autoNextJob: Job? = null
    private var sleepJob: Job? = null
    private var loadJob: Job? = null
    private var sourceSwitchJob: Job? = null
    private var sourceSearchJob: Job? = null
    private var sleepAtEpisodeEnd = false
    private val attemptedSourceKeys = mutableSetOf<String>()
    private var autoFailoverCount = 0
    private var bufferingSinceMs = 0L

    init {
        VideoPlaybackHolder.onNext = { playNext() }
        VideoPlaybackHolder.onPrev = { playPrev() }
        runCatching { CrashLogger.recordPlaybackBreadcrumb(app, "开始初始化播放器", CrashLogger.currentOperation()) }
        viewModelScope.launch(crashHandler) {
            container.videoSettingsStore.playerPrefs.collect { prefs ->
                _uiState.update { it.copy(prefs = prefs) }
            }
        }
        // 等首帧设置读出后再起播：默认画面比例 / 默认播放速度 / 记忆进度 / 片头片尾时长都按设置生效
        viewModelScope.launch(crashHandler) {
            val firstPrefs = runCatching { container.videoSettingsStore.playerPrefs.first() }.getOrNull()
            if (firstPrefs != null) {
                _uiState.update { it.copy(prefs = firstPrefs) }
            }
            val request = container.pendingPlayback
            if (request != null) {
                container.pendingPlayback = null
                attemptedSourceKeys.clear()
                attemptedSourceKeys.add(sourceKeyOf(request.sourceId, request.vodId))
                // 自动找源选中的初始源也算一次尝试：整条自动链路最多试 3 个
                autoFailoverCount = if (request.fallbackSources.isNotEmpty() && request.sourceId != VideoSourceIds.TMDB) 1 else 0
                val prefs = _uiState.value.prefs
                _uiState.update {
                    it.copy(
                        resizeMode = prefs.defaultResizeMode.coerceIn(0, 2),
                        speed = prefs.defaultSpeed,
                    )
                }
                loadEpisode(request.episodeIndex, resume = true)
            }
        }
        // 进度轮询：进度条 / 缓冲条 / 播放信息实时更新 + 周期保存继续观看
        viewModelScope.launch(crashHandler) {
            while (isActive) {
                delay(350)
                val p = exoPlayer ?: continue
                val dur = p.duration.let { if (it > 0 && it != C.TIME_UNSET) it else _uiState.value.durationMs }
                val pos = p.currentPosition.coerceAtLeast(0L)
                val buf = p.bufferedPosition.coerceAtLeast(pos)
                val vf = runCatching { p.videoFormat }.getOrNull()
                val af = runCatching { p.audioFormat }.getOrNull()
                val vs = runCatching { p.videoSize }.getOrNull()
                _uiState.update {
                    it.copy(
                        positionMs = pos,
                        durationMs = dur.coerceAtLeast(0L),
                        bufferedMs = buf,
                        videoWidth = vs?.width ?: it.videoWidth,
                        videoHeight = vs?.height ?: it.videoHeight,
                        frameRate = vf?.frameRate?.takeIf { f -> f > 0f } ?: it.frameRate,
                        videoCodec = vf?.codecs?.takeIf { c -> c.isNotBlank() } ?: it.videoCodec,
                        audioCodec = af?.codecs?.takeIf { c -> c.isNotBlank() } ?: it.audioCodec,
                        bitrate = vf?.bitrate?.takeIf { b -> b > 0 } ?: it.bitrate,
                    )
                }
                if (p.isPlaying && pos - lastSavedPosition >= 5000) {
                    lastSavedPosition = pos
                    saveProgress()
                }
                // 严重卡顿自动切下一个候选源（缓冲连续超过 12 秒）
                val stNow = _uiState.value
                if (stNow.isBuffering && !stNow.switchingSource && stNow.error == null &&
                    stNow.request?.fallbackSources?.isNotEmpty() == true
                ) {
                    if (bufferingSinceMs == 0L) bufferingSinceMs = SystemClock.elapsedRealtime()
                    if (SystemClock.elapsedRealtime() - bufferingSinceMs > 12_000L) {
                        bufferingSinceMs = 0L
                        tryAutoFailover("播放卡顿")
                    }
                } else {
                    bufferingSinceMs = 0L
                }
            }
        }
    }

    private fun loadEpisode(index: Int, resume: Boolean, seekToMs: Long? = null) {
        val state = _uiState.value
        val initialRequest = state.request ?: return
        if (index !in initialRequest.episodes.indices) return
        autoNextJob?.cancel()
        autoNextJob = null
        saveProgress()
        loadJob?.cancel()
        loadJob = viewModelScope.launch(crashHandler) {
            try {
                _uiState.update {
                    it.copy(
                        episodeIndex = index,
                        sourceResolved = false,
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = seekToMs ?: 0L,
                        durationMs = 0L,
                        bufferedMs = 0L,
                        error = null,
                        errorNeedsManualSource = false,
                        ended = false,
                        autoNextCountdown = null,
                        audioTracks = emptyList(),
                        subtitleTracks = emptyList(),
                        selectedAudioId = null,
                        selectedSubtitleId = null,
                        subtitleEnabled = false,
                        cueText = "",
                        videoWidth = 0,
                        videoHeight = 0,
                        frameRate = null,
                        videoCodec = null,
                        audioCodec = null,
                        bitrate = null,
                        currentLineName = initialRequest.playLines.getOrNull((initialRequest.seasonNumber - 1).coerceAtLeast(0))?.name ?: "默认线路",
                    )
                }
                var request = initialRequest
                var activeIndex = index
                var episode = request.episodes[activeIndex]
                var directUrl = episode.url?.trim().orEmpty()
                var source: ResolvedPlaySource? = if (directUrl.isNotEmpty()) {
                    ResolvedPlaySource(directUrl)
                } else {
                    runCatching {
                        resolver.resolve(request.mediaType, request.tmdbId, episode.seasonNumber, episode.episodeNumber)
                    }.getOrNull()
                }
                // TMDB 条目没有直链时：自动在所有已导入源里找最佳资源（继续观看旧记录同样生效）
                if (source == null && directUrl.isEmpty() && request.sourceId == VideoSourceIds.TMDB) {
                    _uiState.update { it.copy(statusMessage = "正在寻找最佳资源…", sourceResolved = false, isBuffering = false) }
                    val year = request.year.ifBlank { episode.airDate?.take(4).orEmpty() }
                    val ranked = loadSourceOptionsBlocking(request.title, year)
                    var switched: SwitchedPlayback? = null
                    if (ranked.isNotEmpty()) {
                        for (row in ranked) {
                            val src = container.videoSourceStore.snapshot().find(row.sourceId) ?: continue
                            val cms = runCatching { container.videoCmsRepository.fetchDetail(src, row.brief.vodId) }.getOrNull() ?: continue
                            val targetEp = if (request.mediaType == MediaType.Movie) 0 else episode.episodeNumber
                            val built = buildSwitchedRequest(request, cms, src, row.brief.vodId, targetEp, episode.seasonNumber)
                            if (built != null) {
                                attemptedSourceKeys.add(sourceKeyOf(row.sourceId, row.brief.vodId))
                                runCatching {
                                    store.savePreferredSource(
                                        request.effectiveIdentityKey,
                                        VideoSourcePreference(row.sourceId, row.brief.vodId, row.sourceName),
                                    )
                                }
                                switched = built.copy(request = built.request.copy(fallbackSources = ranked))
                                break
                            }
                        }
                    }
                    if (switched != null) {
                        request = switched.request
                        activeIndex = switched.episodeIndex
                        episode = request.episodes[activeIndex]
                        source = episode.url?.trim()?.takeIf { it.isNotEmpty() }?.let { ResolvedPlaySource(it) }
                        autoFailoverCount = 1
                        _uiState.update {
                            it.copy(
                                request = request,
                                episodeIndex = activeIndex,
                                currentLineName = switched.lineName,
                                sourceOptions = request.fallbackSources,
                                statusMessage = null,
                                sourceResolved = false,
                            )
                        }
                    } else {
                        val importedEmpty = container.videoSourceStore.snapshot().imported.isEmpty()
                        _uiState.update {
                            it.copy(
                                sourceResolved = true,
                                isBuffering = false,
                                isPlaying = false,
                                statusMessage = null,
                                errorNeedsManualSource = true,
                                error = if (importedEmpty) "请先导入片源后再播放" else "已导入源中暂无此资源",
                            )
                        }
                        return@launch
                    }
                }
                if (source == null) {
                    _uiState.update {
                        it.copy(
                            sourceResolved = true,
                            statusMessage = null,
                            isBuffering = false,
                            isPlaying = false,
                            errorNeedsManualSource = true,
                            error = "已导入源中暂无此资源，可在「换源」里选择其他来源",
                        )
                    }
                    return@launch
                }
                val saved = if (state.prefs.rememberProgress && resume && !request.fromStart && seekToMs == null) {
                    runCatching {
                        store.progressList.first().firstOrNull { progress ->
                            progress.seasonNumber == episode.seasonNumber &&
                                progress.episodeNumber == episode.episodeNumber &&
                                progress.matchesFilm(
                                    mediaTypeKey = request.mediaType.key,
                                    identityKey = request.effectiveIdentityKey,
                                    title = request.title,
                                    year = request.year,
                                )
                        }
                    }.getOrNull()
                } else {
                    null
                }
                val canResume = saved != null && saved.positionMs > 3000 &&
                    (saved.durationMs <= 0 || saved.positionMs < saved.durationMs - 5000)
                val startPosition = seekToMs ?: if (canResume) saved!!.positionMs else 0L

                val activeRequest = request
                val activeEpisode = episode
                val resolvedSource = source
                // 面包屑：播放初始化真正开始前先同步落盘，原生崩溃也能知道停在哪一步、哪部影片
                val operation = buildString {
                    append("影片=${activeRequest.title}")
                    append("，源=${activeRequest.sourceId}")
                    append("，集数=${episodeCode(activeEpisode.seasonNumber, activeEpisode.episodeNumber)}")
                    if (activeEpisode.name.isNotBlank()) append(" ${activeEpisode.name}")
                }
                CrashLogger.setOperation(operation)
                CrashLogger.recordPlaybackBreadcrumb(orbisApp, "开始初始化播放器", operation)

                val exo = try {
                    VideoPlaybackHolder.ensure(getApplication())
                } catch (t: Throwable) {
                    CrashLogger.recordPlaybackBreadcrumb(orbisApp, "ExoPlayer 创建失败", operation)
                    throw t
                }
                CrashLogger.recordPlaybackBreadcrumb(orbisApp, "ExoPlayer 已创建", operation)
                // 同一 ExoPlayer 复用：切集/换线路只换 MediaItem，不重建播放器与音频焦点
                playerListener?.let { runCatching { exo.removeListener(it) } }
                runCatching { exo.stop() }
                runCatching { exo.clearMediaItems() }
                exoPlayer = exo
                _playerState.value = exo
                VideoPlaybackHolder.title = activeRequest.title
                VideoPlaybackHolder.subtitle = if (activeRequest.mediaType == MediaType.Tv) {
                    "${episodeCode(activeEpisode.seasonNumber, activeEpisode.episodeNumber)} · ${activeEpisode.name}"
                } else {
                    ""
                }
                val item = MediaItem.Builder()
                    .setUri(resolvedSource.url)
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(activeRequest.title).build())
                    .build()
                exo.setMediaItem(item, startPosition)
                CrashLogger.recordPlaybackBreadcrumb(orbisApp, "setMediaItem 完成", operation)
                exo.setPlaybackSpeed(_uiState.value.speed)
                exo.prepare()
                CrashLogger.recordPlaybackBreadcrumb(orbisApp, "prepare 完成", operation)
                exo.playWhenReady = true
                val listener = object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        if (exoPlayer !== exo) return
                        _uiState.update { it.copy(isPlaying = isPlaying, ended = if (isPlaying) false else it.ended) }
                        if (!isPlaying) saveProgress()
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (exoPlayer !== exo) return
                        when (playbackState) {
                            Player.STATE_BUFFERING -> _uiState.update { it.copy(isBuffering = true) }
                            Player.STATE_READY -> {
                                val d = exo.duration
                                _uiState.update {
                                    it.copy(
                                        isBuffering = false,
                                        durationMs = if (d != C.TIME_UNSET && d > 0) d else it.durationMs,
                                    )
                                }
                            }
                            Player.STATE_ENDED -> {
                                _uiState.update { it.copy(isBuffering = false, isPlaying = false, bufferedMs = it.durationMs) }
                                onEpisodeEnded()
                            }
                            Player.STATE_IDLE -> _uiState.update { it.copy(isBuffering = false) }
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        if (exoPlayer !== exo) return
                        CrashLogger.clearPlaybackBreadcrumb(orbisApp)
                        val st = _uiState.value
                        _uiState.update {
                            it.copy(
                                error = "播放失败（${error.errorCodeName}）",
                                isPlaying = false,
                                isBuffering = false,
                            )
                        }
                        // 播放失败自动切下一个候选源（最多尝试 3 个）
                        if (st.request?.fallbackSources?.isNotEmpty() == true) {
                            tryAutoFailover("播放失败")
                        }
                    }

                    override fun onRenderedFirstFrame() {
                        if (exoPlayer !== exo) return
                        CrashLogger.recordPlaybackBreadcrumb(orbisApp, "首帧已渲染", operation)
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        if (exoPlayer !== exo) return
                        updateTracks(tracks)
                    }

                    override fun onCues(cueGroup: CueGroup) {
                        if (exoPlayer !== exo) return
                        val text = cueGroup.cues.mapNotNull { it.text?.toString()?.trim() }.filter { it.isNotBlank() }.joinToString("\n")
                        _uiState.update { it.copy(cueText = text) }
                    }
                }
                playerListener = listener
                exo.addListener(listener)
                updateTracks(exo.currentTracks)
                // 启动影视后台播放服务（通知栏/锁屏控制，与音库 MusicService 独立）
                if (_uiState.value.prefs.disableBackgroundService) {
                    CrashLogger.recordPlaybackBreadcrumb(orbisApp, "已跳过后台播放服务（调试）", operation)
                } else {
                    CrashLogger.recordPlaybackBreadcrumb(orbisApp, "准备启动前台服务", operation)
                    val serviceStartRequested = VideoPlaybackService.start(getApplication())
                    if (!serviceStartRequested) {
                        CrashLogger.recordPlaybackBreadcrumb(orbisApp, "前台服务启动请求失败（已降级）", operation)
                    }
                }
                _uiState.update {
                    it.copy(
                        request = activeRequest,
                        episodeIndex = activeIndex,
                        sourceResolved = true,
                        positionMs = startPosition,
                        durationMs = if (canResume) saved!!.durationMs else 0L,
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                // 播放器/服务任何初始化异常都只提示错误，绝不拖垮整个 App
                _uiState.update {
                    it.copy(
                        sourceResolved = true,
                        isBuffering = false,
                        isPlaying = false,
                        statusMessage = null,
                        error = "播放初始化失败：${t.message ?: t.javaClass.simpleName}",
                    )
                }
            }
        }
    }

    private fun sourceKeyOf(sourceId: String, vodId: String): String = "$sourceId|$vodId"

    private data class SwitchedPlayback(
        val request: PlaybackRequest,
        val episodeIndex: Int,
        val lineName: String,
    )

    /** 用某个 CMS 源的详情构造换源后的请求：保持当前集数/季数，直链替换为该源对应集 */
    private fun buildSwitchedRequest(
        base: PlaybackRequest,
        detail: VideoDetail,
        source: VideoSource,
        vodId: String,
        targetEpisodeNumber: Int,
        targetSeasonNumber: Int,
    ): SwitchedPlayback? {
        val lines = detail.playLines.filter { it.episodes.isNotEmpty() }
        if (lines.isEmpty()) return null
        if (base.mediaType == MediaType.Movie) {
            val line = lines.first()
            val raw = line.episodes.firstOrNull() ?: return null
            val ep = TvEpisode(
                seasonNumber = 0,
                episodeNumber = 0,
                name = raw.title.ifBlank { base.title },
                overview = "",
                stillPath = detail.posterPath,
                runtime = null,
                airDate = null,
                score = null,
                url = raw.url,
            )
            return SwitchedPlayback(
                request = base.copy(
                    sourceId = source.id,
                    sourceName = source.name,
                    vodId = vodId,
                    seasonNumber = 0,
                    episodes = listOf(ep),
                    episodeIndex = 0,
                    playLines = detail.playLines,
                    fromStart = false,
                ),
                episodeIndex = 0,
                lineName = line.name,
            )
        }
        val wanted = targetEpisodeNumber.coerceAtLeast(1)
        val line = lines.firstOrNull { it.episodes.size >= wanted } ?: lines.maxByOrNull { it.episodes.size } ?: return null
        val season = targetSeasonNumber.coerceAtLeast(1)
        val episodes = line.episodes.mapIndexed { i, raw ->
            TvEpisode(
                seasonNumber = season,
                episodeNumber = i + 1,
                name = raw.title,
                overview = "",
                stillPath = detail.posterPath,
                runtime = null,
                airDate = null,
                score = null,
                url = raw.url,
            )
        }
        val targetEp = wanted.coerceIn(1, episodes.size)
        val idx = episodes.indexOfFirst { it.episodeNumber == targetEp }.let { if (it < 0) 0 else it }
        return SwitchedPlayback(
            request = base.copy(
                sourceId = source.id,
                sourceName = source.name,
                vodId = vodId,
                seasonNumber = season,
                episodes = episodes,
                episodeIndex = idx,
                playLines = detail.playLines,
                fromStart = false,
            ),
            episodeIndex = idx,
            lineName = line.name,
        )
    }

    /** 在全部分析已导入源中搜索并按清晰度+速度排序；同时更新播放页「换源」候选列表 */
    private suspend fun loadSourceOptionsBlocking(title: String, year: String): List<VideoSourceSearchRow> {
        val imported = container.videoSourceStore.snapshot().imported
        if (imported.isEmpty()) {
            _uiState.update { it.copy(sourceOptions = emptyList(), sourceSearchLoading = false, sourceSearchFinished = true) }
            return emptyList()
        }
        _uiState.update { it.copy(sourceSearchLoading = true, sourceSearchFinished = false) }
        val rows = searchAllVideoSources(container.videoCmsRepository, imported, title, year) { row ->
            _uiState.update { st ->
                val list = st.sourceOptions.filterNot {
                    it.sourceId == row.sourceId && it.brief.vodId == row.brief.vodId
                } + row
                st.copy(sourceOptions = sortVideoSourceRows(list))
            }
        }
        val ranked = sortVideoSourceRows(rows)
        _uiState.update {
            it.copy(
                sourceOptions = ranked,
                sourceSearchLoading = false,
                sourceSearchFinished = true,
            )
        }
        return ranked
    }

    /** 播放页选集面板「换源」：进入后加载其他已导入源的搜索结果 */
    fun loadSourceOptions() {
        val req = _uiState.value.request ?: return
        if (sourceSearchJob?.isActive == true || _uiState.value.sourceSearchLoading) return
        sourceSearchJob = viewModelScope.launch(crashHandler) {
            loadSourceOptionsBlocking(req.title, req.year)
        }
    }

    /** 手动换源：保留当前集数与播放进度继续播，不退出播放页；并记住为这部片的当前源 */
    fun switchSource(row: VideoSourceSearchRow, keepPositionMs: Long) {
        val st = _uiState.value
        val req = st.request ?: return
        if (st.switchingSource) return
        if (row.sourceId == req.sourceId && row.brief.vodId == req.vodId) return
        autoFailoverCount = 0
        scheduleSwitchToSource(row, keepPositionMs, automatic = false, reason = "播放失败")
    }

    private fun scheduleSwitchToSource(
        row: VideoSourceSearchRow,
        keepPositionMs: Long,
        automatic: Boolean,
        reason: String,
    ) {
        if (sourceSwitchJob?.isActive == true) return
        val baseReq = _uiState.value.request ?: return
        val currentEpisode = baseReq.episodes.getOrNull(_uiState.value.episodeIndex)
        val targetEp = if (baseReq.mediaType == MediaType.Movie) 0 else (currentEpisode?.episodeNumber ?: 1)
        val targetSeason = if (baseReq.mediaType == MediaType.Movie) 0 else (currentEpisode?.seasonNumber ?: baseReq.seasonNumber)
        sourceSwitchJob = viewModelScope.launch(crashHandler) {
            _uiState.update {
                it.copy(
                    switchingSource = true,
                    statusMessage = "正在切换资源…",
                    error = null,
                    errorNeedsManualSource = false,
                    isBuffering = false,
                )
            }
            val source = container.videoSourceStore.snapshot().find(row.sourceId)
            val detail = if (source != null) {
                runCatching { container.videoCmsRepository.fetchDetail(source, row.brief.vodId) }.getOrNull()
            } else {
                null
            }
            val built = if (source != null && detail != null) {
                buildSwitchedRequest(baseReq, detail, source, row.brief.vodId, targetEp, targetSeason)
            } else {
                null
            }
            if (built == null) {
                _uiState.update { it.copy(switchingSource = false, statusMessage = null) }
                if (automatic) {
                    handleAutoFailoverFailure(reason)
                } else {
                    _uiState.update {
                        it.copy(
                            error = "该资源无法播放，请换一个来源",
                            errorNeedsManualSource = true,
                            sourceResolved = true,
                            isBuffering = false,
                            isPlaying = false,
                        )
                    }
                }
                return@launch
            }
            val addedKey = sourceKeyOf(row.sourceId, row.brief.vodId)
            attemptedSourceKeys.add(addedKey)
            runCatching {
                store.savePreferredSource(
                    baseReq.effectiveIdentityKey,
                    VideoSourcePreference(row.sourceId, row.brief.vodId, row.sourceName),
                )
            }
            val fallback = baseReq.fallbackSources.ifEmpty {
                _uiState.value.sourceOptions.filterNot { sourceKeyOf(it.sourceId, it.brief.vodId) == addedKey }
            }
            val newReq = built.request.copy(fallbackSources = fallback)
            _uiState.update {
                it.copy(
                    request = newReq,
                    episodeIndex = built.episodeIndex,
                    currentLineName = built.lineName,
                    switchingSource = false,
                    statusMessage = null,
                    error = null,
                    errorNeedsManualSource = false,
                    sourceResolved = false,
                )
            }
            loadEpisode(built.episodeIndex, resume = false, seekToMs = keepPositionMs.coerceAtLeast(0L))
        }
    }

    /** 播放失败/严重卡顿：自动切下一个候选源，最多 3 个；都失败才提示并给手动换源入口 */
    private fun tryAutoFailover(reason: String) {
        val st = _uiState.value
        val req = st.request ?: return
        val candidates = req.fallbackSources.filter { row ->
            sourceKeyOf(row.sourceId, row.brief.vodId) !in attemptedSourceKeys &&
                !(row.sourceId == req.sourceId && row.brief.vodId == req.vodId)
        }
        if (autoFailoverCount >= 3 || candidates.isEmpty()) {
            _uiState.update {
                it.copy(
                    error = "$reason，已自动尝试${autoFailoverCount.coerceAtLeast(0)}个候选资源仍不可用，请手动换源",
                    errorNeedsManualSource = true,
                    isPlaying = false,
                    isBuffering = false,
                    sourceResolved = true,
                    switchingSource = false,
                    statusMessage = null,
                )
            }
            loadSourceOptions()
            return
        }
        autoFailoverCount += 1
        val next = candidates.first()
        scheduleSwitchToSource(next, st.positionMs, automatic = true, reason = reason)
    }

    private fun handleAutoFailoverFailure(reason: String) {
        // 当前候选源详情/线路构造失败：继续试下一个，仍受最多 3 个上限约束
        val st = _uiState.value
        val req = st.request ?: return
        val remaining = req.fallbackSources.filter { row ->
            sourceKeyOf(row.sourceId, row.brief.vodId) !in attemptedSourceKeys &&
                !(row.sourceId == req.sourceId && row.brief.vodId == req.vodId)
        }
        if (autoFailoverCount < 3 && remaining.isNotEmpty()) {
            // 标记本次失败候选，避免死循环；清掉当前 job 引用以便继续调度下一个候选
            val failed = remaining.first()
            attemptedSourceKeys.add(sourceKeyOf(failed.sourceId, failed.brief.vodId))
            sourceSwitchJob = null
            tryAutoFailover(reason)
        } else {
            _uiState.update {
                it.copy(
                    error = "$reason，已自动尝试${autoFailoverCount.coerceAtLeast(0)}个候选资源仍不可用，请手动换源",
                    errorNeedsManualSource = true,
                    isPlaying = false,
                    isBuffering = false,
                    sourceResolved = true,
                    switchingSource = false,
                    statusMessage = null,
                )
            }
            loadSourceOptions()
        }
    }

    private fun updateTracks(tracks: Tracks) {
        val audio = mutableListOf<VideoTrackOption>()
        val subs = mutableListOf<VideoTrackOption>()
        var selectedAudio: String? = null
        var selectedSub: String? = null
        tracks.groups.forEachIndexed { gi, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (ti in 0 until group.length) {
                        if (!group.isTrackSupported(ti)) continue
                        val f = group.getTrackFormat(ti)
                        val label = f.label?.takeIf { it.isNotBlank() }
                            ?: f.language?.takeIf { it.isNotBlank() }?.let { languageName(it) }
                            ?: "音轨 ${audio.size + 1}"
                        val id = "$gi:$ti"
                        audio.add(VideoTrackOption(id, label, gi, ti))
                        if (group.isTrackSelected(ti)) selectedAudio = id
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (ti in 0 until group.length) {
                        if (!group.isTrackSupported(ti)) continue
                        val f = group.getTrackFormat(ti)
                        val label = f.label?.takeIf { it.isNotBlank() }
                            ?: f.language?.takeIf { it.isNotBlank() }?.let { languageName(it) }
                            ?: "字幕 ${subs.size + 1}"
                        val id = "$gi:$ti"
                        subs.add(VideoTrackOption(id, label, gi, ti))
                        if (group.isTrackSelected(ti)) selectedSub = id
                    }
                }
            }
        }
        _uiState.update {
            it.copy(
                audioTracks = audio,
                subtitleTracks = subs,
                selectedAudioId = selectedAudio ?: it.selectedAudioId,
                selectedSubtitleId = selectedSub,
                subtitleEnabled = selectedSub != null,
            )
        }
    }

    private fun languageName(code: String): String = when (code.lowercase()) {
        "zh", "chi", "zho", "chs", "zh-cn", "zh-hans" -> "中文"
        "cht", "zh-tw", "zh-hant" -> "繁体中文"
        "en", "eng" -> "英语"
        "ja", "jpn" -> "日语"
        "ko", "kor" -> "韩语"
        "yue" -> "粤语"
        else -> code.uppercase()
    }

    private fun onEpisodeEnded() {
        val state = _uiState.value
        val request = state.request ?: return
        val episode = request.episodes.getOrNull(state.episodeIndex) ?: return
        val duration = state.durationMs
        container.applicationScope.launch(crashHandler) {
            store.setWatched(watchedKeyFor(request.mediaType, request.tmdbId, episode.seasonNumber, episode.episodeNumber), true)
            if (state.prefs.rememberProgress) {
                store.saveProgress(buildProgress(request, episode, duration, duration))
            }
        }
        lastSavedPosition = 0L
        if (sleepAtEpisodeEnd) {
            sleepAtEpisodeEnd = false
            sleepJob?.cancel()
            exoPlayer?.pause()
            _uiState.update { it.copy(ended = true, sleepTimerLabel = null, exitRequested = true) }
            return
        }
        if (hasNextEpisode() && state.prefs.autoNext) {
            autoNextJob?.cancel()
            autoNextJob = viewModelScope.launch(crashHandler) {
                for (n in 5 downTo 1) {
                    _uiState.update { it.copy(autoNextCountdown = n, ended = false) }
                    delay(1000)
                }
                _uiState.update { it.copy(autoNextCountdown = null) }
                if (hasNextEpisode() && _uiState.value.request != null) {
                    loadEpisode(_uiState.value.episodeIndex + 1, resume = false)
                }
            }
        } else {
            _uiState.update { it.copy(ended = true, autoNextCountdown = null) }
        }
    }

    private fun buildProgress(request: PlaybackRequest, episode: TvEpisode, positionMs: Long, durationMs: Long): WatchProgress =
        WatchProgress(
            mediaType = request.mediaType.key,
            tmdbId = request.tmdbId,
            title = request.title,
            posterPath = request.posterPath,
            backdropPath = request.backdropPath,
            seasonNumber = if (request.mediaType == MediaType.Movie) 0 else episode.seasonNumber,
            episodeNumber = if (request.mediaType == MediaType.Movie) 0 else episode.episodeNumber,
            episodeName = if (request.mediaType == MediaType.Movie) "" else episode.name,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            updatedAt = System.currentTimeMillis(),
            sourceId = request.sourceId,
            vodId = request.vodId,
            episodeUrl = episode.url,
            year = request.year,
            identityKey = request.effectiveIdentityKey,
        )

    fun saveProgress() {
        val state = _uiState.value
        if (!state.prefs.rememberProgress) return
        val request = state.request ?: return
        val episode = request.episodes.getOrNull(state.episodeIndex) ?: return
        val p = exoPlayer
        val pos = p?.currentPosition?.takeIf { it >= 0 } ?: state.positionMs
        val dur = p?.duration?.let { if (it != C.TIME_UNSET && it > 0) it else null } ?: state.durationMs
        if (pos <= 0 && dur <= 0) return
        val progress = buildProgress(request, episode, pos, dur)
        container.applicationScope.launch(crashHandler) { store.saveProgress(progress) }
    }

    fun togglePlay() {
        val p = exoPlayer ?: return
        if (p.isPlaying) {
            p.pause()
            saveProgress()
        } else {
            if (p.playbackState == Player.STATE_ENDED) {
                p.seekTo(0)
                _uiState.update { it.copy(ended = false) }
            }
            p.play()
        }
    }

    fun seekTo(ms: Long) {
        val p = exoPlayer ?: return
        val dur = _uiState.value.durationMs
        val target = if (dur > 0) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
        p.seekTo(target)
        _uiState.update { it.copy(positionMs = target, ended = false) }
    }

    fun seekBy(deltaMs: Long) {
        val pos = exoPlayer?.currentPosition ?: _uiState.value.positionMs
        seekTo(pos + deltaMs)
    }

    fun setSpeed(speed: Float) {
        _uiState.update { it.copy(speed = speed) }
        exoPlayer?.setPlaybackSpeed(speed)
    }

    fun beginTempSpeed() {
        exoPlayer?.setPlaybackSpeed(2.0f)
    }

    fun endTempSpeed() {
        exoPlayer?.setPlaybackSpeed(_uiState.value.speed)
    }

    fun cycleResizeMode(): Int {
        val next = (_uiState.value.resizeMode + 1) % 3
        _uiState.update { it.copy(resizeMode = next) }
        return next
    }

    fun selectEpisode(index: Int) {
        loadEpisode(index, resume = true)
    }

    /** 切换线路：保持当前集号与当前播放进度继续播放 */
    fun selectLine(lineIndex: Int, keepPositionMs: Long) {
        val s = _uiState.value
        val req = s.request ?: return
        val line = req.playLines.getOrNull(lineIndex) ?: return
        if (line.episodes.isEmpty()) return
        val episodes = line.episodes.mapIndexed { i, ep ->
            TvEpisode(
                seasonNumber = lineIndex + 1,
                episodeNumber = i + 1,
                name = ep.title,
                overview = "",
                stillPath = null,
                runtime = null,
                airDate = null,
                score = null,
                url = ep.url,
            )
        }
        val currentEpNum = req.episodes.getOrNull(s.episodeIndex)?.episodeNumber ?: 1
        val idx = episodes.indexOfFirst { it.episodeNumber == currentEpNum }.let { if (it < 0) 0 else it }
        val newReq = req.copy(seasonNumber = lineIndex + 1, episodes = episodes, episodeIndex = idx, playLines = req.playLines)
        _uiState.update { it.copy(request = newReq, currentLineName = line.name) }
        loadEpisode(idx, resume = false, seekToMs = keepPositionMs.coerceAtLeast(0L))
    }

    fun selectAudio(track: VideoTrackOption) {
        val p = exoPlayer ?: return
        val group = runCatching { p.currentTracks.groups.getOrNull(track.groupIndex) }.getOrNull() ?: return
        runCatching {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
                .build()
            _uiState.update { it.copy(selectedAudioId = track.id) }
        }
    }

    fun selectSubtitle(track: VideoTrackOption) {
        val p = exoPlayer ?: return
        val group = runCatching { p.currentTracks.groups.getOrNull(track.groupIndex) }.getOrNull() ?: return
        runCatching {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
                .build()
            _uiState.update { it.copy(selectedSubtitleId = track.id, subtitleEnabled = true) }
        }
    }

    fun disableSubtitle() {
        val p = exoPlayer ?: return
        runCatching {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .build()
            _uiState.update { it.copy(selectedSubtitleId = null, subtitleEnabled = false, cueText = "") }
        }
    }

    fun adjustSubtitleDelay(deltaMs: Long) {
        _uiState.update { it.copy(subtitleDelayMs = (it.subtitleDelayMs + deltaMs).coerceIn(-5000L, 5000L)) }
    }

    fun setSubtitleSizeLevel(level: Int) {
        _uiState.update { it.copy(subtitleSizeLevel = level.coerceIn(0, 2)) }
    }

    fun startSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepAtEpisodeEnd = false
        val label = "${minutes} 分钟后暂停"
        _uiState.update { it.copy(sleepTimerLabel = label) }
        sleepJob = viewModelScope.launch(crashHandler) {
            delay(minutes * 60_000L)
            exoPlayer?.pause()
            saveProgress()
            _uiState.update { it.copy(sleepTimerLabel = null, exitRequested = true) }
        }
    }

    fun sleepAtEpisodeEnd() {
        sleepJob?.cancel()
        sleepAtEpisodeEnd = true
        _uiState.update { it.copy(sleepTimerLabel = "本集播完暂停") }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepAtEpisodeEnd = false
        _uiState.update { it.copy(sleepTimerLabel = null) }
    }

    fun cancelAutoNext() {
        autoNextJob?.cancel()
        autoNextJob = null
        _uiState.update { it.copy(autoNextCountdown = null, ended = true) }
    }

    fun replayCurrent() {
        val p = exoPlayer ?: return
        p.seekTo(0)
        _uiState.update { it.copy(positionMs = 0, ended = false) }
        p.play()
    }

    fun playNext() {
        if (hasNextEpisode()) loadEpisode(_uiState.value.episodeIndex + 1, resume = false)
    }

    fun playPrev() {
        if (hasPrevEpisode()) loadEpisode(_uiState.value.episodeIndex - 1, resume = false)
    }

    fun hasNextEpisode(): Boolean {
        val state = _uiState.value
        return state.episodeIndex + 1 < (state.request?.episodes?.size ?: 0)
    }

    fun hasPrevEpisode(): Boolean = _uiState.value.episodeIndex > 0

    fun currentEpisode(): TvEpisode? {
        val state = _uiState.value
        return state.request?.episodes?.getOrNull(state.episodeIndex)
    }

    fun retry() {
        if (_uiState.value.request != null) loadEpisode(_uiState.value.episodeIndex, resume = true)
    }

    override fun onCleared() {
        autoNextJob?.cancel()
        sleepJob?.cancel()
        loadJob?.cancel()
        sourceSwitchJob?.cancel()
        sourceSearchJob?.cancel()
        val state = _uiState.value
        val request = state.request
        if (request != null) {
            val episode = request.episodes.getOrNull(state.episodeIndex)
            val p = exoPlayer
            val pos = p?.currentPosition?.takeIf { it > 0 } ?: state.positionMs
            val dur = p?.duration?.let { if (it != C.TIME_UNSET && it > 0) it else null } ?: state.durationMs
            if (episode != null && state.prefs.rememberProgress && (pos > 0 || dur > 0)) {
                val progress = buildProgress(request, episode, pos, dur)
                container.applicationScope.launch(crashHandler) { store.saveProgress(progress) }
            }
        }
        playerListener?.let { runCatching { exoPlayer?.removeListener(it) } }
        playerListener = null
        exoPlayer = null
        _playerState.value = null
        VideoPlaybackHolder.onNext = null
        VideoPlaybackHolder.onPrev = null
        VideoPlaybackService.stop(getApplication())
        VideoPlaybackHolder.release()
        CrashLogger.clearPlaybackBreadcrumb(orbisApp)
        super.onCleared()
    }
}

private data class VerticalIndicator(val isBrightness: Boolean, val value: Float)

/**
 * 播放页（全屏 Media3）：
 * 统一手势层 + 液态玻璃圆钮控件：单击显隐、双击左右 ±10s / 中间暂停、横滑预览进度、
 * 左右上下滑调亮度/音量、长按 2 倍速、双指缩放平移；锁屏、选集/线路、音轨/字幕、睡眠定时、
 * 截图、播放信息、跳过片头、自动连播倒计时、PiP 与后台听视频。
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(onBack: () -> Unit) {
    val vm: VideoPlayerViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val player by vm.playerState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val orbisApp = remember(context) { context.applicationContext as? OrbisApplication }
    val crashContext = remember(orbisApp) { orbisApp?.coroutineExceptionHandler() ?: EmptyCoroutineContext }
    val density = LocalDensity.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val portraitVideoHeight = configuration.screenWidthDp.dp * 9f / 16f

    var controlsVisible by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var locked by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var dragPreviewText by remember { mutableStateOf("") }
    var tempSpeed by remember { mutableStateOf(false) }
    var speedMenuOpen by remember { mutableStateOf(false) }
    var sleepMenuOpen by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<String?>(null) } // "episodes" / "tracks" / "info"
    var seekSide by remember { mutableStateOf<Int?>(null) } // -1 左 / 1 右
    var seekTotal by remember { mutableIntStateOf(0) }
    var seekNonce by remember { mutableIntStateOf(0) }
    var horizontalPreviewMs by remember { mutableStateOf<Long?>(null) }
    var horizontalDeltaText by remember { mutableStateOf("") }
    var verticalIndicator by remember { mutableStateOf<VerticalIndicator?>(null) }
    var centerHint by remember { mutableStateOf<String?>(null) }
    var inPip by remember { mutableStateOf(activity?.isInPictureInPictureMode == true || PipController.inPip) }
    val pipObserved = PipController.inPip
    LaunchedEffect(pipObserved) { inPip = pipObserved || activity?.isInPictureInPictureMode == true }
    var playerView by remember { mutableStateOf<PlayerView?>(null) }
    val playerViewMountedLogged = remember { AtomicReference<ExoPlayer?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var zoomOffset by remember { mutableStateOf(Offset.Zero) }
    var boxWidthPx by remember { mutableIntStateOf(1) }
    var introSkipped by remember(state.episodeIndex) { mutableStateOf(false) }
    var showExternalPrompt by remember { mutableStateOf(false) }
    var orientationChosenByUser by remember { mutableStateOf(false) }
    var defaultOrientationApplied by remember { mutableStateOf(false) }

    // 内置播放报错且开启「播放失败自动尝试其他内核」：自动弹出是否用外部播放器打开，不让人卡在错误页
    LaunchedEffect(state.error, state.prefs.autoFallbackKernel) {
        if (state.error != null && state.prefs.autoFallbackKernel) {
            showExternalPrompt = true
        } else if (state.error == null) {
            showExternalPrompt = false
        }
    }

    val currentPositionState = rememberUpdatedState(state.positionMs)
    val currentPlayerState = rememberUpdatedState(player)
    val currentPrefsState = rememberUpdatedState(state.prefs)
    val currentZoomState = rememberUpdatedState(zoomScale)
    val initialBrightness = remember { activity?.window?.attributes?.screenBrightness ?: -1f }

    val wake: () -> Unit = {
        controlsVisible = true
        tick++
    }

    fun showHint(text: String) {
        centerHint = text
    }

    LaunchedEffect(centerHint) {
        if (centerHint != null) {
            delay(1600)
            centerHint = null
        }
    }

    // 进入播放页：保持常亮；退出时恢复窗口亮度、竖屏方向与系统栏
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            runCatching {
                window?.attributes = window.attributes.apply { screenBrightness = initialBrightness }
            }
            runCatching {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            runCatching {
                val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // 横屏沉浸式：隐藏状态栏和导航栏；竖屏恢复显示
    LaunchedEffect(activity, isLandscape) {
        val window = activity?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (isLandscape) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // 进入播放页按「默认屏幕方向」设置：横屏 / 竖屏 / 自动（宽屏视频横屏，竖屏视频竖屏）
    LaunchedEffect(
        state.prefs.defaultOrientation,
        state.videoWidth,
        state.videoHeight,
        isLandscape,
        activity,
    ) {
        if (orientationChosenByUser || defaultOrientationApplied) return@LaunchedEffect
        val act = activity ?: return@LaunchedEffect
        when (state.prefs.defaultOrientation) {
            VideoDefaultOrientation.LANDSCAPE -> {
                defaultOrientationApplied = true
                if (!isLandscape) {
                    runCatching { act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE }
                }
            }
            VideoDefaultOrientation.PORTRAIT -> {
                defaultOrientationApplied = true
                if (isLandscape) {
                    runCatching { act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                }
            }
            else -> {
                if (state.videoWidth > 0 && state.videoHeight > 0) {
                    defaultOrientationApplied = true
                    val wantLandscape = state.videoWidth > state.videoHeight
                    if (wantLandscape != isLandscape) {
                        runCatching {
                            act.requestedOrientation = if (wantLandscape) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            }
                        }
                    }
                }
            }
        }
    }

    fun toggleFullscreen() {
        orientationChosenByUser = true
        runCatching {
            activity?.requestedOrientation = if (isLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    // 返回键：先收起菜单/面板；锁屏先解锁；横屏先切回竖屏；竖屏才退出播放页
    BackHandler {
        when {
            speedMenuOpen -> speedMenuOpen = false
            sleepMenuOpen -> sleepMenuOpen = false
            panel != null -> panel = null
            locked -> {
                locked = false
                wake()
                showHint("已解锁")
            }
            isLandscape -> {
                orientationChosenByUser = true
                runCatching { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
            }
            else -> {
                vm.saveProgress()
                onBack()
            }
        }
    }

    fun setWindowBrightness(value: Float) {
        val window = activity?.window ?: return
        val lp = window.attributes
        lp.screenBrightness = value.coerceIn(0.01f, 1f)
        window.attributes = lp
    }

    // 画中画进入/退出状态 + 切后台自动 PiP
    DisposableEffect(lifecycleOwner, state.prefs.autoPip, state.prefs.backgroundAudio, state.isPlaying) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME, Lifecycle.Event.ON_PAUSE -> {
                    inPip = activity?.isInPictureInPictureMode == true
                }
                Lifecycle.Event.ON_STOP -> {
                    inPip = activity?.isInPictureInPictureMode == true
                    // 后台音频播放关闭且没进画中画：切后台/锁屏直接暂停，不继续出声
                    val prefsNow = currentPrefsState.value
                    val p = currentPlayerState.value
                    if (!prefsNow.backgroundAudio && !prefsNow.autoPip &&
                        activity?.isInPictureInPictureMode != true && p?.isPlaying == true
                    ) {
                        runCatching { p.pause() }
                    }
                }
                Lifecycle.Event.ON_DESTROY -> {
                    inPip = false
                    PipController.inPip = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val enterAutoPip: () -> Unit = {
        val act = activity
        val prefsNow = currentPrefsState.value
        if (act != null && !act.isInPictureInPictureMode && currentPlayerState.value?.isPlaying == true &&
            // 自动画中画优先：即使旧数据里两个开关同时为 true，也优先 PiP
            prefsNow.autoPip && !state.exitRequested
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                runCatching {
                    act.enterPictureInPictureMode(
                        PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build(),
                    )
                    inPip = true
                }
            }
        }
    }
    val enterAutoPipState = rememberUpdatedState(enterAutoPip)
    // Android 12+ 在 onUserLeaveHint（按 Home 时、onPause 之前）进入 PiP 更可靠
    DisposableEffect(activity) {
        PipController.onUserLeaveHint = { enterAutoPipState.value() }
        onDispose {
            PipController.onUserLeaveHint = null
            PipController.inPip = false
        }
    }

    // 仅在用户主动离页（Home/最近任务，onUserLeaveHint）时自动进 PiP；锁屏走听视频/直接续播，不在息屏时弹小窗

    // 睡眠定时到点退出播放页
    LaunchedEffect(state.exitRequested) {
        if (state.exitRequested) {
            vm.saveProgress()
            onBack()
        }
    }

    // 控件 3.2 秒自动隐藏；锁屏后锁按钮保持常显，保证随时可以解锁
    val panelOpen = panel != null || speedMenuOpen || sleepMenuOpen
    LaunchedEffect(controlsVisible, state.isPlaying, tick, dragFraction, panelOpen, locked, state.autoNextCountdown) {
        if (!locked && controlsVisible && state.isPlaying && dragFraction == null && !panelOpen && state.autoNextCountdown == null) {
            delay(3200)
            controlsVisible = false
        }
    }

    // 双击快进提示 850ms 后消失
    LaunchedEffect(seekNonce) {
        if (seekSide != null) {
            delay(850)
            seekSide = null
            seekTotal = 0
        }
    }

    // 自定义字幕层（支持延迟与字号）；PlayerView 自带字幕视图隐藏，避免双份字幕
    var displayedCue by remember { mutableStateOf("") }
    LaunchedEffect(state.cueText, state.subtitleDelayMs, state.subtitleEnabled) {
        if (!state.subtitleEnabled) {
            displayedCue = ""
            return@LaunchedEffect
        }
        if (state.cueText.isBlank()) {
            if (state.subtitleDelayMs > 0) {
                delay(state.subtitleDelayMs)
            }
            displayedCue = ""
        } else if (state.subtitleDelayMs > 0) {
            delay(state.subtitleDelayMs)
            displayedCue = state.cueText
        } else {
            displayedCue = state.cueText
        }
    }
    val subtitleSp = when (state.subtitleSizeLevel) {
        0 -> 14.sp
        2 -> 22.sp
        else -> 18.sp
    }

    fun handleDoubleTap(x: Float) {
        val w = boxWidthPx.coerceAtLeast(1).toFloat()
        if (zoomScale > 1.01f && (x < w * 0.18f || x > w * 0.82f)) {
            zoomScale = 1f
            zoomOffset = Offset.Zero
            showHint("已恢复适应画面")
            return
        }
        when {
            x < w / 3f -> {
                vm.seekBy(-10_000)
                if (seekSide == -1) seekTotal += 10 else { seekSide = -1; seekTotal = 10 }
                seekNonce++
                wake()
            }
            x > w * 2f / 3f -> {
                vm.seekBy(10_000)
                if (seekSide == 1) seekTotal += 10 else { seekSide = 1; seekTotal = 10 }
                seekNonce++
                wake()
            }
            else -> {
                vm.togglePlay()
                wake()
            }
        }
    }

    fun captureFrame() {
        val win = activity?.window
        if (win == null) {
            showHint("保存失败")
            return
        }
        val root = win.decorView
        val w = root.width
        val h = root.height
        if (w <= 0 || h <= 0) {
            showHint("保存失败")
            return
        }
        runCatching {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            PixelCopy.request(win, Rect(0, 0, w, h), bmp, { result ->
                if (result == PixelCopy.SUCCESS) {
                    scope.launch(crashContext + Dispatchers.IO) {
                        val ok = saveBitmapToGallery(context, bmp)
                        bmp.recycle()
                        withContext(Dispatchers.Main) { showHint(if (ok) "已保存" else "保存失败") }
                    }
                } else {
                    bmp.recycle()
                    showHint("保存失败")
                }
            }, Handler(Looper.getMainLooper()))
        }.onFailure { showHint("保存失败") }
    }

    val request = state.request
    val pipActive = PipController.inPip || activity?.isInPictureInPictureMode == true || inPip

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(if (isLandscape) Modifier else Modifier.statusBarsPadding())
            .onSizeChanged { boxWidthPx = it.width.coerceAtLeast(1) },
    ) {
        // 竖屏：视频区按 16:9 占满宽度置顶；横屏：视频铺满全屏
        val videoAreaModifier = if (isLandscape) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .align(Alignment.TopCenter)
        }
        val videoOverlayModifier = if (isLandscape) {
            Modifier.fillMaxSize()
        } else {
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .align(Alignment.TopCenter)
        }
        Box(modifier = videoAreaModifier) {
        if (player != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = if (zoomScale > 1f) zoomOffset.x else 0f
                        translationY = if (zoomScale > 1f) zoomOffset.y else 0f
                    },
            ) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            setShutterBackgroundColor(android.graphics.Color.BLACK)
                            subtitleView?.visibility = View.GONE
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            playerView = this
                        }
                    },
                    update = { view ->
                        view.player = player
                        if (playerViewMountedLogged.getAndSet(player) !== player) {
                            CrashLogger.recordPlaybackBreadcrumb(
                                orbisApp ?: context.applicationContext,
                                "PlayerView 已挂载",
                            )
                        }
                        view.resizeMode = when (state.resizeMode) {
                            1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                        }
                        view.subtitleView?.visibility = View.GONE
                    },
                    onRelease = { view ->
                        view.player = null
                        if (playerView === view) playerView = null
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        // 画面空白区域统一手势层：只负责单击/双击/长按/拖动/双指缩放；
        // 位于按钮层下方，按钮自己消费点击；锁屏时此层完全不响应。
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(locked) {
                    if (locked) return@pointerInput
                    val longPressTimeoutMs = 500L
                    val longPressSlop = 24.dp.toPx()
                    val dragSlop = 16.dp.toPx()
                    var pendingSingleTapJob: Job? = null
                    var lastTapUpTime = 0L
                    var lastTapPos = Offset.Zero
                    try {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPos = down.position
                            val downTime = SystemClock.uptimeMillis()
                            val width = boxWidthPx.coerceAtLeast(1).toFloat()
                            val height = size.height.coerceAtLeast(1).toFloat()
                            var multiTouch = false
                            var dragStarted = false
                            var dragMode = 0 // 0 未定 / 1 横滑 / 2 亮度 / 3 音量 / 4 放大后平移
                            var totalDx = 0f
                            var totalDy = 0f
                            var startPos = currentPositionState.value
                            var startBrightness = 0.5f
                            var startVolume = 1f
                            var prevDist = 0f
                            var longPressActive = false
                            try {
                                while (true) {
                                    val elapsed = SystemClock.uptimeMillis() - downTime
                                    val waitLongPress = !multiTouch && !dragStarted && dragMode == 0 && !longPressActive
                                    val event = if (waitLongPress) {
                                        val remaining = (longPressTimeoutMs - elapsed).coerceAtLeast(1L)
                                        withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                    } else {
                                        awaitPointerEvent()
                                    }
                                    if (event == null) {
                                        // 满 500ms 没抬手、没移动超过 24dp、没有多指：进入临时 2 倍速
                                        if (!multiTouch && !dragStarted && dragMode == 0 && currentPlayerState.value != null) {
                                            longPressActive = true
                                            vm.beginTempSpeed()
                                            tempSpeed = true
                                            while (true) {
                                                val pressEvent = awaitPointerEvent()
                                                pressEvent.changes.forEach { it.consume() }
                                                if (pressEvent.changes.none { it.pressed }) break
                                            }
                                        }
                                        return@awaitEachGesture
                                    }
                                    val pressed = event.changes.filter { it.pressed }
                                    if (multiTouch || event.changes.size >= 2) {
                                        multiTouch = true
                                        if (pressed.size >= 2) {
                                            val p1 = pressed[0].position
                                            val p2 = pressed[1].position
                                            val dist = (p1 - p2).getDistance()
                                            if (prevDist > 0f && dist > 0f) {
                                                zoomScale = (zoomScale * dist / prevDist).coerceIn(1f, 3f)
                                                if (zoomScale <= 1.001f) {
                                                    zoomOffset = Offset.Zero
                                                } else {
                                                    val pan = pressed[0].position - pressed[0].previousPosition
                                                    zoomOffset = Offset(zoomOffset.x + pan.x, zoomOffset.y + pan.y)
                                                }
                                            }
                                            prevDist = dist
                                        } else {
                                            prevDist = 0f
                                        }
                                        event.changes.forEach { it.consume() }
                                        if (pressed.isEmpty()) return@awaitEachGesture
                                        continue
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                    if (change == null) return@awaitEachGesture
                                    if (!change.pressed) {
                                        val upPos = change.position
                                        if (!dragStarted && dragMode == 0) {
                                            val now = SystemClock.uptimeMillis()
                                            val isDouble = lastTapUpTime > 0L &&
                                                now - lastTapUpTime <= viewConfiguration.doubleTapTimeoutMillis &&
                                                (upPos - lastTapPos).getDistance() <= viewConfiguration.touchSlop * 2.5f &&
                                                pendingSingleTapJob != null
                                            if (isDouble) {
                                                pendingSingleTapJob?.cancel()
                                                pendingSingleTapJob = null
                                                lastTapUpTime = 0L
                                                handleDoubleTap(upPos.x)
                                            } else {
                                                pendingSingleTapJob?.cancel()
                                                lastTapUpTime = now
                                                lastTapPos = upPos
                                                pendingSingleTapJob = scope.launch(crashContext) {
                                                    delay(viewConfiguration.doubleTapTimeoutMillis + 24L)
                                                    if (lastTapUpTime == now) {
                                                        if (controlsVisible) {
                                                            controlsVisible = false
                                                        } else {
                                                            wake()
                                                        }
                                                    }
                                                }
                                            }
                                        } else if (dragMode == 1) {
                                            horizontalPreviewMs?.let { vm.seekTo(it); wake() }
                                        }
                                        return@awaitEachGesture
                                    }
                                    val move = (change.position - downPos).getDistance()
                                    if (!dragStarted && move >= longPressSlop) {
                                        dragStarted = true
                                        dragMode = if (currentZoomState.value > 1.01f) 4 else 0
                                        totalDx = 0f
                                        totalDy = 0f
                                        startPos = currentPositionState.value
                                        val winBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
                                        startBrightness = if (winBrightness in 0f..1f) winBrightness else 0.5f
                                        startVolume = currentPlayerState.value?.volume ?: 1f
                                    }
                                    if (dragStarted) {
                                        val delta = change.position - change.previousPosition
                                        if (dragMode == 0) {
                                            totalDx += delta.x
                                            totalDy += delta.y
                                            if (abs(totalDx) > dragSlop || abs(totalDy) > dragSlop) {
                                                dragMode = if (abs(totalDx) > abs(totalDy)) {
                                                    1
                                                } else if (downPos.x < width / 2f) {
                                                    2
                                                } else {
                                                    3
                                                }
                                                if (dragMode == 1) totalDx = 0f else totalDy = 0f
                                            }
                                        }
                                        when (dragMode) {
                                            1 -> {
                                                totalDx += delta.x
                                                val dur = state.durationMs
                                                val deltaMs = (totalDx / width * 90_000L).toLong()
                                                val preview = (startPos + deltaMs).coerceIn(0L, if (dur > 0) dur else Long.MAX_VALUE)
                                                horizontalPreviewMs = preview
                                                horizontalDeltaText = (if (deltaMs >= 0) "+" else "") + "${deltaMs / 1000}s"
                                                change.consume()
                                            }
                                            2 -> {
                                                totalDy += delta.y
                                                val value = (startBrightness - totalDy / (height * 0.7f)).coerceIn(0f, 1f)
                                                setWindowBrightness(value)
                                                verticalIndicator = VerticalIndicator(true, value)
                                                change.consume()
                                            }
                                            3 -> {
                                                totalDy += delta.y
                                                val value = (startVolume - totalDy / (height * 0.7f)).coerceIn(0f, 1f)
                                                currentPlayerState.value?.volume = value
                                                verticalIndicator = VerticalIndicator(false, value)
                                                change.consume()
                                            }
                                            4 -> {
                                                zoomOffset = Offset(zoomOffset.x + delta.x, zoomOffset.y + delta.y)
                                                change.consume()
                                            }
                                        }
                                    }
                                }
                            } finally {
                                if (longPressActive) {
                                    vm.endTempSpeed()
                                    tempSpeed = false
                                }
                                horizontalPreviewMs = null
                                horizontalDeltaText = ""
                                if (dragMode == 2 || dragMode == 3) {
                                    scope.launch(crashContext) {
                                        delay(800)
                                        verticalIndicator = null
                                    }
                                }
                            }
                        }
                    } finally {
                        pendingSingleTapJob?.cancel()
                    }
                },
        )

        // 字幕层
        if (!pipActive && state.subtitleEnabled && displayedCue.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(if (isLandscape) Modifier.navigationBarsPadding() else Modifier)
                    .padding(
                        start = 24.dp,
                        end = 24.dp,
                        bottom = if (controlsVisible) {
                            if (isLandscape) 126.dp else 96.dp
                        } else {
                            if (isLandscape) 30.dp else 8.dp
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = displayedCue,
                    color = Color.White,
                    fontSize = subtitleSp,
                    lineHeight = subtitleSp * 1.32f,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.58f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        // 状态提示 / 重试 / 手动换源
        when {
            request == null -> CenterHintBox("没有可播放的内容")
            state.error != null -> {
                val needsSource = state.errorNeedsManualSource || state.sourceOptions.isNotEmpty()
                CenterHintBox(
                    state.error ?: "播放失败",
                    actionText = if (locked) null else if (needsSource) "换源" else "重试",
                    onAction = if (locked) {
                        null
                    } else if (needsSource) {
                        {
                            panel = "sources"
                            vm.loadSourceOptions()
                            wake()
                        }
                    } else {
                        vm::retry
                    },
                )
            }
            state.statusMessage != null -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = state.statusMessage.orEmpty(),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            state.sourceResolved && player == null -> CenterHintBox("已导入源中暂无此资源")
            state.isBuffering && !state.ended -> CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.align(Alignment.Center).size(34.dp),
            )
        }

        // 播完停在最后一帧：重播按钮（裸图标、无圆圈底）
        if (!pipActive && !locked && state.ended && state.autoNextCountdown == null && player != null && state.error == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .scaleClickable {
                            vm.replayCurrent()
                            wake()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(systemName = "arrow.counterclockwise", contentDescription = "重播", tint = Color.White, size = 40.dp)
                }
                Spacer(Modifier.height(4.dp))
                Text("重播", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        // 锁屏按钮：锁定后只显示此按钮并保持常显（视频左侧中部），裸图标无圆圈底
        if (!pipActive && locked) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                PlayerBareIconButton(
                    systemName = "lock.fill",
                    contentDescription = "已锁定，点击解锁",
                    onClick = {
                        locked = false
                        wake()
                        showHint("已解锁")
                    },
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "已锁定",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        } // end video area

        // 控件层：与视频区域完全重叠；仅具体按钮消费点击；竖屏也全部叠在 16:9 视频画面内
        AnimatedVisibility(
            visible = !pipActive && !locked && controlsVisible && request != null,
            modifier = videoOverlayModifier,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(200)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.55f),
                            0.30f to Color.Transparent,
                            0.68f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.78f),
                        ),
                    ),
            ) {
                var clockText by remember { mutableStateOf("") }
                val batteryPercent = remember {
                    runCatching {
                        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                        if (level >= 0 && scale > 0) level * 100 / scale else null
                    }.getOrNull()
                }
                LaunchedEffect(Unit) {
                    while (true) {
                        clockText = java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date())
                        delay(30_000L)
                    }
                }
                // 顶栏：一排裸白色线条图标；标题/集数在左侧小字显示
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerBareIconButton(
                        systemName = "xmark",
                        contentDescription = "关闭",
                        onClick = {
                            if (isLandscape) {
                                orientationChosenByUser = true
                                runCatching { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
                            } else {
                                vm.saveProgress()
                                onBack()
                            }
                        },
                    )
                    val episode = vm.currentEpisode()
                    val sub = if (request?.mediaType == MediaType.Tv && episode != null) {
                        episodeCode(episode.seasonNumber, episode.episodeNumber) + " · " + episode.name
                    } else {
                        ""
                    }
                    Column(Modifier.weight(0.85f).padding(horizontal = 2.dp)) {
                        Text(
                            text = request?.title.orEmpty(),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.weight(1.35f).horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PlayerBareIconButton(
                            systemName = "tv",
                            contentDescription = "投屏",
                            onClick = {
                                showHint("投屏暂未接入设备")
                                wake()
                            },
                        )
                        PlayerBareIconButton(
                            systemName = "aspectratio",
                            contentDescription = "画面比例",
                            onClick = {
                                val mode = vm.cycleResizeMode()
                                showHint(when (mode) { 1 -> "裁切铺满"; 2 -> "拉伸画面"; else -> "适应画面" })
                                wake()
                            },
                        )
                        PlayerBareIconButton(
                            systemName = if (isLandscape) "arrow.down.right.and.arrow.up.left" else "arrow.up.left.and.arrow.down.right",
                            contentDescription = if (isLandscape) "退出全屏" else "全屏",
                            onClick = {
                                toggleFullscreen()
                                wake()
                            },
                        )
                        PlayerBareIconButton(
                            systemName = "arrow.clockwise",
                            contentDescription = "刷新换线路",
                            onClick = {
                                panel = "sources"
                                vm.loadSourceOptions()
                                wake()
                            },
                        )
                        PlayerBareIconButton(
                            systemName = "pip.enter",
                            contentDescription = "画中画",
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    runCatching {
                                        activity?.enterPictureInPictureMode(
                                            PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build(),
                                        )
                                    }
                                }
                                wake()
                            },
                        )
                        PlayerBareIconButton(
                            systemName = "captions.bubble",
                            contentDescription = "字幕",
                            onClick = {
                                panel = "tracks"
                                wake()
                            },
                        )
                        PlayerBareIconButton(
                            systemName = "camera",
                            contentDescription = "截图",
                            onClick = {
                                captureFrame()
                                wake()
                            },
                        )
                        PlayerBareIconButton(
                            systemName = "info.circle",
                            contentDescription = "播放信息",
                            onClick = {
                                panel = "info"
                                wake()
                            },
                        )
                        Box {
                            PlayerBareIconButton(
                                systemName = "timer",
                                contentDescription = "睡眠定时",
                                onClick = {
                                    sleepMenuOpen = true
                                    wake()
                                },
                            )
                            GlassPopupMenu(
                                expanded = sleepMenuOpen,
                                onDismissRequest = { sleepMenuOpen = false },
                                entries = listOf(
                                    GlassMenuEntry("15 分钟", selected = state.sleepTimerLabel == "15 分钟后暂停") {
                                        sleepMenuOpen = false; vm.startSleepTimer(15); wake()
                                    },
                                    GlassMenuEntry("30 分钟", selected = state.sleepTimerLabel == "30 分钟后暂停") {
                                        sleepMenuOpen = false; vm.startSleepTimer(30); wake()
                                    },
                                    GlassMenuEntry("45 分钟", selected = state.sleepTimerLabel == "45 分钟后暂停") {
                                        sleepMenuOpen = false; vm.startSleepTimer(45); wake()
                                    },
                                    GlassMenuEntry("60 分钟", selected = state.sleepTimerLabel == "60 分钟后暂停") {
                                        sleepMenuOpen = false; vm.startSleepTimer(60); wake()
                                    },
                                    GlassMenuEntry("本集播完", selected = state.sleepTimerLabel == "本集播完暂停") {
                                        sleepMenuOpen = false; vm.sleepAtEpisodeEnd(); wake()
                                    },
                                    GlassMenuEntry("关闭定时", selected = state.sleepTimerLabel == null) {
                                        sleepMenuOpen = false; vm.cancelSleepTimer(); wake()
                                    },
                                ),
                            )
                        }
                        Box {
                            PlayerBareTextButton(
                                text = speedLabel(state.speed),
                                contentDescription = "倍速",
                                onClick = {
                                    speedMenuOpen = true
                                    wake()
                                },
                            )
                            GlassPopupMenu(
                                expanded = speedMenuOpen,
                                onDismissRequest = { speedMenuOpen = false },
                                entries = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).map { sp ->
                                    GlassMenuEntry(
                                        label = speedLabel(sp),
                                        selected = abs(sp - state.speed) < 0.01f,
                                    ) {
                                        speedMenuOpen = false
                                        vm.setSpeed(sp)
                                        wake()
                                    }
                                },
                            )
                        }
                    }
                    val statusSmall = listOfNotNull(
                        clockText.takeIf { it.isNotBlank() },
                        batteryPercent?.let { "$it%" },
                    ).joinToString(" ")
                    if (statusSmall.isNotBlank()) {
                        Text(
                            text = statusSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 9.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 3.dp),
                        )
                    }
                }

                // 中央大播放键：只在暂停时显示，实心白色三角、无圆圈底
                if (player != null && !state.isPlaying && !state.ended && !state.isBuffering && state.error == null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(64.dp)
                            .scaleClickable {
                                vm.togglePlay()
                                wake()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        SfIcon(
                            systemName = "play.fill",
                            contentDescription = "播放",
                            tint = Color.White,
                            size = 44.dp,
                        )
                    }
                }

                // 底栏：播放信息小字 -> 进度条与时间 -> 最底控制排，全部叠在视频画面内
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .then(if (isLandscape) Modifier.navigationBarsPadding() else Modifier)
                        .padding(horizontal = 2.dp, vertical = 2.dp),
                ) {
                    val infoParts = buildList {
                        if (state.videoHeight > 0) add("${state.videoHeight}P")
                        state.frameRate?.takeIf { it > 0f }?.let { add("${it.roundToInt()}FPS") }
                        state.bitrate?.takeIf { it > 0 }?.let { add("${it / 1000}kbps") }
                    }
                    if (infoParts.isNotEmpty()) {
                        Text(
                            text = infoParts.joinToString(" "),
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp),
                        )
                    }
                    val hasDuration = state.durationMs > 0L
                    val duration = state.durationMs.coerceAtLeast(1L)
                    val fraction = dragFraction ?: (state.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    val bufferedFraction = (state.bufferedMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        .coerceAtLeast(fraction)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (dragFraction != null) dragPreviewText else if (hasDuration) formatClock(state.positionMs) else "--:--",
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 11.sp,
                            modifier = Modifier.width(42.dp),
                        )
                        PlayerProgressBar(
                            modifier = Modifier.weight(1f),
                            fraction = fraction,
                            bufferedFraction = bufferedFraction,
                            dragging = dragFraction != null,
                            enabled = player != null,
                            onDrag = { f ->
                                dragFraction = f
                                dragPreviewText = formatClock((f * duration).toLong())
                            },
                            onDragEnd = { f ->
                                dragFraction = null
                                if (player != null) vm.seekTo((f * duration).toLong())
                                wake()
                            },
                        )
                        Text(
                            text = if (hasDuration) formatClock(state.durationMs) else "--:--",
                            color = Color.White.copy(alpha = 0.86f),
                            fontSize = 11.sp,
                            textAlign = TextAlign.End,
                            modifier = Modifier.width(42.dp),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val hasPrev = vm.hasPrevEpisode()
                        val hasNext = vm.hasNextEpisode()
                        PlayerBareIconButton(
                            systemName = "lock.open.fill",
                            contentDescription = "锁定屏幕",
                            size = 21.dp,
                            onClick = {
                                panel = null
                                speedMenuOpen = false
                                sleepMenuOpen = false
                                locked = true
                                controlsVisible = false
                                showHint("屏幕已锁定")
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        PlayerBareIconButton(
                            systemName = "backward.end.fill",
                            contentDescription = "上一集",
                            size = 25.dp,
                            enabled = hasPrev,
                            onClick = {
                                if (hasPrev) {
                                    vm.playPrev()
                                    wake()
                                }
                            },
                        )
                        PlayerBareIconButton(
                            systemName = if (state.isPlaying) "pause.fill" else "play.fill",
                            contentDescription = if (state.isPlaying) "暂停" else "播放",
                            size = 31.dp,
                            onClick = {
                                vm.togglePlay()
                                wake()
                            },
                        )
                        PlayerBareIconButton(
                            systemName = "forward.end.fill",
                            contentDescription = "下一集",
                            size = 25.dp,
                            enabled = hasNext,
                            onClick = {
                                if (hasNext) {
                                    vm.playNext()
                                    wake()
                                }
                            },
                        )
                        Spacer(Modifier.weight(1f))
                        PlayerBareIconButton(
                            systemName = "list.bullet",
                            contentDescription = "选集",
                            size = 22.dp,
                            onClick = {
                                panel = "episodes"
                                wake()
                            },
                        )
                    }
                }
            }
        }
        // 跳过片头 / 下一集：跟随视频区域右下、底栏上方，控件隐藏时一起隐藏
        Box(modifier = videoOverlayModifier) {
            if (!pipActive && !locked && controlsVisible && request != null && player != null && state.error == null) {
                val episode = vm.currentEpisode()
                val remaining = state.durationMs - state.positionMs
                val skipIntroMs = state.prefs.skipIntroSec.coerceIn(5, 300) * 1000L
                val skipOutroMs = state.prefs.skipOutroSec.coerceIn(5, 300) * 1000L
                val showSkipIntro = state.prefs.skipIntro && !introSkipped && episode != null &&
                    request?.mediaType == MediaType.Tv &&
                    state.positionMs in 3000L..maxOf(180_000L, skipIntroMs + 60_000L) &&
                    !state.ended && state.autoNextCountdown == null
                val showNextEp = episode != null && request?.mediaType == MediaType.Tv &&
                    state.durationMs > 0 && remaining in 1..skipOutroMs && vm.hasNextEpisode() &&
                    !state.ended && state.autoNextCountdown == null
                if (showSkipIntro || showNextEp || state.autoNextCountdown != null) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .then(if (isLandscape) Modifier.navigationBarsPadding() else Modifier)
                            .padding(end = 12.dp, bottom = 104.dp),
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (showSkipIntro) {
                            GlassCapsuleText("跳过片头 +${state.prefs.skipIntroSec}s") {
                                vm.seekBy(skipIntroMs)
                                introSkipped = true
                                wake()
                            }
                        }
                        if (showNextEp) {
                            GlassCapsuleText("跳过片尾 · 下一集") {
                                vm.playNext()
                                wake()
                            }
                        }
                        state.autoNextCountdown?.let { n ->
                            GlassCapsuleText("${n} 秒后播放下一集 · 取消") {
                                vm.cancelAutoNext()
                                wake()
                            }
                        }
                    }
                }
            }
        }

        // 竖屏视频下方的信息内容区（不是播放控件，禁止放任何播放按钮）
        if (!isLandscape && !pipActive && request != null) {
            val episode = vm.currentEpisode()
            val sourceLabel = state.request?.sourceName?.takeIf { it.isNotBlank() } ?: "TMDB"
            Column(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(top = portraitVideoHeight + 18.dp, start = 20.dp, end = 20.dp),
            ) {
                Text(
                    text = state.request?.title.orEmpty().ifBlank { "正在播放" },
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (episode != null && state.request?.mediaType == MediaType.Tv) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = episodeCode(episode.seasonNumber, episode.episodeNumber) +
                            episode.name.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty(),
                        color = Color.White.copy(alpha = 0.64f),
                        fontSize = 13.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "当前来源：$sourceLabel · ${state.currentLineName}",
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val brief = episode?.overview?.takeIf { it.isNotBlank() }
                if (brief != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = brief,
                        color = Color.White.copy(alpha = 0.42f),
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // 视频画面上的手势指示层（位置跟随视频区域，不拦截按钮点击）
        Box(modifier = videoOverlayModifier) {
        // 双击快进/快退圆形涟漪 + 文案
        seekSide?.let { side ->
            Box(
                modifier = Modifier
                    .align(if (side < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 34.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f))
                        .border(1.dp, Color.White.copy(alpha = 0.32f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = (if (side < 0) "-" else "+") + "${seekTotal}s",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 横滑预览进度（中央）
        horizontalPreviewMs?.let { target ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "${formatClock(target)} / ${formatClock(state.durationMs)}",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (horizontalDeltaText.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = horizontalDeltaText,
                        color = if (horizontalDeltaText.startsWith("-")) Color(0xFFFF6B6B) else SystemBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // 左/右上下滑亮度、音量竖向指示条
        verticalIndicator?.let { ind ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.68f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                SfIcon(
                    systemName = if (ind.isBrightness) "sun.max.fill" else if (ind.value <= 0.01f) "speaker.slash.fill" else "speaker.wave.2.fill",
                    contentDescription = null,
                    tint = Color.White,
                    size = 18.dp,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(110.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.24f)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(ind.value.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "${(ind.value * 100).toInt()}%",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // 长按 2 倍速提示
        if (tempSpeed) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.64f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "2.0x 快进中",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        // 轻提示：已保存 / 保存失败 / 比例档位切换
        centerHint?.let { hint ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(50))
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(text = hint, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
        } // end video overlay

        // 选集/线路、音轨/字幕、播放信息 底部玻璃面板
        if (!pipActive && panel != null) {
            val panelType = panel
            PlayerGlassPanel(onDismiss = { panel = null }) {
                when (panelType) {
                    "episodes" -> EpisodeSelectionPanel(
                        state = state,
                        currentPositionMs = state.positionMs,
                        onOpenSources = {
                            vm.loadSourceOptions()
                            panel = "sources"
                            wake()
                        },
                        onSelectEpisode = { idx ->
                            vm.selectEpisode(idx)
                            panel = null
                            wake()
                        },
                        onSelectLine = { lineIdx ->
                            vm.selectLine(lineIdx, state.positionMs)
                            wake()
                        },
                    )
                    "sources" -> SourceSelectionPanel(
                        state = state,
                        onSelectSource = { row ->
                            vm.switchSource(row, state.positionMs)
                            panel = null
                            wake()
                        },
                    )
                    "tracks" -> TracksPanel(
                        state = state,
                        onSelectAudio = { vm.selectAudio(it) },
                        onDisableSubtitle = { vm.disableSubtitle() },
                        onSelectSubtitle = { vm.selectSubtitle(it) },
                        onDelay = { vm.adjustSubtitleDelay(it) },
                        onSize = { vm.setSubtitleSizeLevel(it) },
                    )
                    "info" -> PlayInfoPanel(state = state)
                }
            }
        }
    }

    if (showExternalPrompt) {
        AlertDialog(
            onDismissRequest = { showExternalPrompt = false },
            containerColor = Color(0xFF1C1C1E),
            titleContentColor = Color.White,
            textContentColor = Color.White.copy(alpha = 0.78f),
            title = { Text("播放失败，是否用外部播放器打开？", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text(state.error ?: "内置播放器无法播放当前地址，可尝试用 MX Player / VLC 等外部播放器打开。", fontSize = 14.sp) },
            confirmButton = {
                TextButton(onClick = {
                    showExternalPrompt = false
                    val req = state.request
                    val ep = vm.currentEpisode()
                    val url = ep?.url?.trim().orEmpty()
                    val title = listOf(req?.title.orEmpty(), ep?.name.orEmpty())
                        .filter { it.isNotBlank() }
                        .joinToString(" ")
                    val ok = if (url.isNotEmpty()) ExternalVideoPlayer.launch(context, url, title) else false
                    if (ok) {
                        onBack()
                    } else {
                        showHint(if (url.isEmpty()) "当前内容没有外部播放地址" else "未找到可用的外部播放器")
                    }
                }) {
                    Text("用外部播放器", color = SystemBlue, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExternalPrompt = false }) {
                    Text("取消", color = Color.White.copy(alpha = 0.72f))
                }
            },
        )
    }
}

private fun speedLabel(speed: Float): String {
    val raw = String.format(Locale.US, "%.2f", speed)
    return raw.trimEnd('0').trimEnd('.') + "x"
}

/**
 * 播放页裸图标按钮：白色线条图标直接放在画面上，无圆圈底 / 无玻璃背景；
 * 点击热区固定不小于 44dp，按下透明度反馈。
 */
@Composable
private fun PlayerBareIconButton(
    systemName: String,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    size: Dp = 24.dp,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (!enabled) 0.35f else if (pressed) 0.52f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "bareIconAlpha",
    )
    Box(
        modifier = modifier
            .size(44.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(
            systemName = systemName,
            contentDescription = contentDescription,
            tint = tint.copy(alpha = tint.alpha * alpha),
            size = size,
        )
    }
}

@Composable
private fun PlayerBareTextButton(
    text: String,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val alpha by animateFloatAsState(
        targetValue = if (!enabled) 0.35f else if (pressed) 0.52f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "bareTextAlpha",
    )
    Box(
        modifier = modifier
            .size(44.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = Color.White.copy(alpha = alpha),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun GlassCapsuleText(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .scaleClickable(onClick = onClick)
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.60f))
            .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

/** 可拖动进度条：已缓冲白色 40% + 已播白色，拖动时进度点放大 */
@Composable
private fun PlayerProgressBar(
    fraction: Float,
    bufferedFraction: Float,
    dragging: Boolean,
    enabled: Boolean,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Box(
        modifier = modifier
            .height(30.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(enabled, widthPx) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    fun toFraction(x: Float): Float = (x / widthPx.toFloat()).coerceIn(0f, 1f)
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var current = toFraction(down.position.x)
                    currentOnDrag(current)
                    drag(down.id) { change ->
                        current = toFraction(change.position.x)
                        currentOnDrag(current)
                        change.consume()
                    }
                    currentOnDragEnd(current)
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(30.dp)) {
            val trackH = 2.dp.toPx()
            val cy = size.height / 2f
            val top = cy - trackH / 2f
            val radius = CornerRadius(trackH / 2f, trackH / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.26f),
                topLeft = Offset(0f, top),
                size = Size(size.width, trackH),
                cornerRadius = radius,
            )
            val buf = bufferedFraction.coerceIn(0f, 1f)
            if (buf > 0f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.40f),
                    topLeft = Offset(0f, top),
                    size = Size(size.width * buf, trackH),
                    cornerRadius = radius,
                )
            }
            val safe = fraction.coerceIn(0f, 1f)
            if (safe > 0f) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(0f, top),
                    size = Size(size.width * safe, trackH),
                    cornerRadius = radius,
                )
            }
            drawCircle(
                color = Color.White,
                radius = (if (dragging) 6.dp else 3.dp).toPx(),
                center = Offset(size.width * safe, cy),
            )
        }
    }
}

@Composable
private fun BoxScopeCenterHint(text: String, actionText: String? = null, onAction: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CenterHintContent(text, actionText, onAction)
    }
}

@Composable
private fun CenterHintBox(text: String, actionText: String? = null, onAction: (() -> Unit)? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CenterHintContent(text, actionText, onAction)
    }
}

@Composable
private fun CenterHintContent(text: String, actionText: String?, onAction: (() -> Unit)?) {
    Column(
        modifier = Modifier.padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Text(
                text = actionText,
                color = SystemBlue,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.scaleClickable(onClick = onAction).padding(horizontal = 20.dp, vertical = 8.dp),
            )
        }
    }
}

/* ------------------------------ 底部玻璃面板 ------------------------------ */

@Composable
private fun PlayerGlassPanel(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Brush.verticalGradient(listOf(Color(0xF228282A), Color(0xF21B1B1D))))
                .background(Color.White.copy(alpha = 0.10f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.28f)),
            )
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun EpisodeSelectionPanel(
    state: PlayerUiState,
    currentPositionMs: Long,
    onOpenSources: () -> Unit,
    onSelectEpisode: (Int) -> Unit,
    onSelectLine: (Int) -> Unit,
) {
    val request = state.request ?: return
    val episodes = request.episodes
    val lines = request.playLines
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("选集", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(SystemBlue.copy(alpha = 0.18f))
                    .clickable(onClick = onOpenSources)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SfIcon(systemName = "arrow.left.arrow.right", contentDescription = null, tint = SystemBlue, size = 12.dp)
                Spacer(Modifier.width(5.dp))
                Text("换源", color = SystemBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (lines.size > 1) {
            Spacer(Modifier.height(10.dp))
            val currentLineIndex = (request.seasonNumber - 1).coerceIn(0, lines.lastIndex)
            Text("线路", color = LabelSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                lines.forEachIndexed { index, line ->
                    val selected = index == currentLineIndex
                    Text(
                        text = line.name,
                        color = if (selected) Color.White else LabelSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        modifier = Modifier
                            .scaleClickable { onSelectLine(index) }
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) SystemBlue.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.10f))
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        if (episodes.isEmpty()) {
            Text("暂无可选剧集", color = LabelSecondary, fontSize = 14.sp, modifier = Modifier.padding(vertical = 20.dp))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                contentPadding = PaddingValues(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                itemsIndexed(episodes, key = { idx, ep -> "${ep.episodeNumber}-$idx" }) { idx, ep ->
                    val selected = idx == state.episodeIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) SystemBlue.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable { onSelectEpisode(idx) }
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = ep.episodeNumber.toString().padStart(2, '0'),
                            color = if (selected) SystemBlue else LabelSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.width(34.dp),
                        )
                        Text(
                            text = ep.name.ifBlank { "第 ${ep.episodeNumber} 集" },
                            color = if (selected) SystemBlue else LabelPrimary,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            SfIcon(systemName = "waveform", contentDescription = "当前播放", tint = SystemBlue, size = 14.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceSelectionPanel(
    state: PlayerUiState,
    onSelectSource: (VideoSourceSearchRow) -> Unit,
) {
    val req = state.request
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("换源", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (state.sourceSearchLoading) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = LabelSecondary, strokeWidth = 1.8.dp)
                Spacer(Modifier.width(6.dp))
                Text("搜索中…", color = LabelSecondary, fontSize = 12.sp)
            }
        }
        if (req != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "当前：${req.sourceName.ifBlank { "当前来源" }} · ${state.currentLineName}",
                color = LabelSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(10.dp))
        when {
            state.sourceOptions.isEmpty() && state.sourceSearchLoading -> {
                Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = LabelSecondary, strokeWidth = 1.8.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("正在搜索已导入片源…", color = LabelSecondary, fontSize = 14.sp)
                }
            }
            state.sourceOptions.isEmpty() && state.sourceSearchFinished -> {
                Text(
                    "没有找到其他可用片源，可前往设置导入更多片源",
                    color = LabelSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(state.sourceOptions, key = { "${it.sourceId}|${it.brief.vodId}" }) { row ->
                        val isCurrent = req != null && row.sourceId == req.sourceId && row.brief.vodId == req.vodId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) SystemBlue.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable(enabled = !isCurrent && !state.switchingSource) { onSelectSource(row) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = row.sourceName,
                                        color = if (isCurrent) SystemBlue else LabelSecondary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (isCurrent) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "当前",
                                            color = SystemBlue,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                                Text(
                                    text = row.brief.title,
                                    color = LabelPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val meta = listOfNotNull(
                                    row.brief.remarks.takeIf { it.isNotBlank() },
                                    row.brief.year.takeIf { it.isNotBlank() },
                                    row.latencyMs.takeIf { it > 0 }?.let { "${it}ms" },
                                ).joinToString(" · ")
                                if (meta.isNotBlank()) {
                                    Text(
                                        text = meta,
                                        color = LabelSecondary,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            if (isCurrent) {
                                SfIcon(systemName = "checkmark.circle.fill", contentDescription = "当前源", tint = SystemBlue, size = 16.dp)
                            } else if (state.switchingSource) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), color = LabelSecondary, strokeWidth = 1.6.dp)
                            } else {
                                SfIcon(systemName = "chevron.right", contentDescription = null, tint = LabelSecondary, size = 12.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TracksPanel(
    state: PlayerUiState,
    onSelectAudio: (VideoTrackOption) -> Unit,
    onDisableSubtitle: () -> Unit,
    onSelectSubtitle: (VideoTrackOption) -> Unit,
    onDelay: (Long) -> Unit,
    onSize: (Int) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 520.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text("音轨与字幕", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (state.audioTracks.size > 1) {
            Spacer(Modifier.height(12.dp))
            Text("音轨", color = LabelSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            state.audioTracks.forEach { track ->
                val selected = track.id == state.selectedAudioId
                TrackRow(label = track.label, selected = selected) { onSelectAudio(track) }
            }
        }
        if (state.subtitleTracks.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Text("字幕", color = LabelSecondary, fontSize = 12.sp)
            Spacer(Modifier.height(4.dp))
            TrackRow(label = "关闭", selected = !state.subtitleEnabled, onClick = onDisableSubtitle)
            state.subtitleTracks.forEach { track ->
                val selected = state.subtitleEnabled && track.id == state.selectedSubtitleId
                TrackRow(label = track.label, selected = selected) { onSelectSubtitle(track) }
            }
            if (state.subtitleEnabled) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("字幕延迟", color = LabelSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    GlassCapsuleText("-0.5s") { onDelay(-500) }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = String.format(Locale.US, "%+.1fs", state.subtitleDelayMs / 1000f),
                        color = LabelPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.width(52.dp),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.width(8.dp))
                    GlassCapsuleText("+0.5s") { onDelay(500) }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("字幕字号", color = LabelSecondary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    listOf("小", "中", "大").forEachIndexed { idx, label ->
                        val selected = state.subtitleSizeLevel == idx
                        Text(
                            text = label,
                            color = if (selected) Color.White else LabelSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .scaleClickable { onSize(idx) }
                                .clip(RoundedCornerShape(50))
                                .background(if (selected) SystemBlue.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.10f))
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (selected) SystemBlue else LabelPrimary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            SfIcon(systemName = "checkmark", contentDescription = "已选中", tint = SystemBlue, size = 14.dp)
        }
    }
}

@Composable
private fun PlayInfoPanel(state: PlayerUiState) {
    Column(
        Modifier
            .fillMaxWidth()
            .heightIn(max = 460.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Text("播放信息", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        if (state.videoWidth > 0 && state.videoHeight > 0) {
            InfoRow("分辨率", "${state.videoWidth} × ${state.videoHeight}")
        }
        state.bitrate?.takeIf { it > 0 }?.let { b ->
            InfoRow("码率", "${b / 1000} kbps")
        }
        state.frameRate?.takeIf { it > 0f }?.let { f ->
            InfoRow("帧率", String.format(Locale.US, "%.2f fps", f))
        }
        state.videoCodec?.takeIf { it.isNotBlank() }?.let { InfoRow("视频编码", it) }
        state.audioCodec?.takeIf { it.isNotBlank() }?.let { InfoRow("音频编码", it) }
        InfoRow("当前线路", state.currentLineName)
        val bufStatus = if (state.isBuffering) "缓冲中…" else buildString {
            append("已缓冲 ")
            append(formatClock(state.bufferedMs))
            if (state.durationMs > 0) {
                append(" / ")
                append(formatClock(state.durationMs))
            }
        }
        InfoRow("缓冲状态", bufStatus)
        state.sleepTimerLabel?.let { InfoRow("睡眠定时", it) }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = LabelSecondary, fontSize = 13.sp, modifier = Modifier.width(78.dp))
        Text(value, color = LabelPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

private suspend fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "OrbisClone_${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/OrbisClone")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@runCatching false
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } ?: return@runCatching false
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        true
    }.getOrDefault(false)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}