package com.wye.orbis.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon

/** 液态玻璃弹出菜单的一项。 */
data class GlassMenuEntry(
    val label: String,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/**
 * 全局统一的液态玻璃弹出菜单（详见仓库根目录 DESIGN.md）。
 *
 * - 圆角 16dp、半透明玻璃底 + 1dp 白色 18% 描边，文字 15sp、项高 48dp；
 * - 展开：scale 0.9→1 + alpha 0→1，200ms；收起反向；
 * - 贴在触发控件所在 Box 的下方右对齐，距屏幕边至少 12dp，底部放不下时翻到上方；
 * - 内容超出 maxHeight 时可上下滑动。
 *
 * 用法与 Material DropdownMenu 相同：放进包住触发按钮的 Box 里即可。
 */
@Composable
fun GlassPopupMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    entries: List<GlassMenuEntry>,
    modifier: Modifier = Modifier,
    width: Dp = 216.dp,
    maxHeight: Dp = 340.dp,
) {
    val progress = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(expanded) {
        if (expanded) {
            visible = true
            progress.animateTo(1f, tween(durationMillis = 200))
        } else if (visible) {
            progress.animateTo(0f, tween(durationMillis = 200))
            visible = false
        }
    }

    if (!visible) return

    val density = LocalDensity.current
    val edgePx = with(density) { 12.dp.roundToPx() }
    val gapPx = with(density) { 6.dp.roundToPx() }
    val positionProvider = remember(edgePx, gapPx) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset {
                val maxX = (windowSize.width - popupContentSize.width - edgePx).coerceAtLeast(edgePx)
                var x = (anchorBounds.right - popupContentSize.width).coerceIn(edgePx, maxX)
                if (layoutDirection == LayoutDirection.Rtl) {
                    x = (windowSize.width - popupContentSize.width - x).coerceIn(edgePx, maxX)
                }
                val below = anchorBounds.bottom + gapPx
                val above = anchorBounds.top - popupContentSize.height - gapPx
                val y = if (below + popupContentSize.height <= windowSize.height - edgePx) {
                    below
                } else if (above >= edgePx) {
                    above
                } else {
                    (windowSize.height - popupContentSize.height - edgePx).coerceAtLeast(edgePx)
                }
                return IntOffset(x, y)
            }
        }
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        val shape = RoundedCornerShape(16.dp)
        val a = progress.value
        Column(
            modifier = modifier
                .widthIn(min = 148.dp, max = width)
                .graphicsLayer {
                    val s = 0.9f + 0.1f * a
                    scaleX = s
                    scaleY = s
                    alpha = a
                    transformOrigin = TransformOrigin(1f, 0f)
                }
                .shadow(14.dp, shape, clip = false)
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        // 提高半透明比例让底层画面颜色能透出来，叠 12% 白后仍保底可读，不再是实心黑块
                        listOf(Color(0xB329292B), Color(0xA61B1B1D)),
                    ),
                )
                .background(Color.White.copy(alpha = 0.12f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), shape),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .verticalScroll(rememberScrollState()),
            ) {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            thickness = 0.5.dp,
                            color = Color.White.copy(alpha = 0.10f),
                        )
                    }
                    GlassMenuRow(entry)
                }
            }
        }
    }
}

@Composable
private fun GlassMenuRow(entry: GlassMenuEntry) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = tween(110),
        label = "glassMenuRowScale",
    )
    val textColor = when {
        !entry.enabled -> LabelPrimary.copy(alpha = 0.35f)
        entry.selected -> SystemBlue
        else -> LabelPrimary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(11.dp))
            .background(
                when {
                    entry.selected -> Color.White.copy(alpha = 0.10f)
                    pressed -> Color.White.copy(alpha = 0.10f)
                    else -> Color.Transparent
                },
            )
            .clickable(
                enabled = entry.enabled,
                interactionSource = interaction,
                indication = null,
                onClick = entry.onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.label,
            color = textColor,
            fontSize = 15.sp,
            fontWeight = if (entry.selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (entry.selected) {
            Spacer(Modifier.width(8.dp))
            SfIcon(
                systemName = "checkmark",
                contentDescription = "已选中",
                tint = SystemBlue,
                size = 14.dp,
            )
        }
    }
}