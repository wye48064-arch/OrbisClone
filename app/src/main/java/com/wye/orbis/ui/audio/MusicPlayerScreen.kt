package com.wye.orbis.ui.audio

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.shadow
import kotlin.math.abs
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.audio.LyricLine
import com.wye.orbis.data.audio.MusicTrack
import com.wye.orbis.data.audio.ParsedLyrics
import com.wye.orbis.ui.components.GlassMenuEntry
import com.wye.orbis.ui.components.GlassPopupMenu
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 全屏播放页（视觉对照 Coda / Apple Music，结构参考 MeiloX Player.kt / LyricScreen.kt）：
 * - 封面取色 mesh 流动背景，切歌 600ms 交叉淡入；
 * - 大封面暂停缩 0.92；左歌名歌手，右爱心 / ···；6dp 粗进度条无圆点；音质徽章；
 * - shuffle / 上一首 / 播放 / 下一首 / repeat，音量条；底部歌词 + 队列入口；下滑关闭；
 * - 歌词模式：左上小封面，大字逐字高亮、译文在下，点行跳转，手动滚动暂停跟随 3 秒，控制区 3 秒淡出。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicPlayerScreen(onDismiss: () -> Unit, onCollection: (String, String) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val playback = remember { app.container.musicPlayback }
    val queueManager = playback.queueManager
    val repository = remember { app.container.musicRepository }
    val libraryStore = remember { app.container.musicLibraryStore }
    val scope = rememberCoroutineScope()

    val track by queueManager.currentTrack.collectAsStateWithLifecycle()
    val isPlaying by queueManager.isPlaying.collectAsStateWithLifecycle()
    val isLoading by queueManager.isLoading.collectAsStateWithLifecycle()
    val error by queueManager.error.collectAsStateWithLifecycle()
    val repeatMode by queueManager.repeatMode.collectAsStateWithLifecycle()
    val shuffle by queueManager.shuffleEnabled.collectAsStateWithLifecycle()
    val queue by queueManager.queue.collectAsStateWithLifecycle()
    val currentIndex by queueManager.currentIndex.collectAsStateWithLifecycle()
    val likedTracks by libraryStore.likedTracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val liked = likedTracks.any { it.id == track?.id }

    val sources by app.container.musicSourceStore.sources.collectAsStateWithLifecycle(initialValue = emptyList())
    val minutes by playback.sleepMinutes.collectAsStateWithLifecycle()
    val preferences = remember { context.getSharedPreferences("orbis_lyrics", 0) }
    val songId = track?.id.orEmpty()
    var offset by remember(songId) { mutableLongStateOf(preferences.getLong("offset:$songId", 0L)) }
    var lyricSource by remember(songId) { mutableStateOf(preferences.getString("source:$songId", null)) }
    val enabled = sources.filter { it.enabled }
    val selectedSource = lyricSource?.takeIf { id -> enabled.any { it.id == id } }
    var options by remember { mutableStateOf<String?>(null) }
    var lyricsMode by remember { mutableStateOf(false) }
    var queueOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteraction by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }

    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var volume by remember { mutableFloatStateOf(playback.player.volume) }

    var lyrics by remember(track?.id) { mutableStateOf<ParsedLyrics?>(null) }

    val lyricsScroll = rememberLazyListState()
    val latestDismiss by rememberUpdatedState(onDismiss)
    var offsetFraction by remember { mutableFloatStateOf(1f) }
    var inMotion by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var closing by remember { mutableStateOf(false) }
    var height by remember { mutableFloatStateOf(1f) }
    val threshold = with(LocalDensity.current) { 94.dp.toPx() }

    fun settle(close: Boolean) {
        if (closing) return
        closing = close
        inMotion?.cancel()
        inMotion = scope.launch {
            animate(offsetFraction, if (close) 1f else 0f, animationSpec =
                if (close) tween(230) else spring(dampingRatio = .93f, stiffness = 410f)
            ) { value, _ -> offsetFraction = value.coerceIn(0f, 1f) }
            if (close) latestDismiss()
        }
    }
    LaunchedEffect(Unit) { settle(false) }

    fun wake() {
        lastInteraction = SystemClock.uptimeMillis()
        controlsVisible = true
    }

    BackHandler { if (lyricsMode) lyricsMode = false else settle(true) }

    // 队列被清空或进程重建后没有当前歌曲时自动退回，不留在空播放页
    LaunchedEffect(track == null) {
        if (track == null && !closing) latestDismiss()
    }

    // 进度轮询：拖动进度条时暂停外部位置覆盖
    LaunchedEffect(track?.id, isPlaying, lyricsMode) {
        while (isActive) {
            val p = playback.player
            if (!isSeeking) positionMs = p.currentPosition.coerceAtLeast(0L)
            val playerDuration = p.duration
            val fallback = track?.durationMs ?: 0L
            durationMs = when {
                playerDuration > 0L -> playerDuration
                fallback > 0L -> fallback
                else -> 0L
            }
            delay(if (!isPlaying) 400 else if (lyricsMode) 100 else 240)
        }
    }

    // 歌词加载（占位歌曲用示例歌词，真实歌曲只从导入音源拉取）
    LaunchedEffect(songId, selectedSource, sources) {
        val current = track
        lyrics = null
        val result = if (current == null) ParsedLyrics(emptyList()) else runCatching { repository.lyricsFrom(current, selectedSource) }.getOrDefault(ParsedLyrics(emptyList()))
        if (isActive) lyrics = result
    }

    // 歌词模式：控制区 3 秒无操作淡出
    LaunchedEffect(lyricsMode, isPlaying, controlsVisible, lastInteraction, queueOpen, moreOpen, options) {
        if (lyricsMode && isPlaying && controlsVisible && !queueOpen && !moreOpen && options == null) {
            val remaining = 3000L - (SystemClock.uptimeMillis() - lastInteraction)
            if (remaining > 0) delay(remaining)
            if (SystemClock.uptimeMillis() - lastInteraction >= 2950L) {
                controlsVisible = false
            }
        }
    }

    // The gesture surface stays put. Artwork, gradient and controls share one moving layer.
    val scrollableLyrics = lyricsMode && !lyrics?.lines.isNullOrEmpty()
    Box(Modifier.fillMaxSize().onSizeChanged { height = it.height.coerceAtLeast(1).toFloat() }
        .pointerInput(lyricsMode, scrollableLyrics) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val header = down.position.y < 155.dp.toPx()
                val short = size.height < 560.dp.toPx()
                val slop = viewConfiguration.touchSlop
                var dragging = false
                var last = down.position.y
                try {
                    while (!closing) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val point = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!point.pressed || event.changes.size != 1) break
                        val dy = point.position.y - down.position.y
                        val dx = point.position.x - down.position.x
                        if (!dragging) {
                            if (abs(dx) > slop && abs(dx) >= abs(dy)) break
                            if (dy < -slop) break
                            if (dy < slop) continue
                            // Let text scroll until its upper edge. The grabber and header always work.
                            if (!header && (short || (scrollableLyrics && lyricsScroll.canScrollBackward))) break
                            inMotion?.cancel()
                            dragging = true
                            last += slop
                        }
                        point.consume()
                        offsetFraction = (offsetFraction + (point.position.y - last) / height).coerceIn(0f, 1f)
                        last = point.position.y
                    }
                } finally {
                    if (dragging) settle(offsetFraction * height >= threshold)
                }
            }
        }) {
    Box(Modifier.fillMaxSize().graphicsLayer { translationY = height * offsetFraction }
        .background(PureBlack)) {
        val current = track
        if (current == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("暂无播放歌曲", color = LabelPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(LabelPrimary.copy(alpha = 0.10f))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    ) { Text("返回", color = LabelPrimary, fontSize = 14.sp) }
                }
            }
        } else {
            GlasmioBackdropHost(
                modifier = Modifier.fillMaxSize(),
                sampledContent = {
                    Box(Modifier.fillMaxSize().background(PureBlack)) {
                        PlayerMeshBackground(
                            coverUrl = current.coverUrl,
                            seed = seedFor(current.id),
                            isPlaying = isPlaying,
                            modifier = Modifier.fillMaxSize(),
                        )
                        // 轻遮罩：保留流动背景纹理与色相，只压一点点亮度保证白字可读
                        Box(Modifier.fillMaxSize().background(PureBlack.copy(alpha = 0.14f)))
                    }
                },
                overlayContent = {
                Box(Modifier.fillMaxSize().pointerInput(lyricsMode) {
                    detectTapGestures(onTap = { wake() })
                }) {
                PlayerMainContent(
                    lyricsMode = lyricsMode,
                    lyricsScroll = lyricsScroll,
                    lyrics = lyrics,
                    offsetMs = offset,
                    showControls = controlsVisible || !isPlaying,
                    wake = ::wake,
                    seekLine = { time -> wake(); queueManager.seekTo(time); positionMs = time },
                    track = current,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    error = error,
                    liked = liked,
                    moreOpen = moreOpen,
                    onMoreOpenChange = { moreOpen = it },
                    positionMs = positionMs,
                    durationMs = durationMs,
                    dragFraction = dragFraction,
                    volume = volume,
                    shuffle = shuffle,
                    repeatMode = repeatMode,
                    onDismiss = { settle(true) },
                    onEnqueue = {
                        wake()
                        val added = queueManager.enqueue(current)
                        android.widget.Toast.makeText(context,
                            if (added) "已加入队列末尾" else "已在待播队列中",
                            android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onTimer = { wake(); options = "timer" },
                    timerActive = minutes > 0,
                    onToggleLike = { scope.launch { libraryStore.toggleLike(current) } },
                    onSeekStart = {
                        isSeeking = true
                        dragFraction = if (durationMs > 0) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    },
                    onSeek = { f ->
                        dragFraction = f
                        wake()
                    },
                    onSeekEnd = {
                        val f = dragFraction
                        if (f != null && durationMs > 0L) {
                            queueManager.seekTo((f * durationMs).toLong())
                            positionMs = (f * durationMs).toLong()
                        }
                        dragFraction = null
                        isSeeking = false
                        wake()
                    },
                    onTogglePlay = { wake(); queueManager.togglePlayPause() },
                    onPrevious = { wake(); queueManager.playPrevious() },
                    onNext = { wake(); queueManager.playNext() },
                    onToggleShuffle = { wake(); queueManager.toggleShuffle() },
                    onCycleRepeat = { wake(); queueManager.cycleRepeatMode() },
                    onVolume = { v ->
                        volume = v
                        queueManager.setVolume(v)
                        wake()
                    },
                    onOpenLyrics = { wake(); lyricsMode = !lyricsMode },
                    onOpenQueue = { wake(); queueOpen = true },
                    extraEntries = listOf(
                        GlassMenuEntry("歌词来源与时间校准") { moreOpen = false; options = "lyrics" },
                        GlassMenuEntry(if (minutes > 0) "睡眠定时 · 剩余 $minutes 分钟" else "睡眠定时") {
                            moreOpen = false
                            options = "timer"
                        },
                        GlassMenuEntry("查看专辑", enabled = current.album.isNotBlank()) {
                            moreOpen = false
                            onCollection("album", current.album)
                        },
                        GlassMenuEntry("查看艺人", enabled = current.artist.isNotBlank()) {
                            moreOpen = false
                            onCollection("artist", current.artist)
                        },
                    ),
                    onRetry = { wake(); queueManager.togglePlayPause() },
                )
        }
                },
            )
        }

        if (options != null) {
            val timer = options == "timer"
            ModalBottomSheet(
                onDismissRequest = { options = null },
                containerColor = com.wye.orbis.ui.theme.SurfaceElevated,
                contentColor = LabelPrimary,
            ) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (timer) "睡眠定时" else "歌词来源与时间校准", Modifier.weight(1f),
                            fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        PlainAudioIcon("xmark", "关闭", { options = null }, iconSize = 16.dp)
                    }
                        if (timer) {
                            if (minutes > 0) Text("剩余 $minutes 分钟", color = SystemBlue)
                            listOf(15, 30, 45, 60, 0).forEach { n ->
                                Text(if (n == 0) "关闭定时" else "$n 分钟后暂停",
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        playback.setSleepTimer(n)
                                        options = null
                                    }.padding(vertical = 13.dp))
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween) {
                                listOf(-250L, 0L, 250L).forEach { step ->
                                    Text(when (step) { 0L -> "重置"; -250L -> "提前"; else -> "延后" },
                                        color = SystemBlue, modifier = Modifier.clickable {
                                            offset = if (step == 0L) 0L else (offset + step).coerceIn(-10000L, 10000L)
                                            preferences.edit().putLong("offset:$songId", offset).apply()
                                        }.padding(12.dp))
                                }
                            }
                            Text("歌词偏移  $offset ms", fontSize = 13.sp)
                            Spacer(Modifier.height(14.dp))
                            val choices = listOf(null to "跟随歌曲音源") + enabled.map { it.id to it.name }
                            choices.forEach { (id, name) ->
                                Text(name, color = if (id == selectedSource) SystemBlue else LabelPrimary,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        lyricSource = id
                                        preferences.edit().putString("source:$songId", id).apply()
                                    }.padding(vertical = 12.dp))
                            }
                            if (lyrics?.isEmpty == true) Text("该来源未找到匹配歌词", fontSize = 12.sp)
                        }
                }
            }
        }
        if (queueOpen && track != null) {
            PlayerQueueSheet(
                queue = queue,
                currentIndex = currentIndex,
                onDismiss = { queueOpen = false },
                onJump = { index ->
                    queueManager.jumpTo(index)
                    queueOpen = false
                },
                onRemove = { index -> queueManager.removeAt(index) },
                onClear = {
                    queueManager.clear()
                    queueOpen = false
                },
            )
        }
    }
    }
}

