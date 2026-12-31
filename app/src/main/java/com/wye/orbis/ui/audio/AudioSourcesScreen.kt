package com.wye.orbis.ui.audio

import com.wye.netease.NetEase

import com.wye.orbis.ui.components.scrollEdge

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
import com.wye.orbis.plugin.ui.PluginSourcesSection
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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

/** 管理预装插件与 JSON 音源。账号网页会话由对应插件隔离管理。 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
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
    val signedIn by account.signedIn.collectAsStateWithLifecycle()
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
    val cloud = rememberCloudAccount()
    val library by store.personal.collectAsStateWithLifecycle(initialValue = null)
    var pending by remember { mutableStateOf<CloudAction?>(null) }
    pending?.let { action ->
        val removing = action == CloudAction.Remove
        OrbisDialog(onDismissRequest = { pending = null }, containerColor = SurfaceElevated,
            title = { Text(if (removing) "移除网易云音乐？" else "退出网易云音乐？") },
            text = { Text("会清除此设备的登录状态和同步的歌单列表。云端歌单不受影响。") },
            confirmButton = { TextButton({ pending = null; cloud(action) }) {
                Text(if (removing) "移除" else "退出", color = SystemRed)
            } },
            dismissButton = { TextButton({ pending = null }) { Text("取消") } })
    }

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

            val pluginSourceConfigs by app.container.pluginBridge.sourceConfigs.collectAsStateWithLifecycle(initialValue = emptyList())
            val pluginNeteaseActive = pluginSourceConfigs.any { it.enabled && it.id == app.container.pluginBridge.netEaseSourceId }
            val httpSources = if (pluginNeteaseActive) sources.filterNot { it.id == NetEase.ID } else sources

            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .scrollEdge {
                        if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else Int.MAX_VALUE
                    }
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp),
            ) {
                item(key = "meilox_plugin_section") {
                    com.wye.orbis.plugin.ui.PluginSourcesSection(
                        onBanner = { msg, isErr -> banner = msg; bannerIsError = isErr },
                    )
                    Spacer(Modifier.height(22.dp))
                    Text(
                        text = "JSON 音源（${httpSources.size}）· 关闭开关可临时停用",
                        color = LabelSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
                if (httpSources.isEmpty()) {
                    item(key = "json_empty_hint") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(SurfaceElevated)
                                .padding(16.dp),
                        ) {
                            Text("尚未导入其它 JSON 音源", color = LabelPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("可从插件市场安装网易云音乐，或导入自定义 JSON 音源。", color = LabelSecondary, fontSize = 12.sp)
                            Spacer(Modifier.height(6.dp))
                            TextButton({ showMethodDialog = true }) { Text("打开导入菜单") }
                        }
                    }
                } else {
                    items(httpSources, key = { it.id }) { source ->
                        Column(Modifier.fillMaxWidth()) {
                            SourceRow(
                                source = source,
                                onToggle = { enabled ->
                                    scope.launch {
                                        store.setEnabled(source.id, enabled)
                                        app.container.musicRepository.account.check(store.snapshot())
                                    }
                                },
                                onDelete = {
                                    if (source.id == NetEase.ID) pending = CloudAction.Remove
                                    else scope.launch {
                                        store.delete(source.id)
                                        app.container.musicRepository.account.check(store.snapshot())
                                        bannerIsError = false
                                        banner = "已删除音源：${source.name}"
                                    }
                                },
                            )
                            if (source.enabled) {
                                if (source.id == NetEase.ID) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        TextButton({ cloud(CloudAction.Sync) }, Modifier.weight(1f)) {
                                            Text(library?.let { "${it.name} · 同步歌单" } ?: "登录网易云音乐并同步歌单",
                                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        }
                                        TextButton({ pending = CloudAction.Logout }) {
                                            Text(if (library == null) "清除会话" else "退出登录", color = LabelSecondary)
                                        }
                                    }
                                } else if (source.oauth != null || source.qrLogin != null) {
                                    androidx.compose.material3.TextButton({ selectedAccount = source.id }) {
                                        Text(if (signedIn == source.id) "已登录 · 管理账号" else "登录 · ${source.name}")
                                    }
                                } else Text("此音源未提供登录接口", color = LabelSecondary, fontSize = 13.sp,
                                    modifier = Modifier.padding(10.dp))
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                    }
                }
                item(key = "bottom_space") { Spacer(Modifier.height(32.dp)) }
            }
        }
    }

    if (showMethodDialog) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showMethodDialog = false }, containerColor = PureBlack,
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
                Text("插件市场", fontWeight = FontWeight.Bold, fontSize = 24.sp, color = LabelPrimary)
                Spacer(Modifier.height(16.dp))
                val installed = sources.any { it.id == NetEase.ID }
                ImportMethodRow("music.note", "网易云音乐",
                    if (installed) "已安装" else "安装 · 搜索、精选歌单、官网账号同步",
                    enabled = !installed, onClick = {
                        scope.launch { store.installNetEase(); showMethodDialog = false }
                    })
                Text("自定义音源", Modifier.padding(vertical = 14.dp), color = LabelSecondary)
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
            }
        }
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
                    checkedThumbColor = androidx.compose.ui.graphics.Color.White,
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
            text = if (source.id == NetEase.ID) "预装插件 · 网易云音乐官网登录" else source.baseUrl,
            color = LabelSecondary.copy(alpha = 0.85f),
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "搜索 · 歌单 · 播放 · 歌词",
            color = LabelSecondary.copy(alpha = 0.85f),
            fontSize = 11.sp,
        )
    }
}
