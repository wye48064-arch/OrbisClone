package com.wye.orbis.ui.video

import com.wye.orbis.ui.components.headerEdge

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import com.wye.orbis.ui.components.OrbisDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.VideoSource
import com.wye.orbis.data.video.VideoSourceIds
import com.wye.orbis.data.video.VideoSourceImporter
import com.wye.orbis.data.video.VideoSourceState
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.LabelTertiary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.theme.SystemRed
import com.wye.orbis.ui.components.PageGlassHost
import com.wye.orbis.ui.components.OrbisIconButton
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.launch

/**
 * 片源管理（参考 orb 的 VideoSourceView）：
 * 一键导入 LibreTV / maccms-source-checker、链接导入、粘贴 JSON、手动添加、删除已导入片源。
 * 默认不预置任何第三方片源，只有 TMDB。
 */
@Composable
fun VideoSourcesScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTmdbSettings: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val store = app.container.videoSourceStore
    val sourceState by store.state.collectAsStateWithLifecycle(initialValue = VideoSourceState())
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    var busy by remember { mutableStateOf(false) }
    var busyName by remember { mutableStateOf("") }
    var urlText by remember { mutableStateOf("") }
    var manualName by remember { mutableStateOf("") }
    var manualApi by remember { mutableStateOf("") }
    var pasteOpen by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }

    val notify: (String) -> Unit = { msg ->
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
    }

    fun importUrl(named: String, rawUrl: String) {
        val url = rawUrl.trim()
        if (url.isEmpty() || busy) return
        busy = true
        busyName = named
        scope.launch {
            val text = runCatching { app.container.videoCmsRepository.downloadSourceList(url) }.getOrNull()
            if (text.isNullOrBlank()) {
                notify("$named：下载失败，请检查网络或链接")
            } else {
                val parsed = VideoSourceImporter.parseJson(text)
                if (parsed.isEmpty()) {
                    notify("$named：未解析到片源（可能格式不符）")
                } else {
                    val added = store.addImported(parsed)
                    notify(if (added > 0) "$named：已导入 $added 个片源" else "$named：片源已存在")
                }
            }
            busy = false
            busyName = ""
        }
    }

    fun importText(text: String, named: String) {
        val parsed = VideoSourceImporter.parseJson(text)
        if (parsed.isEmpty()) {
            notify("$named：未解析到片源（可能格式不符）")
            return
        }
        busy = true
        busyName = named
        scope.launch {
            val added = store.addImported(parsed)
            notify(if (added > 0) "$named：已新增 $added 个片源" else "$named：片源已存在")
            busy = false
            busyName = ""
        }
    }

    PageGlassHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack)) {
                val edgeState = androidx.compose.foundation.lazy.rememberLazyListState()
                LazyColumn(
                    state = edgeState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = statusTop + 62.dp,
                        bottom = 40.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize().headerEdge {
                        if (edgeState.firstVisibleItemIndex == 0) edgeState.firstVisibleItemScrollOffset else Int.MAX_VALUE
                    },
                ) {
                    item(key = "intro") {
                        SourceIntroCard()
                    }
                    item(key = "quick") {
                        SourceSectionHeader(title = "一键导入片源列表", trailing = "来自 GitHub 开源项目")
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickImportRow(
                                title = "LibreTV · 片源库（PacoZhou1）",
                                detail = "开源自建影视聚合站 LibreTV 同款源列表",
                                enabled = !busy,
                                onClick = { importUrl("LibreTV 片源", VideoSourceImporter.LIBRETV_URL) },
                            )
                            QuickImportRow(
                                title = "maccms-source-checker · 检测结果",
                                detail = "WDXwang 自动检测后的可用片源清单",
                                enabled = !busy,
                                onClick = { importUrl("maccms 检测片源", VideoSourceImporter.MACCMS_CHECKED_URL) },
                            )
                        }
                        if (busy) {
                            Row(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(Modifier.size(16.dp), color = SystemBlue, strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("正在下载并解析「$busyName」…", color = LabelSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                    item(key = "url") {
                        SourceSectionHeader(title = "从链接导入", trailing = "JSON")
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SourceInputField(
                                value = urlText,
                                onValueChange = { urlText = it },
                                placeholder = "粘贴片源清单 JSON 链接",
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Done,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            SourceActionButton(
                                text = "导入",
                                enabled = !busy,
                                onClick = {
                                    val u = urlText
                                    urlText = ""
                                    importUrl("自定义链接", u)
                                },
                            )
                        }
                    }
                    item(key = "actions") {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SourceCardButton(
                                icon = "doc.on.clipboard",
                                text = "粘贴 JSON 文本",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    pasteText = clipboard.getText()?.text.orEmpty()
                                    pasteOpen = true
                                },
                            )
                            SourceCardButton(
                                icon = "gearshape",
                                text = "TMDB 数据源设置",
                                modifier = Modifier.weight(1f),
                                onClick = onOpenTmdbSettings,
                            )
                        }
                    }
                    item(key = "manual") {
                        SourceSectionHeader(title = "手动添加片源", trailing = "苹果 CMS VOD 接口地址")
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SourceInputField(
                                value = manualName,
                                onValueChange = { manualName = it },
                                placeholder = "名称（如：我的片源）",
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SourceInputField(
                                    value = manualApi,
                                    onValueChange = { manualApi = it },
                                    placeholder = "https://example.com/api.php/provide/vod",
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                SourceActionButton(
                                    text = "添加",
                                    enabled = !busy,
                                    onClick = {
                                        val source = VideoSourceImporter.manual(manualName, manualApi)
                                        if (source == null) {
                                            notify("请填写以 http 开头的接口地址")
                                        } else {
                                            scope.launch {
                                                val added = store.addImported(listOf(source))
                                                if (added > 0) {
                                                    manualName = ""
                                                    manualApi = ""
                                                    notify("已添加片源")
                                                } else {
                                                    notify("这个片源已经存在")
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                    item(key = "list-header") {
                        SourceSectionHeader(
                            title = "已导入片源",
                            trailing = "TMDB + ${sourceState.imported.size} 个",
                        )
                    }
                    item(key = "tmdb") {
                        VideoSourceRow(
                            source = sourceState.tmdb,
                            subtitle = "内置在线影视元数据，可在「TMDB 数据源设置」切换官方 / 代理",
                            isCurrent = sourceState.selectedId == VideoSourceIds.TMDB,
                            onDelete = null,
                        )
                    }
                    if (sourceState.imported.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                text = "还没有导入片源，只有 TMDB 一项可用。可从上方的「一键导入」或「从链接导入」添加苹果 CMS 片源。",
                                color = LabelSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SurfaceElevated)
                                    .padding(14.dp),
                            )
                        }
                    } else {
                        items(sourceState.imported.size, key = { "source-${sourceState.imported[it].id}" }) { index ->
                            val source = sourceState.imported[index]
                            VideoSourceRow(
                                source = source,
                                subtitle = source.api,
                                isCurrent = sourceState.selectedId == source.id,
                                onDelete = {
                                    scope.launch {
                                        store.removeSource(source.id)
                                        notify("已删除片源：${source.name}")
                                    }
                                },
                            )
                        }
                    }
                }
            }
        },
        overlayContent = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VideoGlassIconButton(
                    systemName = "chevron.backward",
                    contentDescription = "返回",
                    onClick = onBack,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "片源管理",
                    color = LabelPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
            }
        },
    )

    if (pasteOpen) {
        OrbisDialog(
            onDismissRequest = { if (!busy) pasteOpen = false },
            containerColor = SurfaceElevated,
            title = { Text("粘贴片源 JSON", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        "支持 LibreTV / TVBox / checked_sources / 裸数组，也支持单个 {\"name\":\"...\",\"api\":\"...\"}。",
                        color = LabelSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(190.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(PureBlack)
                            .padding(10.dp),
                    ) {
                        if (pasteText.isEmpty()) {
                            Text("在这里粘贴片源 JSON 文本", color = LabelTertiary, fontSize = 13.sp)
                        }
                        BasicTextField(
                            value = pasteText,
                            onValueChange = { pasteText = it },
                            textStyle = TextStyle(color = LabelPrimary, fontSize = 12.sp, lineHeight = 18.sp),
                            cursorBrush = SolidColor(SystemBlue),
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        if (pasteText.isBlank()) {
                            notify("请先粘贴片源 JSON 文本")
                        } else {
                            importText(pasteText, "粘贴 JSON")
                            pasteText = ""
                            pasteOpen = false
                        }
                    },
                ) { Text("导入", color = SystemBlue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { pasteOpen = false }) {
                    Text("取消", color = LabelSecondary, fontSize = 15.sp)
                }
            },
        )
    }
}

@Composable
private fun SourceIntroCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceElevated)
            .padding(12.dp),
    ) {
        Text("关于影视源", color = LabelPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(5.dp))
        Text(
            "支持苹果 CMS VOD 协议。可导入 LibreTV SourceList（sources）、TVBox 配置（sites / api_site）、maccms-source-checker 检测结果（results）或裸 JSON 数组。解析时自动优先 m3u8 线路。",
            color = LabelSecondary,
            fontSize = 12.sp,
            lineHeight = 18.sp,
        )
    }
}

@Composable
private fun SourceSectionHeader(title: String, trailing: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = LabelPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Text(trailing, color = LabelSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun QuickImportRow(
    title: String,
    detail: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceElevated)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = LabelPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(detail, color = LabelSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        SfIcon(systemName = "arrow.down.circle", contentDescription = "导入", tint = SystemBlue, size = 22.dp)
    }
}

@Composable
private fun SourceInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(placeholder, color = LabelTertiary, fontSize = 12.sp, maxLines = 1)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = LabelPrimary, fontSize = 13.sp),
            cursorBrush = SolidColor(SystemBlue),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SourceActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) SystemBlue else SystemBlue.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = LabelPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SourceCardButton(
    icon: String,
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceElevated)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        SfIcon(systemName = icon, contentDescription = null, tint = LabelSecondary, size = 16.dp)
        Spacer(Modifier.width(6.dp))
        Text(text, color = LabelPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun VideoSourceRow(
    source: VideoSource,
    subtitle: String,
    isCurrent: Boolean,
    onDelete: (() -> Unit)?,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceElevated)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = source.name,
                    color = LabelPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = source.group.ifBlank { "导入" },
                    color = SystemBlue,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(SystemBlue.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                if (isCurrent) {
                    Spacer(Modifier.width(6.dp))
                    SfIcon(systemName = "checkmark", contentDescription = "当前源", tint = SystemBlue, size = 14.dp)
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = LabelSecondary, fontSize = 10.sp, lineHeight = 14.sp, maxLines = 2)
        }
        if (onDelete != null) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(systemName = "trash", contentDescription = "删除片源", tint = SystemRed, size = 17.dp)
            }
        }
    }
}
