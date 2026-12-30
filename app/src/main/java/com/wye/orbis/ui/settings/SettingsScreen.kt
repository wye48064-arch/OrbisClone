package com.wye.orbis.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.neoruaa.glasmio.icons.SfIcon
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.components.liquid.orbisBarScroll
import com.wye.orbis.ui.components.liquid.rememberOrbisPageScrollState
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.LabelTertiary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SurfaceElevated

/** 设置独立页：九个二级分组入口 */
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
            OrbisTopBar(title = "设置", onBack = onBack)

            val scrollState = rememberOrbisPageScrollState(barLink)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .orbisBarScroll(barLink, scrollState),
            ) {
                val skeletonFillerHeight = maxHeight + 120.dp
                Column(modifier = Modifier.fillMaxSize()) {
                    // 影库片源管理入口
                    SettingsLinkRow(
                        symbolName = "film",
                        title = "影视片源管理",
                        onClick = onOpenVideoSources,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        thickness = 0.5.dp,
                        color = Separator,
                    )
                    // 音库音源管理入口（与音乐库页入口指向同一个音源管理页）
                    SettingsLinkRow(
                        symbolName = "music.note",
                        title = "音源管理",
                        onClick = onOpenAudioSources,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        thickness = 0.5.dp,
                        color = Separator,
                    )
                    // 崩溃日志入口：崩溃页没弹出来时，重开 App 也能从这里把完整堆栈发出来
                    SettingsLinkRow(
                        symbolName = "doc.text",
                        title = "查看上次崩溃日志",
                        onClick = onOpenCrashLog,
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 56.dp),
                        thickness = 0.5.dp,
                        color = Separator,
                    )
                    SettingsGroup.entries.forEachIndexed { index, group ->
                        SettingsGroupRow(
                            group = group,
                            onClick = { onOpenGroup(group) },
                        )
                        if (index < SettingsGroup.entries.lastIndex) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 56.dp),
                                thickness = 0.5.dp,
                                color = Separator,
                            )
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
private fun SettingsLinkRow(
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
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(
            systemName = symbolName,
            contentDescription = null,
            tint = LabelSecondary,
            size = 22.dp,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            color = LabelPrimary,
            fontSize = 17.sp,
            modifier = Modifier.weight(1f),
        )
        SfIcon(
            systemName = "chevron.right",
            contentDescription = null,
            tint = LabelTertiary,
            size = 16.dp,
        )
    }
}

@Composable
private fun SettingsGroupRow(
    group: SettingsGroup,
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
            .height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(
            systemName = group.symbolName,
            contentDescription = null,
            tint = LabelSecondary,
            size = 22.dp,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = group.title,
            color = LabelPrimary,
            fontSize = 17.sp,
            modifier = Modifier.weight(1f),
        )
        SfIcon(
            systemName = "chevron.right",
            contentDescription = null,
            tint = LabelTertiary,
            size = 16.dp,
        )
    }
}