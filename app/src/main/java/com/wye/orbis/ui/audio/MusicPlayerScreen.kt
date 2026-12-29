package com.wye.orbis.ui.audio

import android.os.SystemClock
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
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
@Composable
fun MusicPlayerScreen(onDismiss: () -> Unit) {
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

    var dragOffset by remember { mutableFloatStateOf(0f) }
    val dismissThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }

    fun wake() {
        lastInteraction = SystemClock.uptimeMillis()
        controlsVisible = true
    }

    BackHandler(onBack = onDismiss)

    // 队列被清空或进程重建后没有当前歌曲时自动退回，不留在空播放页
    LaunchedEffect(track == null) {
        if (track == null) onDismiss()
    }

    // 进度轮询：拖动进度条时暂停外部位置覆盖
    LaunchedEffect(track?.id) {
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
            delay(150)
        }
    }

    // 歌词加载（占位歌曲用示例歌词，真实歌曲只从导入音源拉取）
    LaunchedEffect(track?.id) {
        val current = track
        lyrics = if (current == null) ParsedLyrics(emptyList()) else runCatching { repository.lyrics.load(current) }.getOrDefault(ParsedLyrics(emptyList()))
    }

    // 歌词模式：控制区 3 秒无操作淡出
    LaunchedEffect(lyricsMode, controlsVisible, lastInteraction) {
        if (lyricsMode && controlsVisible) {
            val remaining = 3000L - (SystemClock.uptimeMillis() - lastInteraction)
            if (remaining > 0) delay(remaining)
            if (SystemClock.uptimeMillis() - lastInteraction >= 2950L) {
                controlsVisible = false
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack),
    ) {
        val current = track
        if (current == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("暂无播放歌曲", color = LabelPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.10f))
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                    ) { Text("返回", color = LabelPrimary, fontSize = 14.sp) }
                }
            }
            return@Box
        }

        PlayerMeshBackground(
            coverUrl = current.coverUrl,
            seed = seedFor(current.id),
            isPlaying = isPlaying,
            modifier = Modifier.fillMaxSize(),
        )
        // 轻遮罩：保留流动背景纹理与色相，只压一点点亮度保证白字可读
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.14f)))

        // 非歌词模式：整页下滑关闭
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (!lyricsMode) {
                        Modifier.pointerInput(lyricsMode) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { change, amount ->
                                    change.consume()
                                    dragOffset = (dragOffset + amount).coerceAtLeast(0f)
                                },
                                onDragEnd = {
                                    if (dragOffset > dismissThresholdPx) {
                                        onDismiss()
                                    } else {
                                        val start = dragOffset
                                        scope.launch {
                                            animate(start, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                                                dragOffset = value
                                            }
                                        }
                                    }
                                },
                                onDragCancel = {
                                    val start = dragOffset
                                    scope.launch {
                                        animate(start, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ ->
                                            dragOffset = value
                                        }
                                    }
                                },
                            )
                        }
                    } else {
                        // 歌词模式：点击空白处唤出控制区
                        Modifier.pointerInput(lyricsMode) {
                            detectTapGestures(onTap = { wake() })
                        }
                    },
                )
                .graphicsLayer { translationY = dragOffset },
        ) {
            if (!lyricsMode) {
                PlayerMainContent(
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
                    onDismiss = onDismiss,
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
                    onOpenLyrics = { wake(); lyricsMode = true; controlsVisible = true },
                    onOpenQueue = { wake(); queueOpen = true },
                    onRetry = { wake(); queueManager.togglePlayPause() },
                )
            } else {
                LyricsModeContent(
                    track = current,
                    isPlaying = isPlaying,
                    isLoading = isLoading,
                    lyrics = lyrics,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    controlsVisible = controlsVisible,
                    onWake = { wake() },
                    onCloseLyrics = { wake(); lyricsMode = false },
                    onSeekTo = { lineStart ->
                        wake()
                        queueManager.seekTo(lineStart)
                        positionMs = lineStart
                    },
                    onTogglePlay = { wake(); queueManager.togglePlayPause() },
                    onPrevious = { wake(); queueManager.playPrevious() },
                    onNext = { wake(); queueManager.playNext() },
                    onDismiss = onDismiss,
                    onOpenQueue = { wake(); queueOpen = true },
                )
            }
        }

        if (queueOpen) {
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
                    onDismiss()
                },
            )
        }
    }
}

/* ------------------------------ 主播放页布局 ------------------------------ */

