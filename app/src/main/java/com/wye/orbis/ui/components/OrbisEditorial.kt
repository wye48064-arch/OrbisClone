package com.wye.orbis.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wye.orbis.ui.theme.GridHairline
import com.wye.orbis.ui.theme.HairlineRule
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon

/**
 * 官网同款极细 4 列背景参考线（纯 Canvas 1px 直线绘制，零模糊开销，vivo V2183A 流畅）。
 */
fun Modifier.orbisHairlineGrid(
    lineColor: Color = GridHairline,
    columns: Int = 4,
): Modifier = this.drawBehind {
    if (columns <= 1) return@drawBehind
    val strokePx = 1.dp.toPx().coerceAtLeast(1f)
    for (i in 1 until columns) {
        val x = size.width * (i / columns.toFloat())
        drawLine(
            color = lineColor,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = strokePx,
        )
    }
}

/**
 * 官网标志性 1px 横线 + 左右 11dp 十字准星（+）交点装饰。
 */
@Composable
fun OrbisCrosshairRule(
    modifier: Modifier = Modifier,
    lineColor: Color = Separator,
    crossColor: Color = LabelSecondary.copy(alpha = 0.55f),
    horizontalInset: Dp = 0.dp,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalInset)
            .height(11.dp),
    ) {
        val cy = size.height / 2f
        val arm = 4.5.dp.toPx()
        val stroke = 1.dp.toPx().coerceAtLeast(1f)
        drawLine(lineColor, Offset(0f, cy), Offset(size.width, cy), strokeWidth = stroke)
        // 左十字 +
        drawLine(crossColor, Offset(0f, cy - arm), Offset(0f, cy + arm), strokeWidth = stroke)
        drawLine(crossColor, Offset(0f, cy), Offset(arm * 1.1f, cy), strokeWidth = stroke)
        // 右十字 +
        drawLine(crossColor, Offset(size.width, cy - arm), Offset(size.width, cy + arm), strokeWidth = stroke)
        drawLine(crossColor, Offset(size.width - arm * 1.1f, cy), Offset(size.width, cy), strokeWidth = stroke)
    }
}

/** 朱红状态小圆点（可替换为首页系统蓝） */
@Composable
fun OrbisSignalDot(
    color: Color = SystemBlue,
    size: Dp = 6.dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}

/**
 * 等宽大写元数据标签（如 `● 01 / 书库 · ARCHIVE`），带 tabular-nums 质感。
 */
@Composable
fun OrbisMetaTag(
    text: String,
    modifier: Modifier = Modifier,
    showDot: Boolean = false,
    dotColor: Color = SystemBlue,
    textColor: Color = LabelSecondary,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showDot) {
            OrbisSignalDot(color = dotColor, size = 5.dp)
        }
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.7.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 用同一套蓝色选中态区分当前筛选项。 */
@Composable
fun OrbisEditorialPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentDot: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(durationMillis = 160),
        label = "editorial-pill-scale",
    )
    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(36.dp)
            .clip(CircleShape)
            .background(if (selected) SystemBlue.copy(alpha = 0.23f) else Color.White.copy(alpha = 0.065f))
            .border(
                width = 1.dp,
                color = if (selected) SystemBlue.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.13f),
                shape = CircleShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (accentDot && selected) {
            OrbisSignalDot(color = SystemBlue, size = 5.dp)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            color = if (selected) LabelPrimary else Color(0xFFBCBCC2),
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            letterSpacing = 0.3.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun BookHeart(selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        SfIcon(if (selected) "heart.fill" else "heart", if (selected) "取消收藏" else "收藏书籍",
            tint = if (selected) SystemBlue else LabelSecondary, size = 19.dp)
    }
}
