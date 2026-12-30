package com.wye.orbis.ui.video

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.view.ViewGroup
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.ResolvedPlaySource
import com.wye.orbis.data.video.TvEpisode
import com.wye.orbis.data.video.WatchProgress
import com.wye.orbis.data.video.watchedKeyFor
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

data class PlayerUiState(
    val request: PlaybackRequest? = null,
    val episodeIndex: Int = 0,
    val sourceResolved: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1f,
    val error: String? = null,
)

/**
 * 播放页 ViewModel（Media3 ExoPlayer）：
 * - 通过 VideoSourceResolver 占位接口取播放地址（当前实现返回 null -> 页面显示「暂未接入影视源」）
 * - 选集 / 倍速 / 进度记忆；播放中每 5 秒、暂停、切集、退出时写入继续观看
 * - 播完自动打「已看」并自动播放下一集
 */
@OptIn(UnstableApi::class)
class VideoPlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val store = container.videoLibraryStore
    private val resolver = container.videoSourceResolver

    private val _uiState = MutableStateFlow(PlayerUiState(request = container.pendingPlayback))
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playerState = MutableStateFlow<ExoPlayer?>(null)
    val playerState: StateFlow<ExoPlayer?> = _playerState.asStateFlow()

    private var exoPlayer: ExoPlayer? = null
    private val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    private var lastSavedPosition = 0L

    init {
        val request = container.pendingPlayback
        if (request != null) {
            container.pendingPlayback = null
            loadEpisode(request.episodeIndex, resume = true)
        }
        // 进度轮询：更新进度条并周期性保存继续观看
        viewModelScope.launch {
            while (isActive) {
                delay(350)
                val p = exoPlayer ?: continue
                val dur = p.duration.let { if (it > 0 && it != C.TIME_UNSET) it else _uiState.value.durationMs }
                val pos = p.currentPosition.coerceAtLeast(0L)
                _uiState.update { it.copy(positionMs = pos, durationMs = dur.coerceAtLeast(0L)) }
                if (p.isPlaying && pos - lastSavedPosition >= 5000) {
                    lastSavedPosition = pos
                    saveProgress()
                }
            }
        }
    }

    private fun loadEpisode(index: Int, resume: Boolean) {
        val state = _uiState.value
        val request = state.request ?: return
        if (index !in request.episodes.indices) return
        saveProgress()
        viewModelScope.launch {
            releasePlayer()
            _uiState.update {
                it.copy(
                    episodeIndex = index,
                    sourceResolved = false,
                    isPlaying = false,
                    isBuffering = false,
                    positionMs = 0L,
                    durationMs = 0L,
                    error = null,
                )
            }
            val episode = request.episodes[index]
            val directUrl = episode.url?.trim().orEmpty()
            val source = if (directUrl.isNotEmpty()) {
                ResolvedPlaySource(directUrl)
            } else {
                runCatching {
                    resolver.resolve(request.mediaType, request.tmdbId, episode.seasonNumber, episode.episodeNumber)
                }.getOrNull()
            }
            if (source == null) {
                // 影视源占位：接口暂无实现，界面提示未接入影视源
                _uiState.update { it.copy(sourceResolved = true) }
                return@launch
            }
            val saved = if (resume && !request.fromStart) {
                runCatching {
                    store.progressList.first().firstOrNull { progress ->
                        progress.mediaType == request.mediaType.key &&
                            progress.tmdbId == request.tmdbId &&
                            progress.seasonNumber == episode.seasonNumber &&
                            progress.episodeNumber == episode.episodeNumber
                    }
                }.getOrNull()
            } else {
                null
            }
            val canResume = saved != null && saved.positionMs > 3000 &&
                (saved.durationMs <= 0 || saved.positionMs < saved.durationMs - 5000)
            val exo = ExoPlayer.Builder(getApplication()).build()
            exoPlayer = exo
            _playerState.value = exo
            val item = MediaItem.Builder()
                .setUri(source.url)
                .setMediaMetadata(MediaMetadata.Builder().setTitle(request.title).build())
                .build()
            exo.setMediaItem(item, if (canResume) saved!!.positionMs else 0L)
            exo.setPlaybackSpeed(_uiState.value.speed)
            exo.prepare()
            exo.playWhenReady = true
            exo.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    if (exoPlayer !== exo) return
                    _uiState.update { it.copy(isPlaying = isPlaying) }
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
                            _uiState.update { it.copy(isBuffering = false, isPlaying = false) }
                            onEpisodeEnded()
                        }
                        Player.STATE_IDLE -> _uiState.update { it.copy(isBuffering = false) }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (exoPlayer !== exo) return
                    _uiState.update {
                        it.copy(
                            error = "播放失败（${error.errorCodeName}）",
                            isPlaying = false,
                            isBuffering = false,
                        )
                    }
                }
            })
            _uiState.update {
                it.copy(
                    sourceResolved = true,
                    positionMs = if (canResume) saved!!.positionMs else 0L,
                    durationMs = if (canResume) saved!!.durationMs else 0L,
                )
            }
        }
    }

    private fun onEpisodeEnded() {
        val state = _uiState.value
        val request = state.request ?: return
        val episode = request.episodes.getOrNull(state.episodeIndex) ?: return
        val duration = state.durationMs
        container.applicationScope.launch {
            store.setWatched(watchedKeyFor(request.mediaType, request.tmdbId, episode.seasonNumber, episode.episodeNumber), true)
            store.saveProgress(buildProgress(request, episode, duration, duration))
        }
        lastSavedPosition = 0L
        if (hasNextEpisode()) {
            loadEpisode(state.episodeIndex + 1, resume = false)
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
        )

    /** 保存当前播放进度到「继续观看」（没有进度时不写，避免无片源时产生空记录） */
    fun saveProgress() {
        val state = _uiState.value
        val request = state.request ?: return
        val episode = request.episodes.getOrNull(state.episodeIndex) ?: return
        val p = exoPlayer
        val pos = p?.currentPosition?.takeIf { it >= 0 } ?: state.positionMs
        val dur = p?.duration?.let { if (it != C.TIME_UNSET && it > 0) it else null } ?: state.durationMs
        if (pos <= 0 && dur <= 0) return
        val progress = buildProgress(request, episode, pos, dur)
        container.applicationScope.launch { store.saveProgress(progress) }
    }

    fun togglePlay() {
        val p = exoPlayer ?: return
        if (p.isPlaying) {
            p.pause()
            saveProgress()
        } else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            p.play()
        }
    }

    fun seekTo(ms: Long) {
        val p = exoPlayer ?: return
        val target = ms.coerceAtLeast(0L)
        p.seekTo(target)
        _uiState.update { it.copy(positionMs = target) }
    }

    fun cycleSpeed() {
        val current = _uiState.value.speed
        val index = speeds.indexOfFirst { abs(it - current) < 0.01f }.let { if (it < 0) 1 else it }
        val next = speeds[(index + 1) % speeds.size]
        _uiState.update { it.copy(speed = next) }
        exoPlayer?.setPlaybackSpeed(next)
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

    private fun releasePlayer() {
        exoPlayer?.let { runCatching { it.release() } }
        exoPlayer = null
        _playerState.value = null
    }

    override fun onCleared() {
        val state = _uiState.value
        val request = state.request
        if (request != null) {
            val episode = request.episodes.getOrNull(state.episodeIndex)
            val p = exoPlayer
            val pos = p?.currentPosition?.takeIf { it > 0 } ?: state.positionMs
            val dur = p?.duration?.let { if (it != C.TIME_UNSET && it > 0) it else null } ?: state.durationMs
            if (episode != null && (pos > 0 || dur > 0)) {
                val progress = buildProgress(request, episode, pos, dur)
                container.applicationScope.launch { store.saveProgress(progress) }
            }
        }
        releasePlayer()
        super.onCleared()
    }
}

