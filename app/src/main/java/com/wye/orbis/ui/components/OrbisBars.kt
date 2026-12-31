package com.wye.orbis.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioIconButton

/** 顶栏图标按钮：Glasmio 液态玻璃圆形按钮，自带按压缩放、高光形变和 spring 回弹 */
@Composable
fun OrbisIconButton(
    symbol: SfSymbol,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlasmioIconButton(
        onClick = onClick,
        modifier = modifier,
        size = 44.dp,
    ) {
        SfIcon(
            symbol = symbol,
            contentDescription = contentDescription,
            size = 19.dp,
            mirrored = symbol.autoMirrored,
        )
    }
}

/** 一级 Tab 的大标题栏：保留大标题层级，支持等宽 eyebrow 索引标签与底部 1px 细线 */
@Composable
fun OrbisLargeTitleBar(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    eyebrowDotColor: Color = SystemBlue,
    showRule: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = if (showRule) 12.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (!eyebrow.isNullOrBlank()) {
                    OrbisMetaTag(
                        text = eyebrow,
                        showDot = true,
                        dotColor = eyebrowDotColor,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
                Text(
                    text = title,
                    color = LabelPrimary,
                    fontSize = 31.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(1.dp))
            actions()
        }
        if (showRule) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Separator),
            )
        }
    }
}

/** 二级页面顶栏：左侧返回、居中标题、可选底部 1px 细线 */
@Composable
fun OrbisTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    showRule: Boolean = true,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
        ) {
            if (onBack != null) {
                OrbisIconButton(
                    symbol = SfSymbol.ChevronBack,
                    contentDescription = "返回",
                    onClick = onBack,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 12.dp),
                )
            }
            Text(
                text = title,
                color = LabelPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp,
                modifier = Modifier.align(Alignment.Center),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
        if (showRule) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Separator),
            )
        }
    }
}