@Composable
private fun PlayerMainContent(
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
    onRetry: () -> Unit,
) {
    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "player-cover-scale",
    )
    val progress = dragFraction ?: if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val shownPosition = if (dragFraction != null) (dragFraction * durationMs).toLong() else positionMs
    val screenWidth = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp
    val coverSize = minOf(screenWidth * 0.82f, screenHeight * 0.40f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // 顶部：下滑关闭按钮
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AudioGlassIconButton(
                systemName = "chevron.down",
                contentDescription = "收起播放页（可下滑关闭）",
                onClick = onDismiss,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = if (track.isPlaceholder) "占位示例" else "正在播放",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
            )
            Spacer(Modifier.width(8.dp))
        }

        Spacer(Modifier.height(8.dp))

        // 大封面：暂停缩 0.92
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(coverSize)
                    .graphicsLayer {
                        scaleX = coverScale
                        scaleY = coverScale
                    },
            ) {
                AudioCover(
                    coverUrl = track.coverUrl,
                    seed = seedFor(track.id),
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 18.dp,
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        // 左歌名歌手，右爱心 / ···
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = LabelPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    color = LabelSecondary,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onToggleLike),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = if (liked) "heart.fill" else "heart",
                    contentDescription = if (liked) "取消收藏" else "收藏",
                    tint = if (liked) SystemBlue else Color.White,
                    size = 21.dp,
                )
            }
            Box {
                Box(
                    modifier = Modifier.size(38.dp).clip(CircleShape).clickable { onMoreOpenChange(true) },
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon(systemName = "ellipsis", contentDescription = "更多", tint = Color.White, size = 20.dp)
                }
                DropdownMenu(
                    expanded = moreOpen,
                    onDismissRequest = { onMoreOpenChange(false) },
                    containerColor = SurfaceElevated,
                ) {
                    DropdownMenuItem(
                        text = { Text("歌词", color = LabelPrimary, fontSize = 15.sp) },
                        onClick = { onMoreOpenChange(false); onOpenLyrics() },
                    )
                    DropdownMenuItem(
                        text = { Text("播放队列", color = LabelPrimary, fontSize = 15.sp) },
                        onClick = { onMoreOpenChange(false); onOpenQueue() },
                    )
                }
            }
        }

        // 音质徽章 + 占位提示
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.42f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(track.quality.ifBlank { "SQ" }, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
            }
            if (track.album.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = track.album,
                    color = LabelSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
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
                    .background(Color.White.copy(alpha = 0.12f))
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

        Spacer(Modifier.weight(1f))

        // 粗进度条 6dp，无圆点
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            AudioProgressBar(
                fraction = progress,
                modifier = Modifier.fillMaxWidth(),
                height = 6.dp,
                trackColor = Color.White.copy(alpha = 0.26f),
                fillColor = Color.White,
                onSeekStart = onSeekStart,
                onSeek = onSeek,
                onSeekEnd = onSeekEnd,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(formatMillisClock(shownPosition), color = Color.White.copy(alpha = 0.68f), fontSize = 11.sp)
                Text(formatMillisClock(durationMs), color = Color.White.copy(alpha = 0.68f), fontSize = 11.sp)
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
                tint = if (shuffle) SystemBlue else Color.White,
                size = 20.dp,
                onClick = onToggleShuffle,
            )
            ControlIcon(
                systemName = "backward.end.fill",
                contentDescription = "上一首",
                tint = Color.White,
                size = 29.dp,
                onClick = onPrevious,
            )
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .audioScaleClickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center,
            ) {
                if (isLoading) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = PureBlack, strokeWidth = 2.5.dp)
                } else {
                    SfIcon(
                        systemName = if (isPlaying) "pause.fill" else "play.fill",
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = PureBlack,
                        size = 27.dp,
                    )
                }
            }
            ControlIcon(
                systemName = "forward.end.fill",
                contentDescription = "下一首",
                tint = Color.White,
                size = 29.dp,
                onClick = onNext,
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
            SfIcon(systemName = "speaker.fill", contentDescription = "音量", tint = Color.White.copy(alpha = 0.65f), size = 12.dp)
            Spacer(Modifier.width(9.dp))
            AudioProgressBar(
                fraction = volume,
                modifier = Modifier.weight(1f),
                height = 4.dp,
                trackColor = Color.White.copy(alpha = 0.22f),
                fillColor = Color.White.copy(alpha = 0.86f),
                onSeek = onVolume,
            )
            Spacer(Modifier.width(9.dp))
            SfIcon(systemName = "speaker.wave.3.fill", contentDescription = null, tint = Color.White.copy(alpha = 0.65f), size = 15.dp)
        }

        // 底部：歌词 + 队列
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(top = 14.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BottomPillButton(symbolName = "bubble.left", label = "歌词", onClick = onOpenLyrics, modifier = Modifier.weight(1f))
            BottomPillButton(symbolName = "list.bullet", label = "队列", onClick = onOpenQueue, modifier = Modifier.weight(1f))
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
    Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(systemName = systemName, contentDescription = contentDescription, tint = tint, size = size)
    }
}