/* ------------------------------ 主播放页布局 ------------------------------ */

@Composable
private fun PlayerMainContent(
    lyricsScroll: LazyListState,
    onEnqueue: () -> Unit,
    onTimer: () -> Unit,
    timerActive: Boolean,
    lyricsMode: Boolean,
    lyrics: ParsedLyrics?,
    offsetMs: Long,
    showControls: Boolean,
    wake: () -> Unit,
    seekLine: (Long) -> Unit,
    track: MusicTrack,
    isPlaying: Boolean,
    isLoading: Boolean,
    error: String?,
    liked: Boolean,
    moreOpen: Boolean,
    onMoreOpenChange: (Boolean) -> Unit,
    positionMs: Long,
    durationMs: Long,
    dragFraction: Float?,
    volume: Float,
    shuffle: Boolean,
    repeatMode: Int,
    onDismiss: () -> Unit,
    onToggleLike: () -> Unit,
    onSeekStart: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekEnd: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onVolume: (Float) -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenQueue: () -> Unit,
    extraEntries: List<GlassMenuEntry>,
    onRetry: () -> Unit,
) {
    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "player-cover-scale",
    )
    val progress = dragFraction ?: if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val shownPosition = if (dragFraction != null) (dragFraction * durationMs).toLong() else positionMs
    val height = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    val short = height < 560
    val controlsAlpha by animateFloatAsState(if (!lyricsMode || showControls) 1f else 0f, tween(280), label = "controls")
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
        .then(if (short) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
        Box(Modifier.fillMaxWidth().height(36.dp).clickable(
            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
            indication = null, onClickLabel = "收起播放页", onClick = onDismiss),
            contentAlignment = Alignment.Center) {
            Box(Modifier.size(58.dp, 5.dp).background(Color.White.copy(.52f), CircleShape))
        }
        var direction by remember { mutableFloatStateOf(1f) }
        AnimatedContent(
            targetState = lyricsMode,
            modifier = Modifier.fillMaxWidth().then(if (short) Modifier else Modifier.weight(1f)),
            transitionSpec = {
                val shift = if (targetState) 1 else -1
                (slideInVertically(tween(410)) { shift * it / 6 } + fadeIn(tween(270, 75)) +
                    scaleIn(tween(380), initialScale = .93f)) togetherWith
                    (slideOutVertically(tween(290)) { -shift * it / 7 } + fadeOut(tween(180)) +
                        scaleOut(tween(280), targetScale = .86f))
            }, label = "cover to lyrics"
        ) { showingLyrics ->
            Column(if (short) Modifier.fillMaxWidth() else Modifier.fillMaxSize()) {
                if (!showingLyrics) {
                    BoxWithConstraints(Modifier.fillMaxWidth()
                        .then(if (short) Modifier.height(220.dp) else Modifier.weight(1f))
                        .padding(horizontal = 24.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                        val side = minOf(maxWidth, maxHeight, 495.dp)
                        var drag by remember(track.id) { mutableFloatStateOf(0f) }
                        val animatedDrag by animateFloatAsState(drag, spring(stiffness = 840f), label = "artwork drag")
                        val next by androidx.compose.runtime.rememberUpdatedState(onNext)
                        val previous by androidx.compose.runtime.rememberUpdatedState(onPrevious)
                        Box(Modifier.size(side).graphicsLayer {
                            scaleX = coverScale
                            scaleY = coverScale
                            translationX = animatedDrag * .66f
                            rotationZ = animatedDrag / size.width.coerceAtLeast(1f) * 6f
                        }.shadow(if (isPlaying) 24.dp else 12.dp, RoundedCornerShape(17.dp))
                            .clip(RoundedCornerShape(17.dp))
                            .pointerInput(track.id) {
                                detectHorizontalDragGestures(
                                    onDragStart = { drag = 0f },
                                    onDragCancel = { drag = 0f },
                                    onDragEnd = {
                                        if (abs(drag) > size.width * .30f) {
                                            direction = if (drag < 0f) 1f else -1f
                                            if (drag < 0f) next() else previous()
                                        }
                                        drag = 0f
                                    },
                                ) { change, dx -> change.consume(); drag += dx }
                            }.clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null, onClickLabel = "查看歌词", onClick = onOpenLyrics)) {
                            AnimatedContent(track, transitionSpec = {
                                (slideInHorizontally(tween(370)) { (direction * it).toInt() } + fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(370)) { (-direction * it).toInt() } + fadeOut(tween(270)))
                            }, label = "playing artwork") { song ->
                                AudioCover(song.coverUrl, seedFor(song.id), Modifier.fillMaxSize(), 17.dp)
                            }
                        }
                    }
                }
                // 左歌名歌手，右爱心 / ···
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showingLyrics) {
                        AudioCover(track.coverUrl, seedFor(track.id), Modifier.size(64.dp).audioScaleClickable(onClick = onOpenLyrics), 9.dp)
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            color = LabelPrimary,
                            fontSize = if (showingLyrics) 18.sp else 23.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.artist,
                            color = Color.White.copy(.76f),
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                    if (!showingLyrics) {
                        PlainAudioIcon("text.badge.plus", "加入待播队列", onEnqueue, iconSize = 20.dp)
                    }
                    PlainAudioIcon(
                        systemName = if (liked) "heart.fill" else "heart",
                        contentDescription = if (liked) "取消收藏" else "收藏",
                        onClick = onToggleLike,
                        tint = if (liked) SystemBlue else LabelPrimary,
                        iconSize = 20.dp,
                    )
                    Box {
                        PlainAudioIcon(
                            systemName = "ellipsis",
                            contentDescription = "更多",
                            onClick = { onMoreOpenChange(true) },
                            tint = LabelPrimary,
                            iconSize = 20.dp,
                        )
                        GlassPopupMenu(
                            expanded = moreOpen,
                            onDismissRequest = { onMoreOpenChange(false) },
                            entries = listOf(
                                GlassMenuEntry("歌词") { onMoreOpenChange(false); onOpenLyrics() },
                                GlassMenuEntry("播放队列") { onMoreOpenChange(false); onOpenQueue() },
                            ) + extraEntries,
                        )
                    }
                }

                if (error != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp)
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(LabelPrimary.copy(alpha = 0.12f))
                            .clickable(onClick = onRetry)
                            .padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = error,
                            color = LabelPrimary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("重试", color = SystemBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (showingLyrics) {
                    LyricPane(lyrics, offsetMs, positionMs, seekLine, lyricsScroll,
                        Modifier.fillMaxWidth().then(if (short) Modifier.height(250.dp) else Modifier.weight(1f)))
                }
            }
        }
        Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().graphicsLayer { alpha = controlsAlpha }.padding(top = 16.dp)) {
        // 粗进度条 6dp，无圆点
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            AudioProgressBar(
                fraction = progress,
                modifier = Modifier.fillMaxWidth(),
                height = 6.dp,
                trackColor = LabelPrimary.copy(alpha = 0.26f),
                fillColor = LabelPrimary,
                onSeekStart = onSeekStart,
                onSeek = onSeek,
                onSeekEnd = onSeekEnd,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(formatMillisClock(shownPosition), color = LabelPrimary.copy(alpha = 0.68f), fontSize = 11.sp)
                val quality = when (val value = track.quality.trim().uppercase()) {
                    "HIRES", "HI-RES" -> "Hi-Res"
                    "LOSSLESS" -> "无损"
                    "HQ" -> "高品质"
                    else -> value.take(8)
                }
                if (quality.isNotBlank()) Text(quality, fontSize = 10.sp, lineHeight = 14.sp,
                    color = Color.White.copy(.86f), fontWeight = FontWeight.Medium,
                    modifier = Modifier.border(.8.dp, Color.White.copy(.32f), RoundedCornerShape(5.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp))
                Text("−" + formatMillisClock((durationMs - shownPosition).coerceAtLeast(0L)), color = LabelPrimary.copy(alpha = 0.68f), fontSize = 11.sp)
            }
        }

        // 播放控制排
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            ControlIcon(
                systemName = "shuffle",
                contentDescription = if (shuffle) "关闭随机播放" else "随机播放",
                tint = if (shuffle) SystemBlue else LabelPrimary,
                size = 20.dp,
                onClick = onToggleShuffle,
            )
            ControlIcon(
                systemName = "backward.end.fill",
                contentDescription = "上一首",
                tint = LabelPrimary,
                size = 29.dp,
                onClick = { direction = -1f; onPrevious() },
            )
            PlainAudioSlot(
                onClick = onTogglePlay,
                buttonSize = 62.dp,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = LabelPrimary, strokeWidth = 2.5.dp)
                } else {
                    SfIcon(
                        systemName = if (isPlaying) "pause.fill" else "play.fill",
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = LabelPrimary,
                        size = 37.dp,
                    )
                }
            }
            ControlIcon(
                systemName = "forward.end.fill",
                contentDescription = "下一首",
                tint = LabelPrimary,
                size = 29.dp,
                onClick = { direction = 1f; onNext() },
            )
            RepeatControl(
                repeatOne = repeatMode == androidx.media3.common.Player.REPEAT_MODE_ONE,
                active = repeatMode != androidx.media3.common.Player.REPEAT_MODE_OFF,
                onClick = onCycleRepeat,
            )
        }

        // 音量条
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 25.dp).padding(top = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SfIcon(systemName = "speaker.fill", contentDescription = "音量", tint = LabelPrimary.copy(alpha = 0.65f), size = 12.dp)
            Spacer(Modifier.width(9.dp))
            AudioProgressBar(
                fraction = volume,
                modifier = Modifier.weight(1f),
                height = 4.dp,
                trackColor = LabelPrimary.copy(alpha = 0.22f),
                fillColor = LabelPrimary.copy(alpha = 0.86f),
                onSeek = onVolume,
            )
            Spacer(Modifier.width(9.dp))
            SfIcon(systemName = "speaker.wave.3.fill", contentDescription = null, tint = LabelPrimary.copy(alpha = 0.65f), size = 15.dp)
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 14.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val context = LocalContext.current
            Row(Modifier.weight(1f).height(44.dp).audioScaleClickable {
                runCatching { context.startActivity(android.content.Intent(android.provider.Settings.Panel.ACTION_VOLUME)) }
            }, verticalAlignment = Alignment.CenterVertically) {
                SfIcon("iphone", "音量与输出", tint = LabelPrimary.copy(.86f), size = 19.dp)
                Spacer(Modifier.width(7.dp))
                Text("本机", color = LabelPrimary.copy(.86f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            ControlIcon("timer", "睡眠定时", if (timerActive) SystemBlue else LabelPrimary, 20.dp, onTimer)
            ControlIcon("list.bullet", "播放队列", LabelPrimary, 20.dp, onOpenQueue)
            ControlIcon(if (lyricsMode) "square.stack" else "bubble.left",
                if (lyricsMode) "显示封面" else "显示歌词", if (lyricsMode) SystemBlue else LabelPrimary, 21.dp, onOpenLyrics)
        }
        }
        if (lyricsMode && !showControls) Box(Modifier.matchParentSize().audioScaleClickable(onClick = wake))
        }
    }
}

