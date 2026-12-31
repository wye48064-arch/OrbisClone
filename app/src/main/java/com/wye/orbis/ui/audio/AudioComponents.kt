package com.wye.orbis.ui.audio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.compose.AsyncImage
import com.wye.orbis.data.audio.MusicTrack
import com.wye.orbis.playback.MusicPlayback
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import androidx.compose.ui.draw.drawBehind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/* ------------------------------ 封面取色 / 图片缓存 ------------------------------ */

/** 从封面提取氛围主色：参考 Coda 的 ArtworkPalette 思路，暗部提饱和并限制明度，保证白字可读 */
fun accentColorFromBitmap(bitmap: Bitmap): Color {
    val small = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
    var r = 0.0
    var g = 0.0
    var b = 0.0
    var total = 0.0
    val hsv = FloatArray(3)
    for (y in 0 until small.height) {
        for (x in 0 until small.width) {
            val pixel = small.getPixel(x, y)
            val alpha = AndroidColor.alpha(pixel) / 255f
            if (alpha < 0.1f) continue
            AndroidColor.colorToHSV(pixel, hsv)
            if (hsv[2] < 0.08f) continue
            // 偏向有色彩倾向、亮度适中的像素
            val weight = (0.35f + hsv[1]) * (0.30f + hsv[2])
            r += AndroidColor.red(pixel) * weight
            g += AndroidColor.green(pixel) * weight
            b += AndroidColor.blue(pixel) * weight
            total += weight
        }
    }
    if (small !== bitmap) small.recycle()
    if (total <= 0.0) return seedAccent(17)
    val color = AndroidColor.rgb(
        (r / total).toInt().coerceIn(0, 255),
        (g / total).toInt().coerceIn(0, 255),
        (b / total).toInt().coerceIn(0, 255),
    )
    AndroidColor.colorToHSV(color, hsv)
    val s = hsv[1].coerceIn(0.42f, 0.78f)
    val v = hsv[2].coerceIn(0.52f, 0.78f)
    return Color(AndroidColor.HSVToColor(floatArrayOf(hsv[0], s, v)))
}

/** 占位/无封面时的稳定氛围色：低饱和蓝灰，不引入第二强调色 */
fun seedAccent(seed: Int): Color {
    val hue = 208f + (abs(seed) % 38) - 19f
    return Color(AndroidColor.HSVToColor(floatArrayOf(hue, 0.30f, 0.36f)))
}

fun seedFor(id: String): Int = abs(id.hashCode())

suspend fun loadArtworkBitmap(context: Context, url: String?, sizePx: Int = 256): Bitmap? {
    if (url.isNullOrBlank()) return null
    return runCatching {
        withContext(Dispatchers.IO) {
            val request = ImageRequest.Builder(context.applicationContext)
                .data(url)
                .size(sizePx)
                .allowHardware(false)
                .build()
            val result = context.applicationContext.imageLoader.execute(request)
            if (result is SuccessResult) {
                result.drawable.toBitmap(sizePx.coerceAtMost(512), sizePx.coerceAtMost(512))
            } else null
        }
    }.getOrNull()
}

@Composable
fun rememberAccentColor(coverUrl: String?, seed: Int): Color {
    val context = LocalContext.current
    val color by produceState(initialValue = seedAccent(seed), key1 = coverUrl, key2 = seed) {
        if (!coverUrl.isNullOrBlank()) {
            val bmp = loadArtworkBitmap(context, coverUrl, 64)
            value = if (bmp != null) accentColorFromBitmap(bmp) else seedAccent(seed)
        } else {
            value = seedAccent(seed)
        }
    }
    return color
}

/* ------------------------------ 通用按钮 / 交互 ------------------------------ */

@Composable
fun AudioGlassIconButton(
    systemName: String,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = LabelPrimary,
    iconSize: Dp = 19.dp,
    onLongClick: (() -> Unit)? = null,
    buttonSize: Dp? = null,
) {
    AudioGlassIconSlot(
        onClick = onClick,
        modifier = modifier,
        onLongClick = onLongClick,
        buttonSize = buttonSize ?: 44.dp,
    ) {
        SfIcon(systemName = systemName, contentDescription = contentDescription, tint = tint, size = iconSize)
    }
}

/** 与影库同款 Glasmio 液态玻璃图标钮，支持自定义内容（加载态 / 角标等）与按压缩放、折射动效 */
@Composable
fun AudioGlassIconSlot(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    buttonSize: Dp? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    if (buttonSize != null) {
        GlasmioIconButton(
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            size = buttonSize,
            content = content,
        )
    } else {
        GlasmioIconButton(
            onClick = onClick,
            modifier = modifier,
            onLongClick = onLongClick,
            content = content,
        )
    }
}

/** 按压 spring 反馈（与影库 scaleClickable 思路一致，音库自建一份避免改动影库文件） */
@Composable
fun Modifier.audioScaleClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "audio-scale",
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
}