/**
 * 播放页（全屏 Media3）：
 * 控件 3.2 秒自动隐藏，点屏幕唤出/隐藏，拖动进度条 seek，右上角倍速，底部上一集/下一集
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(onBack: () -> Unit) {
    val vm: VideoPlayerViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val player by vm.playerState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var controlsVisible by remember { mutableStateOf(true) }
    var tick by remember { mutableIntStateOf(0) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var dragPreviewText by remember { mutableStateOf("") }
    val wake: () -> Unit = {
        controlsVisible = true
        tick++
    }

    // 进入播放页：隐藏系统栏 + 保持常亮；退出恢复
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // 播放中控件自动隐藏；任何交互（tick）重置计时
    LaunchedEffect(controlsVisible, state.isPlaying, tick, dragFraction) {
        if (controlsVisible && state.isPlaying && dragFraction == null) {
            delay(3200)
            controlsVisible = false
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (player != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                },
                update = { view -> view.player = player },
                onRelease = { view -> view.player = null },
                modifier = Modifier.fillMaxSize(),
            )
        }

        // 点屏幕：隐藏 / 唤出控件
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    if (controlsVisible) controlsVisible = false else wake()
                },
        )

        val request = state.request
        when {
            request == null -> BoxScopeCenterHint("没有可播放的内容")
            state.error != null -> BoxScopeCenterHint(state.error ?: "播放失败", actionText = "重试", onAction = vm::retry)
            state.sourceResolved && player == null -> BoxScopeCenterHint("暂未接入影视源")
            state.isBuffering -> CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp,
                modifier = Modifier.align(Alignment.Center).size(34.dp),
            )
        }

        AnimatedVisibility(
            visible = controlsVisible && request != null,
            enter = fadeIn(tween(160)),
            exit = fadeOut(tween(200)),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.62f),
                            0.26f to Color.Transparent,
                            0.64f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.78f),
                        ),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { wake() },
            ) {
                // 顶栏：返回 + 标题 + 倍速
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(40.dp).scaleClickable {
                            vm.saveProgress()
                            onBack()
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        SfIcon(systemName = "chevron.backward", contentDescription = "返回", tint = Color.White, size = 22.dp)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = request?.title.orEmpty(),
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val episode = vm.currentEpisode()
                        val sub = if (request?.mediaType == MediaType.Tv && episode != null) {
                            episodeCode(episode.seasonNumber, episode.episodeNumber) + " · " + episode.name
                        } else {
                            ""
                        }
                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    val speedLabel = String.format(Locale.US, "%.2fx", state.speed).let { raw ->
                        raw.trimEnd('0').trimEnd('.') + "x"
                    }
                    Text(
                        text = speedLabel,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .scaleClickable {
                                vm.cycleSpeed()
                                wake()
                            }
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.18f))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                // 中央播放 / 暂停
                if (player != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(72.dp)
                            .scaleClickable {
                                vm.togglePlay()
                                wake()
                            }
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        SfIcon(
                            systemName = if (state.isPlaying) "pause.fill" else "play.fill",
                            contentDescription = if (state.isPlaying) "暂停" else "播放",
                            tint = Color.White,
                            size = 30.dp,
                        )
                    }
                }

                // 底部：可拖动进度条 + 时间 + 上一集 / 下一集
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    val duration = state.durationMs.coerceAtLeast(1L)
                    val fraction = dragFraction ?: (state.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    PlayerProgressBar(
                        fraction = fraction,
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
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (dragFraction != null) dragPreviewText else formatClock(state.positionMs),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = formatClock(state.durationMs),
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val hasPrev = vm.hasPrevEpisode()
                        val hasNext = vm.hasNextEpisode()
                        Row(
                            modifier = Modifier
                                .scaleClickable(enabled = hasPrev) {
                                    vm.playPrev()
                                    wake()
                                }
                                .alpha(if (hasPrev) 1f else 0.35f)
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SfIcon(systemName = "backward.end.fill", contentDescription = "上一集", tint = Color.White, size = 16.dp)
                            Spacer(Modifier.width(5.dp))
                            Text("上一集", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.weight(1f))
                        Row(
                            modifier = Modifier
                                .scaleClickable(enabled = hasNext) {
                                    vm.playNext()
                                    wake()
                                }
                                .alpha(if (hasNext) 1f else 0.35f)
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("下一集", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Spacer(Modifier.width(5.dp))
                            SfIcon(systemName = "forward.end.fill", contentDescription = "下一集", tint = Color.White, size = 16.dp)
                        }
                    }
                }
            }
        }
    }
}

/** 可拖动进度条：按下滑动即预览，松手提交 seek（无需依赖 Material Slider 的样式） */
@Composable
private fun PlayerProgressBar(
    fraction: Float,
    enabled: Boolean,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnDragEnd by rememberUpdatedState(onDragEnd)
    Box(
        modifier = Modifier
            .fillMaxWidth()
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
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.28f)),
        ) {
            val safe = fraction.coerceIn(0f, 1f)
            if (safe > 0f) {
                Box(Modifier.fillMaxWidth(safe).fillMaxHeight().background(Color.White))
            }
        }
    }
}

@Composable
private fun BoxScopeCenterHint(
    text: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    // 借助全局 Box 对齐：外层调用处在 BoxScope 中不可直接拿到，所以用全屏 Box 包一层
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

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}