@Composable
private fun ControlIcon(
    systemName: String,
    contentDescription: String,
    tint: Color,
    size: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
) {
    PlainAudioIcon(
        systemName = systemName,
        contentDescription = contentDescription,
        onClick = onClick,
        tint = tint,
        iconSize = size,
    )
}

/** 循环模式按钮：repeat 图标 + 单曲循环时右下角小 "1" 角标（避免依赖 repeat.1 图标是否存在） */
@Composable
private fun RepeatControl(
    repeatOne: Boolean,
    active: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (active) SystemBlue else LabelPrimary
    Box(contentAlignment = Alignment.Center) {
        PlainAudioIcon(
            systemName = "repeat",
            contentDescription = "循环模式",
            onClick = onClick,
            tint = tint,
            iconSize = 20.dp,
        )
        if (repeatOne) {
            Text(
                text = "1",
                color = tint,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 10.dp),
            )
        }
    }
}

/* ------------------------------ 歌词模式 ------------------------------ */

@Composable
private fun LyricPane(
    lyrics: ParsedLyrics?,
    offsetMs: Long,
    positionMs: Long,
    onSeekTo: (Long) -> Unit,
    listState: LazyListState,
    modifier: Modifier,
) {
    val lines = lyrics?.lines.orEmpty()
    val lyricPosition = positionMs - offsetMs
    val currentIndex = remember(lines, lyricPosition) {
        if (lines.isEmpty()) -1 else lines.indexOfLast { it.startMs <= lyricPosition + 120L }.coerceAtLeast(0)
    }
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var followPausedUntil by remember { mutableLongStateOf(0L) }

    // 用户手动拖动时暂停自动跟随 3 秒（程序化滚动不会触发 interactionSource 拖动）
    LaunchedEffect(isDragged) {
        if (isDragged) followPausedUntil = SystemClock.uptimeMillis() + 3000L
    }
    // 当前行变化 / 暂停结束后，自动滚动回当前行
    LaunchedEffect(currentIndex, followPausedUntil, lines.size) {
        if (lines.isNotEmpty() && currentIndex in lines.indices) {
            val wait = followPausedUntil - SystemClock.uptimeMillis()
            if (wait > 0) delay(wait)
            if (SystemClock.uptimeMillis() >= followPausedUntil) {
                runCatching { listState.animateScrollToItem(currentIndex.coerceAtLeast(0)) }
            }
        }
    }
    LaunchedEffect(Unit) {
        if (lines.isNotEmpty() && currentIndex in lines.indices) {
            runCatching { listState.scrollToItem(currentIndex) }
        }
    }

        // 歌词列表
        Box(modifier.padding(top = 8.dp)) {
            when {
                lyrics == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = LabelPrimary, strokeWidth = 2.5.dp)
                }
                lines.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无歌词", color = LabelPrimary.copy(alpha = 0.6f), fontSize = 15.sp)
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * .14f).dp,
                        bottom = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * .42f).dp,
                    ),
                ) {
                    itemsIndexed(lines, key = { index, line -> "$index-${line.startMs}" }) { index, line ->
                        KaraokeLyricLine(
                            line = line,
                            positionMs = if (index == currentIndex) lyricPosition else 0L,
                            active = index == currentIndex,
                            onClick = {
                                followPausedUntil = 0L
                                onSeekTo((line.startMs + offsetMs).coerceAtLeast(0L))
                            },
                        )
                    }
                }
            }
        }
}

