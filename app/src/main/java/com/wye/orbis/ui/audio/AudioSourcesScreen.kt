package com.wye.orbis.ui.audio

import com.wye.orbis.ui.components.frostedScroll

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import com.wye.orbis.ui.components.OrbisDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.audio.MusicSourceConfig
import com.wye.orbis.data.audio.MusicSourceParser
import com.wye.orbis.data.audio.MusicSourceStore
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisIconButton
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.theme.SystemRed
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 音源管理页：
 * - 列表：已导入音源名称 / 版本 / 启用开关 / 删除；
 * - 右上 + 号导入：文件导入（JSON）、链接导入（JSON 地址）、扫码导入（占位，后续接入）；
 * - 导入后立即解析校验格式，失败给出错误提示不崩溃，不内置任何音源、不保存 cookie。
 */
@Composable
fun AudioSourcesScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val store = remember { app.container.musicSourceStore }
    val sources by store.sources.collectAsStateWithLifecycle(initialValue = emptyList())
    val account = app.container.musicRepository.account
    val signedInIds by account.signedInIds.collectAsStateWithLifecycle()
    val accountNames by account.accountNames.collectAsStateWithLifecycle()
    var selectedAccount by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    sources.find { it.id == selectedAccount && it.enabled }?.let { source ->
        MusicAccountDialog(source, account) { selectedAccount = null }
    }
    val scope = rememberCoroutineScope()
    val http = remember {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    var banner by remember { mutableStateOf<String?>(null) }
    var bannerIsError by remember { mutableStateOf(false) }
    var showMethodDialog by remember { mutableStateOf(false) }
    var showLinkDialog by remember { mutableStateOf(false) }
    var linkInput by remember { mutableStateOf("") }
    var linkError by remember { mutableStateOf<String?>(null) }
    var linkImporting by remember { mutableStateOf(false) }
    var scanNotice by remember { mutableStateOf(false) }

    suspend fun importText(text: String): Result<MusicSourceConfig> {
        val parsed = MusicSourceParser.parse(text)
        parsed.onSuccess { config ->
            val replaced = store.upsert(config)
            app.container.musicRepository.account.check(store.snapshot())
            bannerIsError = false
            banner = (if (replaced) "已更新音源：" else "已导入音源：") + "${config.name} v${config.version}"
        }.onFailure { err ->
            bannerIsError = true
            banner = "导入失败：${err.message ?: "格式不正确"}"
        }
        return parsed
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val read = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                        val buf = ByteArray(256 * 1024 + 1)
                        var total = 0
                        while (total < buf.size) {
                            val n = stream.read(buf, total, buf.size - total)
                            if (n <= 0) break
                            total += n
                        }
                        if (total > 256 * 1024) throw IllegalStateException("文件超过 256KB")
                        buf.copyOf(total)
                    } ?: throw IllegalStateException("无法打开所选文件")
                    bytes.toString(Charsets.UTF_8)
                }
            }
            read.onSuccess { importText(it) }
                .onFailure {
                    bannerIsError = true
                    banner = "读取文件失败：${it.message ?: "未知错误"}"
                }
        }
    }

    OrbisGlassPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlack)
                .navigationBarsPadding(),
        ) {
            OrbisTopBar(
                title = "音源管理",
                onBack = onBack,
                actions = {
                    AudioGlassIconButton(
                        systemName = "plus",
                        contentDescription = "导入音源",
                        onClick = { showMethodDialog = true },
                    )
                    Spacer(Modifier.width(8.dp))
                    OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
                },
            )

            banner?.let { text ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(top = 6.dp, bottom = 4.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceElevated)
                        .border(
                            1.dp,
                            if (bannerIsError) SystemRed.copy(alpha = 0.55f) else SystemBlue.copy(alpha = 0.45f),
                            RoundedCornerShape(12.dp),
                        )
                        .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = text,
                        color = LabelPrimary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        modifier = Modifier.size(32.dp).clip(CircleShape).clickable { banner = null },
                        contentAlignment = Alignment.Center,
                    ) {
                        SfIcon(systemName = "xmark.circle.fill", contentDescription = "关闭提示", tint = LabelSecondary, size = 16.dp)
                    }
                }
            }

            if (sources.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(SurfaceElevated),
                        contentAlignment = Alignment.Center,
                    ) {
                        SfIcon(systemName = "music.note", contentDescription = null, tint = LabelSecondary, size = 26.dp)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("还没有导入音源", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "点右上角 + 从文件或链接导入音源 JSON。\n需要包含 name、version、baseUrl 与 endpoints（search / playlists / playUrl / lyrics）。",
                        color = LabelSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Spacer(Modifier.height(24.dp))
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .frostedScroll()
                        .padding(horizontal = 20.dp)
                        .padding(top = 8.dp, bottom = 32.dp),
                ) {
                    Text(
                        text = "已导入 ${sources.size} 个音源 · 关闭开关可临时停用",
                        color = LabelSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                    sources.forEach { source ->
                        SourceRow(
                            source = source,
                            onToggle = { enabled ->
                                scope.launch {
                                    store.setEnabled(source.id, enabled)
                                    app.container.musicRepository.account.check(store.snapshot())
                                }
                            },
                            onDelete = {
                                scope.launch {
                                    store.delete(source.id)
                                    app.container.musicRepository.account.check(store.snapshot())
                                    bannerIsError = false
                                    banner = "已删除音源：${source.name}"
                                }
                            },
                        )
                        if (source.enabled) {
                            val hasAuth = source.oauth != null || source.qrLogin != null
                            val isSigned = source.id in signedInIds
                            val label = when {
                                isSigned -> "已登录 · ${accountNames[source.id] ?: source.name}"
                                hasAuth -> "登录 · ${source.name}"
                                else -> "此音源未提供登录接口"
                            }
                            Row(
                                Modifier.fillMaxWidth()
                                    .padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 8.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(SurfaceElevated)
                                    .border(.7.dp, if (isSigned) SystemBlue.copy(.38f) else com.wye.orbis.ui.theme.Separator, RoundedCornerShape(14.dp))
                                    .then(if (hasAuth || isSigned) Modifier.clickable { selectedAccount = source.id } else Modifier)
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SfIcon("person", null, tint = if (isSigned) SystemBlue else LabelSecondary, size = 17.dp)
                                Spacer(Modifier.width(9.dp))
                                Text(label, color = if (isSigned) SystemBlue else if (hasAuth) LabelPrimary else LabelSecondary,
                                    fontSize = 13.sp, fontWeight = if (isSigned) FontWeight.Medium else FontWeight.Normal,
                                    maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                if (hasAuth || isSigned) {
                                    SfIcon("chevron.right", null, tint = LabelSecondary, size = 11.dp)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                }
            }
        }
    }

    // 导入方式选择
    if (showMethodDialog) {
        OrbisDialog(
            onDismissRequest = { showMethodDialog = false },
            containerColor = SurfaceElevated,
            title = { Text("导入音源", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    ImportMethodRow(
                        symbolName = "folder",
                        title = "从文件导入",
                        subtitle = "选择本地 JSON 音源描述文件",
                        enabled = true,
                        onClick = {
                            showMethodDialog = false
                            runCatching { filePicker.launch(arrayOf("*/*")) }.onFailure {
                                bannerIsError = true
                                banner = "无法打开文件选择器：${it.message ?: "未知错误"}"
                            }
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    ImportMethodRow(
                        symbolName = "link",
                        title = "从链接导入",
                        subtitle = "输入 http(s) 链接获取 JSON 内容",
                        enabled = true,
                        onClick = {
                            showMethodDialog = false
                            linkError = null
                            showLinkDialog = true
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    ImportMethodRow(
                        symbolName = "qrcode.viewfinder",
                        title = "扫码导入",
                        subtitle = "暂未开放，后续版本接入",
                        enabled = false,
                        onClick = {
                            showMethodDialog = false
                            scanNotice = true
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showMethodDialog = false }) {
                    Text("取消", color = LabelSecondary, fontSize = 15.sp)
                }
            },
        )
    }

    // 链接导入
    if (showLinkDialog) {
        OrbisDialog(
            onDismissRequest = { if (!linkImporting) showLinkDialog = false },
            containerColor = SurfaceElevated,
            title = { Text("从链接导入", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column {
                    Text(
                        "粘贴指向音源 JSON 文件的链接（http/https）",
                        color = LabelSecondary,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceElevated)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        BasicTextField(
                            value = linkInput,
                            onValueChange = { if (!linkImporting) { linkInput = it; linkError = null } },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !linkImporting,
                            singleLine = true,
                            textStyle = TextStyle(color = LabelPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(SystemBlue),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.CenterStart) {
                                    if (linkInput.isEmpty()) {
                                        Text("https://example.com/source.json", color = LabelSecondary.copy(alpha = 0.65f), fontSize = 14.sp)
                                    }
                                    inner()
                                }
                            },
                        )
                    }
                    linkError?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        Text(err, color = LabelPrimary, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                    if (linkImporting) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(15.dp), color = SystemBlue, strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("正在获取并校验音源…", color = LabelSecondary, fontSize = 12.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !linkImporting,
                    onClick = {
                        val url = linkInput.trim()
                        if (!url.startsWith("http://") && !url.startsWith("https://")) {
                            linkError = "链接需以 http:// 或 https:// 开头"
                            return@TextButton
                        }
                        linkImporting = true
                        linkError = null
                        scope.launch {
                            val fetched = withContext(Dispatchers.IO) {
                                runCatching {
                                    val request = Request.Builder().url(url).get().build()
                                    http.newCall(request).execute().use { resp ->
                                        if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                                        val body = resp.body?.string().orEmpty()
                                        if (body.length > 256 * 1024) throw IllegalStateException("内容超过 256KB")
                                        body
                                    }
                                }
                            }
                            linkImporting = false
                            fetched.onSuccess { text ->
                                // 先校验格式，再入列；解析失败留在弹窗内提示
                                val parsed = MusicSourceParser.parse(text)
                                parsed.onSuccess { config ->
                                    val replaced = store.upsert(config)
                                    app.container.musicRepository.account.check(store.snapshot())
                                    bannerIsError = false
                                    banner = (if (replaced) "已更新音源：" else "已导入音源：") + "${config.name} v${config.version}"
                                    showLinkDialog = false
                                    linkInput = ""
                                }.onFailure { err ->
                                    linkError = "格式校验失败：${err.message ?: "内容不正确"}"
                                }
                            }.onFailure { err ->
                                linkError = "获取失败：${err.message ?: "网络错误"}"
                            }
                        }
                    },
                ) {
                    Text(if (linkImporting) "导入中…" else "导入", color = if (linkImporting) LabelSecondary else SystemBlue, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(enabled = !linkImporting, onClick = { showLinkDialog = false }) {
                    Text("取消", color = LabelSecondary, fontSize = 15.sp)
                }
            },
        )
    }

    if (scanNotice) {
        OrbisDialog(
            onDismissRequest = { scanNotice = false },
            containerColor = SurfaceElevated,
            title = { Text("扫码导入暂未开放", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("当前版本先支持文件导入与链接导入，扫码导入入口已预留，后续版本接入。", color = LabelSecondary, fontSize = 14.sp, lineHeight = 20.sp) },
            confirmButton = {
                TextButton(onClick = { scanNotice = false }) {
                    Text("知道了", color = SystemBlue, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            },
        )
    }
}

@Composable
private fun ImportMethodRow(
    symbolName: String,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) SurfaceElevated else SurfaceElevated.copy(alpha = 0.5f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(systemName = symbolName, contentDescription = null, tint = if (enabled) SystemBlue else LabelSecondary, size = 19.dp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) LabelPrimary else LabelSecondary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = LabelSecondary, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        }
        if (enabled) {
            SfIcon(systemName = "chevron.right", contentDescription = null, tint = LabelSecondary, size = 11.dp)
        }
    }
}

@Composable
private fun SourceRow(
    source: MusicSourceConfig,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceElevated)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = source.name,
                    color = LabelPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "v${source.version} · ${if (source.enabled) "已启用" else "已停用"}",
                    color = LabelSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            Switch(
                checked = source.enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = LabelPrimary,
                    checkedTrackColor = SystemBlue,
                    checkedBorderColor = SystemBlue,
                    uncheckedThumbColor = LabelSecondary,
                    uncheckedTrackColor = LabelPrimary.copy(alpha = 0.12f),
                    uncheckedBorderColor = LabelSecondary.copy(alpha = 0.5f),
                ),
            )
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(systemName = "trash", contentDescription = "删除音源", tint = LabelSecondary, size = 17.dp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = source.baseUrl,
            color = LabelSecondary.copy(alpha = 0.85f),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "接口：搜索 / 歌单 / 播放地址 / 歌词",
            color = LabelSecondary.copy(alpha = 0.85f),
            fontSize = 11.sp,
        )
    }
}
