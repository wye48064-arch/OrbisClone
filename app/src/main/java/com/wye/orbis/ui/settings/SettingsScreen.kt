package com.wye.orbis.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.icons.SfIcon
import com.wye.orbis.ui.components.OrbisCrosshairRule
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisMetaTag
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.components.orbisHairlineGrid
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.components.liquid.orbisBarScroll
import com.wye.orbis.ui.components.liquid.rememberOrbisPageScrollState
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.LabelTertiary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SignalVermilion
import com.wye.orbis.ui.theme.SurfaceElevated

/** 设置独立页：官网出版物网格 + 十字准星分组线 + 等宽编号索引 */
@Composable
fun SettingsScreen(
    barLink: OrbisBarScrollLink,
    onBack: () -> Unit,
    onOpenGroup: (SettingsGroup) -> Unit,
    onOpenAudioSources: () -> Unit,
    onOpenVideoSources: () -> Unit,
    onOpenCrashLog: () -> Unit = {},
) {
    OrbisGlassPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlack)
                .orbisHairlineGrid()
                .navigationBarsPadding(),
        ) {
            OrbisTopBar(title = "设置", onBack = onBack, showRule = true)

            val scrollState = rememberOrbisPageScrollState(barLink)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .orbisBarScroll(barLink, scrollState),
            ) {
                val skeletonFillerHeight = maxHeight + 120.dp
                Column(modifier = Modifier.fillMaxSize()) {
                    OrbisMetaTag(
                        text = "01 / 来源与诊断 · SOURCES",
                        showDot = true,
                        dotColor = SignalVermilion,
                        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 10.dp),
                    )
                    SettingsArchiveRow(
                        index = "01",
                        symbolName = "film",
                        title = "影视片源管理",
                        onClick = onOpenVideoSources,
                    )
                    HairlineDivider()
                    SettingsArchiveRow(
                        index = "02",
                        symbolName = "music.note",
                        title = "音源管理",
                        onClick = onOpenAudioSources,
                    )
                    HairlineDivider()
                    SettingsArchiveRow(
                        index = "03",
                        symbolName = "doc.text",
                        title = "查看上次崩溃日志",
                        onClick = onOpenCrashLog,
                    )

                    Spacer(Modifier.height(14.dp))
                    OrbisCrosshairRule(horizontalInset = 20.dp)
                    OrbisMetaTag(
                        text = "02 / 偏好分组 · PREFERENCES",
                        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 10.dp),
                    )
                    SettingsGroup.entries.forEachIndexed { index, group ->
                        SettingsArchiveRow(
                            index = (index + 1).toString().padStart(2, '0'),
                            symbolName = group.symbolName,
                            title = group.title,
                            onClick = { onOpenGroup(group) },
                        )
                        if (index < SettingsGroup.entries.lastIndex) {
                            HairlineDivider()
                        }
                    }
                    // 骨架阶段占位：留出不可见的滚动余量，让设置页滚动也能联动底栏；接入真实选项后删掉
                    Spacer(Modifier.height(skeletonFillerHeight))
                }
            }
        }
    }
}

@Composable
private fun HairlineDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 52.dp, end = 20.dp)
            .height(1.dp)
            .background(Separator),
    )
}

@Composable
private fun SettingsArchiveRow(
    index: String,
    symbolName: String,
    title: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (pressed) SurfaceElevated else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 20.dp)
            .height(54.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = index,
            color = LabelTertiary,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(24.dp),
        )
        SfIcon(
            systemName = symbolName,
            contentDescription = null,
            tint = LabelSecondary,
            size = 19.dp,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            color = LabelPrimary,
            fontSize = 16.sp,
            letterSpacing = (-0.1).sp,
            modifier = Modifier.weight(1f),
        )
        SfIcon(
            systemName = "chevron.right",
            contentDescription = null,
            tint = LabelTertiary,
            size = 14.dp,
        )
    }
}