/**
 * 逐字歌词行：非当前行半透明白字；当前行底层保留暗字，上层白字按音节时间进度裁切显示，
 * 未逐字时按整行时间线性推进；译文位于歌词下方。
 */
@Composable
private fun KaraokeLyricLine(
    line: LyricLine,
    positionMs: Long,
    active: Boolean,
    onClick: () -> Unit,
) {
    val baseStyle = androidx.compose.ui.text.TextStyle(
        fontSize = if (active) 23.sp else 18.sp,
        lineHeight = if (active) 31.sp else 25.sp,
        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        letterSpacing = 0.2.sp,
    )
    val reveal = remember(line, positionMs, active) {
        if (!active) 0f else revealFraction(line, positionMs)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .audioScaleClickable(onClick = onClick)
            .padding(vertical = 9.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            Text(
                text = line.text,
                style = baseStyle.copy(color = LabelPrimary.copy(alpha = if (active) 0.34f else 0.38f)),
                modifier = Modifier.fillMaxWidth(),
            )
            if (active && reveal > 0f) {
                Text(
                    text = line.text,
                    style = baseStyle.copy(color = LabelPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithContent {
                            clipRect(right = size.width * reveal.coerceIn(0f, 1f)) {
                                this@drawWithContent.drawContent()
                            }
                        },
                )
            }
        }
        if (!line.translation.isNullOrBlank()) {
            Text(
                text = line.translation,
                color = LabelPrimary.copy(alpha = if (active) 0.78f else 0.40f),
                fontSize = if (active) 14.sp else 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** 计算逐字/按行进度 0..1：有音节时间戳时按音节权重累计，否则按行起止时间线性 */
private fun revealFraction(line: LyricLine, positionMs: Long): Float {
    if (line.syllables.isNotEmpty()) {
        val totalWeight = line.syllables.sumOf { it.text.length.coerceAtLeast(1) }.coerceAtLeast(1)
        var acc = 0f
        for (syllable in line.syllables) {
            val weight = syllable.text.length.coerceAtLeast(1).toFloat()
            if (positionMs >= syllable.endMs) {
                acc += weight
            } else if (positionMs > syllable.startMs) {
                val p = ((positionMs - syllable.startMs).toFloat() / (syllable.endMs - syllable.startMs).coerceAtLeast(1L)).coerceIn(0f, 1f)
                acc += weight * p
                break
            } else {
                break
            }
        }
        return (acc / totalWeight).coerceIn(0f, 1f)
    }
    val span = (line.endMs - line.startMs).coerceAtLeast(1L)
    return ((positionMs - line.startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
}

/* ------------------------------ 队列面板 ------------------------------ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerQueueSheet(
    queue: List<MusicTrack>,
    currentIndex: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated.copy(alpha = 0.93f),
        dragHandle = {
            Box(
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(LabelPrimary.copy(alpha = 0.3f)),
            )
        },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("播放队列", color = LabelPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Text("${queue.size} 首", color = LabelSecondary, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                if (queue.isNotEmpty()) {
                    Text(
                        text = "清空",
                        color = SystemBlue,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClear).padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (queue.isEmpty()) {
                Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                    Text("播放队列是空的", color = LabelSecondary, fontSize = 14.sp)
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
                    itemsIndexed(queue, key = { index, item -> "${item.id}-$index" }) { index, item ->
                        val isCurrent = index == currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onJump(index) }
                                .padding(vertical = 7.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
                                if (isCurrent) {
                                    SfIcon(systemName = "waveform", contentDescription = null, tint = SystemBlue, size = 15.dp)
                                } else {
                                    Text("${index + 1}", color = LabelSecondary, fontSize = 13.sp)
                                }
                            }
                            AudioCover(
                                coverUrl = item.coverUrl,
                                seed = seedFor(item.id),
                                modifier = Modifier.size(42.dp),
                                cornerRadius = 8.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    color = if (isCurrent) SystemBlue else LabelPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.artist,
                                    color = LabelSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Box(
                                modifier = Modifier.size(34.dp).clip(CircleShape).clickable { onRemove(index) },
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon(systemName = "xmark.circle.fill", contentDescription = "移出队列", tint = LabelSecondary, size = 16.dp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
