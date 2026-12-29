package com.wye.orbis.ui.components

import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wye.orbis.ui.theme.LabelPrimary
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
    ) {
        SfIcon(
            symbol = symbol,
            contentDescription = contentDescription,
            size = 20.dp,
            mirrored = symbol.autoMirrored,
        )
    }
}

/** 一级 Tab 的大标题栏（iOS 大标题风格），右侧可放操作按钮 */
@Composable
fun OrbisLargeTitleBar(
    title: String,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = LabelPrimary,
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.4).sp,
            maxLines = 1,
        )
        Spacer(Modifier.weight(1f))
        actions()
    }
}

/** 二级页面顶栏：左侧返回、居中标题 */
@Composable
fun OrbisTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(52.dp),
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
}