/** 循环模式按钮：repeat 图标 + 单曲循环时右下角小 "1" 角标（避免依赖 repeat.1 图标是否存在） */
@Composable
private fun RepeatControl(
    repeatOne: Boolean,
    active: Boolean,
    onClick: () -> Unit,
) {
    val tint = if (active) SystemBlue else Color.White
    Box(
        modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        SfIcon(systemName = "repeat", contentDescription = "循环模式", tint = tint, size = 20.dp)
        if (repeatOne) {
            Text(
                text = "1",
                color = tint,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 7.dp, bottom = 9.dp),
            )
        }
    }
}

@Composable
private fun BottomPillButton(
    symbolName: String,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.10f))
            .border(1.dp, Color.White.copy(alpha = 0.15f), shape)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        SfIcon(systemName = symbolName, contentDescription = null, tint = Color.White, size = 16.dp)
        Spacer(Modifier.width(7.dp))
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

/* ------------------------------ 歌词模式 ------------------------------ */

@Composable
private fun LyricsModeContent(
    track: MusicTrack,
    isPlaying: Boolean,
    isLoading: Boolean,
    lyrics: ParsedLyrics?,
    positionMs: Long,
    durationMs: Long,
    controlsVisible: Boolean,
    onWake: () -> Unit,
    onCloseLyrics: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val lines = lyrics?.lines.orEmpty()
    val currentIndex = remember(lines, positionMs) {
        if (lines.isEmpty()) -1 else lines.indexOfLast { it.startMs <= positionMs + 120L }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()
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

    val controlsAlpha by animateFloatAsState(
        targetValue = if (controlsVisible) 1f else 0f,
        animationSpec = tween(320),
        label = "lyrics-controls-alpha",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // 左上小封面 + 歌曲信息
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AudioCover(
                coverUrl = track.coverUrl,
                seed = seedFor(track.id),
                modifier = Modifier.size(48.dp),
                cornerRadius = 10.dp,
            )
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = LabelPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    color = LabelSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            AudioGlassIconButton(
                systemName = "chevron.down",
                contentDescription = "退出歌词模式",
                onClick = onCloseLyrics,
                iconSize = 18.dp,
            )
        }

        // 歌词列表
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
            when {
                lyrics == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.5.dp)
                }
                lines.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无歌词", color = Color.White.copy(alpha = 0.6f), fontSize = 15.sp)
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 120.dp,
                        bottom = 180.dp,
                    ),
                ) {
                    itemsIndexed(lines, key = { index, line -> "$index-${line.startMs}" }) { index, line ->
                        KaraokeLyricLine(
                            line = line,
                            positionMs = positionMs,
                            active = index == currentIndex,
                            onClick = {
                                followPausedUntil = 0L
                                onSeekTo(line.startMs)
                            },
                        )
                    }
                }
            }
        }

        // 底部控制区：3 秒无操作淡出，点任意空白/按钮唤回；淡出后拦截触摸只负责唤回，避免误触隐藏按钮
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = controlsAlpha }
                .then(
                    if (!controlsVisible) {
                        Modifier.pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).consume()
                                onWake()
                            }
                        }
                    } else Modifier,
                )
                .padding(horizontal = 22.dp)
                .padding(bottom = 8.dp),
        ) {
            val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
            AudioProgressBar(
                fraction = progress,
                modifier = Modifier.fillMaxWidth(),
                height = 5.dp,
                trackColor = Color.White.copy(alpha = 0.25f),
                fillColor = Color.White,
                onSeek = { f ->
                    onWake()
                    if (durationMs > 0L) onSeekTo((f * durationMs).toLong())
                },
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ControlIcon("backward.end.fill", "上一首", Color.White, 26.dp, onPrevious)
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .audioScaleClickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(Modifier.size(21.dp), color = PureBlack, strokeWidth = 2.3.dp)
                    } else {
                        SfIcon(
                            systemName = if (isPlaying) "pause.fill" else "play.fill",
                            contentDescription = if (isPlaying) "暂停" else "播放",
                            tint = PureBlack,
                            size = 23.dp,
                        )
                    }
                }
                ControlIcon("forward.end.fill", "下一首", Color.White, 26.dp, onNext)
                ControlIcon("list.bullet", "播放队列", Color.White, 19.dp, onOpenQueue)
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
                style = baseStyle.copy(color = Color.White.copy(alpha = if (active) 0.34f else 0.38f)),
                modifier = Modifier.fillMaxWidth(),
            )
            if (active && reveal > 0f) {
                Text(
                    text = line.text,
                    style = baseStyle.copy(color = Color.White),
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
                color = Color.White.copy(alpha = if (active) 0.78f else 0.40f),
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
        containerColor = SurfaceElevated,
        dragHandle = {
            Box(
                modifier = Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.3f)),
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