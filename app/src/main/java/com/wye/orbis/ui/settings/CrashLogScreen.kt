package com.wye.orbis.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wye.orbis.CrashLogger
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import kotlinx.coroutines.delay

/** 设置-查看上次崩溃日志：直接读 filesDir/crash_last.txt，可全选/复制/清除 */
@Composable
fun CrashLogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var log by remember { mutableStateOf(CrashLogger.readCrashLog(context)) }
    var copied by remember { mutableStateOf(false) }
    var cleared by remember { mutableStateOf(false) }
    val hasLog = log.isNotBlank()

    LaunchedEffect(copied) {
        if (copied) {
            delay(1600)
            copied = false
        }
    }

    OrbisGlassPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlack)
                .navigationBarsPadding(),
        ) {
            OrbisTopBar(title = "上次崩溃日志", onBack = onBack)
            if (hasLog) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    SelectionContainer {
                        Text(
                            text = log,
                            color = LabelPrimary,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceElevated)
                                .padding(14.dp),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (cleared) "已清除上次崩溃日志" else "暂无崩溃日志",
                        color = LabelSecondary,
                        fontSize = 15.sp,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CrashLogActionButton(
                    text = when {
                        copied -> "已复制"
                        else -> "复制全部日志"
                    },
                    primary = true,
                    enabled = hasLog,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        runCatching {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("orbis_crash_log", log))
                            copied = true
                        }
                    },
                )
                CrashLogActionButton(
                    text = "清除日志",
                    primary = false,
                    enabled = hasLog,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        CrashLogger.clearCrashLog(context)
                        log = ""
                        cleared = true
                    },
                )
            }
        }
    }
}

@Composable
private fun CrashLogActionButton(
    text: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    !enabled -> SurfaceElevated.copy(alpha = 0.45f)
                    primary -> Color.White
                    else -> SurfaceElevated
                },
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = when {
                !enabled -> LabelSecondary.copy(alpha = 0.6f)
                primary -> Color.Black
                else -> SystemBlue
            },
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}