package com.wye.orbis.ui.video

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.imageUrl
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.theme.SystemRed
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.min

/* ------------------------------ 玻璃按钮 / 按压反馈 / 入场动效 ------------------------------ */

/** 影库内使用的液态玻璃圆钮：GlasmioIconButton + Sf Symbol 字符串图标（单色）。
 * 视觉玻璃直径默认 40dp、图标 17dp；外层 44dp 触摸区，避免小圆钮难点按。 */
@Composable
fun VideoGlassIconButton(
    systemName: String,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White,
    visualSize: Dp = 40.dp,
    iconSize: Dp = 17.dp,
    touchSize: Dp = 44.dp,
) {
    val touchInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(touchSize.coerceAtLeast(visualSize))
            .clickable(
                interactionSource = touchInteraction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlasmioIconButton(
            onClick = onClick,
            modifier = Modifier.size(visualSize),
            size = visualSize,
        ) {
            SfIcon(
                systemName = systemName,
                contentDescription = contentDescription,
                tint = tint,
                size = iconSize,
            )
        }
    }
}

/** Compose 原生 spring 按压缩放反馈（无涟漪，保持 iOS 质感） */
@Composable
fun Modifier.scaleClickable(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "scaleClickable",
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick,
        )
}

/** 列表分区入场：淡入 + 上移 16dp，spring 平滑，按 index 轻微错峰 */
@Composable
fun EnterItem(
    index: Int,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (index > 0) delay(min(index, 8) * 35L)
        shown = true
    }
    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "enterAlpha",
    )
    val offsetY by animateDpAsState(
        targetValue = if (shown) 0.dp else 16.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "enterOffset",
    )
    val offsetPx = with(LocalDensity.current) { offsetY.toPx() }
    Box(
        modifier = modifier.graphicsLayer {
            this.alpha = alpha
            translationY = offsetPx
        },
        content = content,
    )
}

/* ------------------------------ 通用小组件 ------------------------------ */

/** 远程图片（Coil + 淡入过渡 + 圆角 + 深灰占位底，未加载出来不闪白） */
@Composable
fun RemoteImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    corner: Dp = 0.dp,
    backgroundColor: Color = SurfaceElevated,
) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(backgroundColor)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(200).build(),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** 评分金色（星标 / 分数 / Hero 小徽章） */
val RatingGold = Color(0xFFFFD166)

/** 分类 / 筛选胶囊：选中态蓝字 + 深蓝底 + 蓝色描边，未选中深灰底细边 */
@Composable
fun VideoCategoryPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (selected) SystemBlue.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.07f)
    val borderColor = if (selected) SystemBlue.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.10f)
    val textColor = if (selected) SystemBlue else LabelPrimary
    Box(
        modifier = modifier
            .height(36.dp)
            .scaleClickable(onClick = onClick)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(50))
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** 海报卡：2:3 海报 + 右下角金色评分角标 + 片名 + 年份 · 电影/剧集 */
@Composable
fun PosterCard(
    brief: VideoBrief,
    imageBase: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    titleMaxLines: Int = 1,
) {
    Column(modifier.scaleClickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f)) {
            RemoteImage(
                url = imageUrl(imageBase, "w342", brief.posterPath),
                contentDescription = brief.title,
                modifier = Modifier.fillMaxSize(),
                corner = 12.dp,
            )
            val score = formatScore(brief.score)
            if (score != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.66f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SfIcon(systemName = "star.fill", contentDescription = null, tint = RatingGold, size = 9.dp)
                    Spacer(Modifier.width(2.dp))
                    Text(score, color = RatingGold, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = brief.title,
            color = LabelPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = titleMaxLines,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = briefSubtitle(brief),
            color = LabelSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 分区标题 + 可选右侧「更多」 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    onTrailingClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = LabelPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp,
        )
        Spacer(Modifier.weight(1f))
        if (trailingText != null) {
            Text(
                text = "$trailingText ›",
                color = LabelSecondary,
                fontSize = 14.sp,
                modifier = Modifier
                    .then(
                        if (onTrailingClick != null) Modifier.scaleClickable(onClick = onTrailingClick) else Modifier,
                    )
                    .padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
fun LoadingCenter(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
    }
}

@Composable
fun ErrorCenter(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, color = LabelSecondary, fontSize = 15.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Text(
            text = "重试",
            color = LabelPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .scaleClickable(onClick = onRetry)
                .clip(RoundedCornerShape(50))
                .background(SurfaceElevated)
                .padding(horizontal = 26.dp, vertical = 10.dp),
        )
    }
}

/** 白底胶囊主按钮（保存等），按压带 spring 回弹 */
@Composable
fun WhiteCapsuleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .scaleClickable(enabled = enabled, onClick = onClick)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) Color.White else Color.White.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.Black, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

/* ------------------------------ 文案 / 时间格式 ------------------------------ */

fun formatScore(score: Double?): String? =
    score?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }

fun formatRuntime(minutes: Int?): String? = minutes?.takeIf { it > 0 }?.let { m ->
    val h = m / 60
    val rest = m % 60
    when {
        h <= 0 -> "${m}分钟"
        rest == 0 -> "${h}小时"
        else -> "${h}小时${rest}分钟"
    }
}

/** "2026-04-04" -> "2026年4月4日" */
fun formatDateZh(raw: String?): String? {
    val s = raw?.trim().orEmpty()
    if (s.length < 10) return null
    val y = s.substring(0, 4).toIntOrNull() ?: return null
    val m = s.substring(5, 7).toIntOrNull() ?: return null
    val d = s.substring(8, 10).toIntOrNull() ?: return null
    return "${y}年${m}月${d}日"
}

/** 毫秒 -> 19:38 / 1:02:05 */
fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0) / 1000)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%02d:%02d", m, s)
}

/** S01 · E10 */
fun episodeCode(season: Int, episode: Int): String = String.format(Locale.US, "S%02d · E%02d", season, episode)

/** 海报卡副标题：年份 · 电影/剧集 */
fun briefSubtitle(brief: VideoBrief): String =
    listOf(brief.year, brief.mediaType.label).filter { it.isNotBlank() }.joinToString(" · ")

/** 详情页元信息行：时长 · 日期 · 清晰度 */
fun detailMetaLine(
    runtimeMinutes: Int?,
    releaseDate: String?,
    year: String,
    mediaInfo: MediaInfoCards? = null,
): String {
    val parts = mutableListOf<String>()
    formatRuntime(runtimeMinutes)?.let { parts.add(it) }
    formatDateZh(releaseDate)?.let { parts.add(it) } ?: run {
        if (year.isNotBlank()) parts.add("${year}年")
    }
    parts.add("高清")
    // SDR / 帧率 / 大小：只有接了播放源、读到 Media3 轨道信息后才追加，不编造
    mediaInfo?.video?.forEach { row ->
        val value = row.value.trim()
        if (value.isNotEmpty() && row.label in listOf("SDR", "帧率", "大小")) parts.add(value)
    }
    return parts.joinToString(" · ")
}

fun MediaType.labelOrEmpty(): String = label