/* ------------------------------ 封面 / 卡片 / 列表行 ------------------------------ */

@Composable
fun AudioPlaceholderCover(seed: Int, modifier: Modifier = Modifier) {
    com.wye.orbis.ui.components.DefaultArtwork(com.wye.orbis.ui.components.ArtworkKind.Album, seed, modifier)
}

@Composable
fun AudioCover(
    coverUrl: String?,
    seed: Int,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 12.dp,
) {
    val context = LocalContext.current
    Box(
        modifier = modifier.clip(RoundedCornerShape(cornerRadius)).background(SurfaceElevated),
        contentAlignment = Alignment.Center,
    ) {
        var failed by remember(coverUrl) { mutableStateOf(false) }
        if (!coverUrl.isNullOrBlank() && !failed) {
            val model = remember(coverUrl, context) {
                ImageRequest.Builder(context.applicationContext)
                    .data(coverUrl)
                    .crossfade(160)
                    .build()
            }
            AsyncImage(
                model = model,
                onError = { failed = true },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            AudioPlaceholderCover(seed = seed, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
fun AudioSectionHeader(
    title: String,
    subtitle: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(top = 22.dp, bottom = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = LabelPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = LabelSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }
            if (actionText != null && onAction != null) {
                Text(
                    text = actionText,
                    color = SystemBlue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .border(1.dp, Separator, RoundedCornerShape(99.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
fun AudioStarRating(rating: Float, starSize: Dp = 13.dp, showValue: Boolean = true, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        val filled = rating.coerceIn(0f, 5f).toInt()
        repeat(5) { index ->
            SfIcon(
                systemName = if (index < filled) "star.fill" else "star",
                contentDescription = null,
                tint = if (index < filled) SystemBlue else LabelSecondary.copy(alpha = 0.55f),
                size = starSize,
            )
            if (index != 4) Spacer(Modifier.width(2.dp))
        }
        if (showValue && rating > 0f) {
            Spacer(Modifier.width(7.dp))
            Text(text = String.format(Locale.US, "%.1f", rating), color = LabelSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
fun AudioTrackRow(
    track: MusicTrack,
    index: Int? = null,
    isCurrent: Boolean = false,
    showCover: Boolean = true,
    showDuration: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .audioScaleClickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (index != null) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
                if (isCurrent) {
                    SfIcon(systemName = "waveform", contentDescription = null, tint = SystemBlue, size = 15.dp)
                } else {
                    Text(text = index.toString(), color = LabelSecondary, fontSize = 14.sp)
                }
            }
        }
        if (showCover) {
            AudioCover(
                coverUrl = track.coverUrl,
                seed = seedFor(track.id),
                modifier = Modifier.size(46.dp),
                cornerRadius = 8.dp,
            )
            Spacer(Modifier.width(11.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isCurrent) SystemBlue else LabelPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                color = LabelSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (trailing != null) {
            trailing()
        } else if (showDuration && track.durationMs > 0) {
            Spacer(Modifier.width(8.dp))
            Text(text = formatDuration(track.durationMs), color = LabelSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
fun AudioPlaylistCard(
    playlist: com.wye.orbis.data.audio.MusicPlaylist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.audioScaleClickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            AudioCover(
                coverUrl = playlist.coverUrl,
                seed = seedFor(playlist.id),
                modifier = Modifier.fillMaxSize(),
                cornerRadius = 14.dp,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(PureBlack.copy(alpha = 0.55f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            ) {
                Text(text = "${playlist.trackCount} 首", color = LabelPrimary.copy(alpha = 0.86f), fontSize = 10.sp)
            }
        }
        Text(
            text = playlist.title,
            color = LabelPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp),
        )
        if (playlist.subtitle.isNotBlank()) {
            Text(
                text = playlist.subtitle,
                color = LabelSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/* ------------------------------ 进度条（粗轨道，无圆点） ------------------------------ */

/** 6dp 粗进度条 / 音量条：无圆点，支持点按与横向拖动；onSeek 返回 0..1 */
@Composable
fun AudioProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    trackColor: Color = LabelPrimary.copy(alpha = 0.24f),
    fillColor: Color = LabelPrimary,
    onSeekStart: (() -> Unit)? = null,
    onSeek: ((Float) -> Unit)? = null,
    onSeekEnd: (() -> Unit)? = null,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    val seekStartState = rememberUpdatedState(onSeekStart)
    val seekState = rememberUpdatedState(onSeek)
    val seekEndState = rememberUpdatedState(onSeekEnd)
    Box(
        modifier = modifier
            .height(height)
            .clip(CircleShape)
            .background(trackColor)
            .then(
                if (onSeek != null) {
                    Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            seekStartState.value?.invoke()
                            seekState.value?.invoke((down.position.x / width).coerceIn(0f, 1f))
                            drag(down.id) { change ->
                                change.consume()
                                seekState.value?.invoke((change.position.x / width).coerceIn(0f, 1f))
                            }
                            seekEndState.value?.invoke()
                        }
                    }
                } else Modifier,
            ),
    ) {
        Box(
            Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .background(fillColor),
        )
    }
}

/* ------------------------------ 迷你播放条 ------------------------------ */

/**
 * 全局迷你播放条：外层跟随底栏统一布局；封面走 Coil 内存/磁盘缓存不闪；
 * 仅在队列有当前歌曲且不在全屏播放页时展示。
 */
@Composable
fun AudioMiniPlayer(
    playback: MusicPlayback,
    onClick: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track by playback.queueManager.currentTrack.collectAsStateWithLifecycle()
    val isPlaying by playback.queueManager.isPlaying.collectAsStateWithLifecycle()
    val isLoading by playback.queueManager.isLoading.collectAsStateWithLifecycle()
    val current = track ?: return

    val shape = CircleShape
    val dark = com.wye.orbis.ui.theme.LocalDark.current
    val fill = if (dark) listOf(Color(0xFA3B3B40), Color(0xF919191D)) else listOf(Color(0xFAFFFFFF), Color(0xF9E5EAF3))
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth().height(46.dp).clip(shape)
            .background(Brush.verticalGradient(fill))
            .border(.8.dp, Brush.verticalGradient(listOf(Color.White.copy(.56f), LabelPrimary.copy(.13f))), shape)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(start = 9.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (this@BoxWithConstraints.maxWidth >= 194.dp) {
                AudioCover(current.coverUrl, seedFor(current.id), Modifier.size(32.dp), 8.dp)
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = current.title,
                    color = LabelPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = current.artist,
                    color = LabelSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            PlainAudioSlot({ playback.queueManager.togglePlayPause() }, 40.dp) {
                if (isLoading) {
                    CircularProgressIndicator(Modifier.size(17.dp), color = LabelPrimary, strokeWidth = 2.dp)
                } else {
                    SfIcon(
                        systemName = if (isPlaying) "pause.fill" else "play.fill",
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = LabelPrimary,
                        size = 19.dp,
                    )
                }
            }
            if (this@BoxWithConstraints.maxWidth >= 244.dp) PlainAudioIcon(
                systemName = "forward.end.fill",
                contentDescription = "下一首",
                onClick = onNext,
                tint = LabelPrimary,
                iconSize = 16.dp,
                buttonSize = 38.dp,
            )
            PlainAudioIcon(
                systemName = "xmark",
                contentDescription = "关闭迷你播放器",
                onClick = { playback.setSleepTimer(0); playback.queueManager.clear() },
                tint = LabelPrimary.copy(alpha = .82f),
                iconSize = 14.dp,
                buttonSize = 38.dp,
            )
        }
        // 迷你进度条（由播放页轮询驱动，不在列表中引起重排）
        val progress = produceState(initialValue = 0f, key1 = current.id, key2 = isPlaying) {
            while (true) {
                val p = playback.player
                val dur = when {
                    p.duration > 0 -> p.duration
                    current.durationMs > 0 -> current.durationMs
                    else -> 0L
                }
                value = if (dur > 0) (p.currentPosition.toFloat() / dur.toFloat()).coerceIn(0f, 1f) else 0f
                if (!isPlaying) break
                kotlinx.coroutines.delay(700)
            }
        }
        val progressColor = SystemBlue
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .height(2.dp)
                .drawBehind { drawRect(progressColor, size = size.copy(width = size.width * progress.value)) },
        )
    }
}

/** 全局迷你条宿主：有当前歌曲才显示，带轻量滑入淡出；放在底栏上方不参与页面列表布局 */
@Composable
fun AudioMiniPlayerOverlay(
    playback: MusicPlayback,
    visible: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onNext: () -> Unit,
) {
    val track by playback.queueManager.currentTrack.collectAsStateWithLifecycle()
    AnimatedVisibility(
        visible = visible && track != null,
        modifier = modifier,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        ) { height -> height / 2 } + fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
        exit = slideOutVertically(
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        ) { height -> height / 2 } + fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
    ) {
        AudioMiniPlayer(
            playback = playback,
            onClick = onClick,
            onNext = onNext,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/* ------------------------------ 工具函数 ------------------------------ */

fun formatDuration(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format(Locale.US, "%d:%02d", m, s)
}

fun formatMillisClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val m = totalSec / 60
    val s = totalSec % 60
    return String.format(Locale.US, "%d:%02d", m, s)
}

@Composable
internal fun PlainAudioSlot(onClick: () -> Unit, buttonSize: Dp, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.size(buttonSize).audioScaleClickable(onClick = onClick), contentAlignment = Alignment.Center, content = content)
}

@Composable
internal fun PlainAudioIcon(systemName: String, contentDescription: String, onClick: () -> Unit,
    tint: Color = Color.White, iconSize: Dp = 21.dp, buttonSize: Dp = 44.dp) {
    PlainAudioSlot(onClick, buttonSize) { SfIcon(systemName, contentDescription, tint = tint, size = iconSize) }
}
