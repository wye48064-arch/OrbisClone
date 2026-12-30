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
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisMetaTag
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.components.liquid.orbisBarScroll
import com.wye.orbis.ui.components.liquid.rememberOrbisPageScrollState
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.LabelTertiary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SystemBlue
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
                val bottomClearance = 100.dp
                Column(modifier = Modifier.fillMaxSize()) {
                    OrbisMetaTag(
                        text = "来源与诊断",
                        showDot = false,
                        dotColor = SystemBlue,
                        modifier = Modifier.padding(start = 20.dp, top = 20.dp, bottom = 10.dp),
                    )
                    SettingsArchiveRow(
                        symbolName = "film",
                        title = "影视片源管理",
                        onClick = onOpenVideoSources,
                    )
                    HairlineDivider()
                    SettingsArchiveRow(
                        symbolName = "music.note",
                        title = "音源管理",
                        onClick = onOpenAudioSources,
                    )
                    HairlineDivider()
                    SettingsArchiveRow(
                        symbolName = "doc.text",
                        title = "查看上次崩溃日志",
                        onClick = onOpenCrashLog,
                    )

                    Spacer(Modifier.height(14.dp))
                    OrbisMetaTag(
                        text = "偏好设置",
                        modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 10.dp),
                    )
                    SettingsGroup.entries.forEachIndexed { index, group ->
                        SettingsArchiveRow(
                            symbolName = group.symbolName,
                            title = group.title,
                            onClick = { onOpenGroup(group) },
                        )
                        if (index < SettingsGroup.entries.lastIndex) {
                            HairlineDivider()
                        }
                    }
                    Spacer(Modifier.height(bottomClearance))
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
        SfIcon(
            systemName = symbolName,
            contentDescription = null,
            tint = SystemBlue,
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
