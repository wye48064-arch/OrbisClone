package com.wye.orbis.plugin.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.ljyh.mei.source.api.MusicProvider
import com.ljyh.mei.source.api.SourceAccount
import com.ljyh.mei.source.api.SourceErrorCode
import com.ljyh.mei.source.api.SourceException
import com.ljyh.mei.source.api.SourcePlaylist
import com.ljyh.mei.source.api.SourceStatus
import com.ljyh.mei.source.script.InstalledPlugin
import com.ljyh.mei.source.script.PluginManifest
import com.ljyh.mei.source.update.CompatibilityMarketEntry
import com.ljyh.mei.source.update.SourceMarketItem
import com.ljyh.mei.source.update.SourceUpdateState
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.audio.MusicTrack
import com.wye.orbis.plugin.OrbisPluginHost
import com.wye.orbis.plugin.PluginMusicBridge
import com.wye.orbis.ui.components.OrbisDialog
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.theme.SystemRed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale

internal data class PendingPluginInstall(
    val manifest: PluginManifest,
    val onConfirm: suspend (Map<String, String>) -> String?,
    val onCancel: suspend () -> Unit,
)

/** 音源管理页内的 MeiloX 插件专区：插件卡片、市场、文件/链接导入、权限审查、账号与歌单入口。 */
@Composable
internal fun PluginSourcesSection(onBanner: (String, Boolean) -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val host = app.container.pluginHost
    val bridge = app.container.pluginBridge
    val scope = rememberCoroutineScope()

    val installed by host.installed.collectAsState(initial = emptyList())
    val loading by host.loading.collectAsState(initial = false)
    val ready by host.ready.collectAsState(initial = false)
    val startupError by host.startupError.collectAsState(initial = null)

    var reviewTarget by remember { mutableStateOf<PendingPluginInstall?>(null) }
    var reviewBusy by remember { mutableStateOf(false) }
    var showMarket by remember { mutableStateOf(false) }
    var showLinkInstall by remember { mutableStateOf(false) }
    var linkInput by remember { mutableStateOf("") }
    var linkBusy by remember { mutableStateOf(false) }

    var accountPlugin by remember { mutableStateOf<InstalledPlugin?>(null) }
    var managePlugin by remember { mutableStateOf<InstalledPlugin?>(null) }
    var playlistPlugin by remember { mutableStateOf<InstalledPlugin?>(null) }
    var deleteTarget by remember { mutableStateOf<InstalledPlugin?>(null) }

    LaunchedEffect(Unit) { host.ensureStartedAsync() }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            reviewBusy = true
            val prep = runCatching {
                withContext(Dispatchers.IO) { host.pluginManager.inspectFile(uri) }
            }.getOrElse { e ->
                if (e is CancellationException) throw e
                reviewBusy = false
                onBanner("插件包解析失败：${shortMsg(e)}", true)
                return@launch
            }
            reviewBusy = false
            reviewTarget = PendingPluginInstall(
                manifest = prep.manifest,
                onConfirm = { cfg ->
                    withContext(Dispatchers.IO) {
                        val installedItem = host.pluginManager.install(prep, true)
                        if (cfg.isNotEmpty()) host.pluginManager.configure(installedItem.manifest.id, cfg)
                        bridge.notifySessionChanged()
                        null
                    }
                },
                onCancel = { withContext(Dispatchers.IO) { runCatching { host.pluginManager.discardPrepared(prep) } } },
            )
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("MeiloX 插件", color = LabelPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (loading) {
                CircularProgressIndicator(Modifier.size(14.dp), color = SystemBlue, strokeWidth = 2.dp)
                Spacer(Modifier.width(6.dp))
            }
            Text(if (installed.isEmpty()) "暂无已安装插件" else "已安装 ${installed.size} 个", color = LabelSecondary, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillAction("插件市场", Modifier.weight(1f), enabled = !reviewBusy) { showMarket = true }
            PillAction(if (reviewBusy) "解析中…" else "导入插件", Modifier.weight(1f), enabled = !reviewBusy) {
                runCatching { importLauncher.launch(arrayOf("*/*")) }
                    .onFailure { onBanner("无法打开文件选择器：${it.message ?: ""}", true) }
            }
            PillAction("链接安装", Modifier.weight(1f), enabled = !reviewBusy) {
                linkInput = ""
                showLinkInstall = true
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "支持 .meisource 插件包与兼容脚本（.js）；安装前会逐项审查权限与域名。",
            color = LabelSecondary.copy(alpha = 0.85f), fontSize = 11.sp, lineHeight = 16.sp,
        )

        if (!host.runtimeSupported && ready) {
            Spacer(Modifier.height(8.dp))
            Text("当前设备不支持插件脚本运行时", color = SystemRed, fontSize = 12.sp)
        }

        Spacer(Modifier.height(12.dp))
        installed.forEach { p ->
            PluginCard(
                plugin = p,
                onToggle = { enable ->
                    scope.launch {
                        val err = runCatching {
                            withContext(Dispatchers.IO) { host.pluginManager.setEnabled(p.manifest.id, enable) }
                            null
                        }.exceptionOrNull()
                        bridge.notifySessionChanged()
                        onBanner(if (err == null) "${p.manifest.name} 已${if (enable) "启用" else "停用"}" else "操作失败：${shortMsg(err)}", err != null)
                    }
                },
                onAccount = { accountPlugin = p },
                onPlaylists = { playlistPlugin = p },
                onManage = { managePlugin = p },
            )
            Spacer(Modifier.height(10.dp))
        }

        startupError?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(4.dp))
            Text("插件加载提示：$it", color = LabelSecondary, fontSize = 11.sp)
        }
    }

    if (showMarket) {
        PluginMarketDialog(
            host = host,
            onDismiss = { showMarket = false },
            onRequestReview = { review -> reviewTarget = review },
            onBanner = onBanner,
        )
    }

    if (showLinkInstall) {
        OrbisDialog(
            onDismissRequest = { if (!linkBusy) showLinkInstall = false },
            containerColor = SurfaceElevated,
            title = { Text("从链接安装插件", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    Text("输入 .meisource 插件包或受支持兼容脚本的直链（https）。下载后会先进行权限审查。", color = LabelSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                    Spacer(Modifier.height(10.dp))
                    DarkInput(value = linkInput, onValueChange = { linkInput = it }, placeholder = "https://example.com/source.meisource", enabled = !linkBusy)
                    if (linkBusy) {
                        Spacer(Modifier.height(10.dp))
                        Text("正在下载并校验插件包…", color = SystemBlue, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = !linkBusy, onClick = {
                    val url = linkInput.trim()
                    if (!url.startsWith("https://") && !url.startsWith("http://")) {
                        onBanner("请输入 http(s) 链接", true)
                        return@TextButton
                    }
                    scope.launch {
                        linkBusy = true
                        val res = runCatching { withContext(Dispatchers.IO) { host.pluginManager.inspectLink(url) } }
                        linkBusy = false
                        res.onSuccess { prep ->
                            showLinkInstall = false
                            reviewTarget = PendingPluginInstall(
                                manifest = prep.manifest,
                                onConfirm = { cfg ->
                                    withContext(Dispatchers.IO) {
                                        val item = host.pluginManager.install(prep, true)
                                        if (cfg.isNotEmpty()) host.pluginManager.configure(item.manifest.id, cfg)
                                        bridge.notifySessionChanged()
                                        null
                                    }
                                },
                                onCancel = { withContext(Dispatchers.IO) { runCatching { host.pluginManager.discardPrepared(prep) } } },
                            )
                        }.onFailure { e ->
                            if (e is CancellationException) throw e
                            onBanner("链接导入失败：${shortMsg(e)}", true)
                        }
                    }
                }) { Text("下一步", color = SystemBlue) }
            },
            dismissButton = { TextButton(enabled = !linkBusy, onClick = { showLinkInstall = false }) { Text("取消", color = LabelSecondary) } },
        )
    }

    reviewTarget?.let { target ->
        PluginReviewDialog(
            target = target,
            busy = reviewBusy,
            onDismiss = {
                if (!reviewBusy) {
                    reviewTarget = null
                    scope.launch { runCatching { target.onCancel() } }
                }
            },
            onConfirm = { cfg ->
                if (!reviewBusy) scope.launch {
                    reviewBusy = true
                    try {
                        val err = target.onConfirm(cfg)
                        reviewTarget = null
                        onBanner(err ?: "插件 ${target.manifest.name} 安装成功", err != null)
                    } catch (c: CancellationException) { throw c } catch (e: Throwable) {
                        onBanner("安装失败：${shortMsg(e)}", true)
                    } finally { reviewBusy = false }
                }
            },
        )
    }

    accountPlugin?.let { p ->
        val live = installed.firstOrNull { it.manifest.id == p.manifest.id } ?: p
        PluginAccountDialog(
            host = host,
            bridge = bridge,
            plugin = live,
            onDismiss = { accountPlugin = null; bridge.notifySessionChanged() },
        )
    }
    managePlugin?.let { p ->
        val live = installed.firstOrNull { it.manifest.id == p.manifest.id } ?: p
        PluginManageDialog(
            host = host,
            bridge = bridge,
            plugin = live,
            onDismiss = { managePlugin = null },
            onRequestDelete = {
                managePlugin = null
                deleteTarget = live
            },
            onBanner = onBanner,
        )
    }
    playlistPlugin?.let { p ->
        val live = installed.firstOrNull { it.manifest.id == p.manifest.id } ?: p
        PluginPlaylistsDialog(
            host = host,
            bridge = bridge,
            plugin = live,
            onDismiss = { playlistPlugin = null },
        )
    }
    deleteTarget?.let { p ->
        OrbisDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = SurfaceElevated,
            title = { Text("卸载 ${p.manifest.name}？", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text("会删除插件包与本地加密配置、登录 Cookie。内置插件卸载后不会自动重装，可随时在插件市场重新安装。", color = LabelSecondary, fontSize = 13.sp, lineHeight = 19.sp) },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        val err = runCatching { withContext(Dispatchers.IO) { host.pluginManager.uninstall(p.manifest.id) } }.exceptionOrNull()
                        bridge.notifySessionChanged()
                        onBanner(if (err == null) "已卸载 ${p.manifest.name}" else "卸载失败：${shortMsg(err)}", err != null)
                    }
                }) { Text("卸载", color = SystemRed) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消", color = LabelSecondary) } },
        )
    }
}

@Composable
private fun PluginCard(
    plugin: InstalledPlugin,
    onToggle: (Boolean) -> Unit,
    onAccount: () -> Unit,
    onPlaylists: () -> Unit,
    onManage: () -> Unit,
) {
    val p = plugin.manifest.permissions
    val statusText = when (plugin.status) {
        SourceStatus.READY -> "运行正常"
        SourceStatus.DISABLED -> "已停用"
        SourceStatus.NEEDS_CONFIGURATION -> "需完成配置"
        SourceStatus.INCOMPATIBLE -> "版本不兼容"
        SourceStatus.FAILED -> "加载异常"
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SurfaceElevated).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(plugin.manifest.name, color = LabelPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text("v${plugin.manifest.version} · $statusText", color = if (plugin.status == SourceStatus.READY) SystemBlue else LabelSecondary, fontSize = 12.sp)
            }
            Switch(
                checked = plugin.enabled && plugin.status != SourceStatus.FAILED && plugin.status != SourceStatus.INCOMPATIBLE,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White, checkedTrackColor = SystemBlue, checkedBorderColor = SystemBlue,
                    uncheckedThumbColor = LabelSecondary, uncheckedTrackColor = LabelPrimary.copy(alpha = 0.12f), uncheckedBorderColor = LabelSecondary.copy(alpha = 0.5f),
                ),
            )
        }
        Spacer(Modifier.height(8.dp))
        val permSummary = buildList {
            add("网络 ${p.network.size} 域")
            if (p.nativeSdks.isNotEmpty()) add("原生组件")
            if (p.effects.isNotEmpty()) add("宿主能力 ${p.effects.size} 项")
            if (p.storage) add("本地存储")
        }.joinToString(" · ")
        Text(permSummary, color = LabelSecondary.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        plugin.diagnostic?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = SystemRed, fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = onAccount, modifier = Modifier.weight(1f)) { Text("账号", color = SystemBlue, fontSize = 13.sp) }
            TextButton(onClick = onPlaylists, modifier = Modifier.weight(1f)) { Text("歌单", color = SystemBlue, fontSize = 13.sp) }
            TextButton(onClick = onManage, modifier = Modifier.weight(1f)) { Text("管理", color = LabelPrimary, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun PillAction(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(22.dp))
            .background(if (enabled) SystemBlue.copy(alpha = 0.14f) else SurfaceElevated)
            .border(1.dp, SystemBlue.copy(alpha = if (enabled) 0.4f else 0.15f), RoundedCornerShape(22.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (enabled) SystemBlue else LabelSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DarkInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    isPassword: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(PureBlack.copy(alpha = 0.65f)).padding(horizontal = 12.dp, vertical = 11.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = TextStyle(color = LabelPrimary, fontSize = 14.sp),
            cursorBrush = SolidColor(SystemBlue),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(placeholder, color = LabelSecondary.copy(alpha = 0.6f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
            },
        )
    }
}

@Composable
private fun PluginReviewDialog(target: PendingPluginInstall, busy: Boolean, onDismiss: () -> Unit, onConfirm: (Map<String, String>) -> Unit) {
    val m = target.manifest
    val configInputs = remember(m.id) { mutableStateOf(m.config.associate { it.key to "" }) }
    var expandedDomains by remember { mutableStateOf(false) }
    OrbisDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = { Text("安装权限审查", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(PureBlack.copy(alpha = 0.55f)).padding(12.dp)) {
                    Text(m.name, color = LabelPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("作者：${m.author.ifBlank { "未知" }}  ·  v${m.version}  ·  包名 ${m.id}", color = LabelSecondary, fontSize = 11.sp, lineHeight = 16.sp)
                }
                Text("网络访问（${m.permissions.network.size} 个域名）", color = LabelPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                if (m.permissions.network.isEmpty()) {
                    Text("无网络权限", color = LabelSecondary, fontSize = 12.sp)
                } else {
                    val shown = if (expandedDomains) m.permissions.network else m.permissions.network.take(5)
                    Text(shown.joinToString("\n"), color = LabelSecondary, fontSize = 12.sp, lineHeight = 18.sp)
                    if (m.permissions.network.size > 5) {
                        TextButton(onClick = { expandedDomains = !expandedDomains }) {
                            Text(if (expandedDomains) "收起" else "展开全部 ${m.permissions.network.size} 个域名", color = SystemBlue, fontSize = 12.sp)
                        }
                    }
                }
                if (m.permissions.nativeSdks.isNotEmpty()) {
                    Text("原生组件 SDK：${m.permissions.nativeSdks.joinToString(", ")}", color = LabelPrimary, fontSize = 12.sp, lineHeight = 18.sp)
                }
                if (m.permissions.effects.isNotEmpty()) {
                    Text("宿主能力：${m.permissions.effects.joinToString(", ")}", color = LabelSecondary, fontSize = 12.sp, lineHeight = 18.sp)
                }
                Text("本地加密存储：${if (m.permissions.storage) "允许（用于保存会话与配置）" else "不申请"}", color = LabelSecondary, fontSize = 12.sp)
                if (m.config.isNotEmpty()) {
                    Text("插件配置项（安装时一并保存）：", color = LabelPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    m.config.forEach { field ->
                        Text(field.label + (if (field.required) " *" else ""), color = LabelSecondary, fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        DarkInput(
                            value = configInputs.value[field.key].orEmpty(),
                            onValueChange = { configInputs.value = configInputs.value + (field.key to it) },
                            placeholder = field.label,
                            isPassword = field.secret,
                            enabled = !busy,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                val nonBlank = configInputs.value.filterValues { it.isNotBlank() }
                onConfirm(nonBlank)
            }) {
                if (busy) CircularProgressIndicator(Modifier.size(16.dp), color = SystemBlue, strokeWidth = 2.dp)
                else Text("同意并安装", color = SystemBlue)
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消", color = LabelSecondary) } },
    )
}

@Composable
internal fun PluginMarketDialog(
    host: OrbisPluginHost,
    onDismiss: () -> Unit,
    onRequestReview: (PendingPluginInstall) -> Unit,
    onBanner: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bridge = (context.applicationContext as OrbisApplication).container.pluginBridge
    var tab by remember { mutableIntStateOf(0) }
    val state by host.updateManager.state.collectAsState(initial = com.ljyh.mei.source.update.SourceUpdateState())
    var compatItems by remember { mutableStateOf<List<CompatibilityMarketEntry>>(emptyList()) }
    var compatLoading by remember { mutableStateOf(false) }
    var itemBusyKey by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        compatItems = withContext(Dispatchers.IO) { runCatching { host.compatibilityMarket.bundled() }.getOrDefault(emptyList()) }
        scope.launch(Dispatchers.IO) {
            runCatching { host.updateManager.refreshMarket() }
        }
    }
    LaunchedEffect(tab) {
        if (tab == 1) {
            compatLoading = true
            val online = withContext(Dispatchers.IO) { runCatching { host.compatibilityMarket.refresh() }.getOrNull() }
            if (!online.isNullOrEmpty()) compatItems = online
            compatLoading = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(Modifier.fillMaxSize().background(PureBlack).navigationBarsPadding()) {
            OrbisTopBar(
                title = "插件市场",
                onBack = onDismiss,
                actions = {
                    if (state.checking || compatLoading) CircularProgressIndicator(Modifier.size(18.dp), color = SystemBlue, strokeWidth = 2.dp)
                    TextButton(onClick = {
                        scope.launch(Dispatchers.IO) {
                            runCatching { host.updateManager.refreshMarket() }
                            compatItems = runCatching { host.compatibilityMarket.refresh() }.getOrNull() ?: compatItems
                        }
                    }) { Text("刷新", color = SystemBlue, fontSize = 14.sp) }
                },
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillAction("官方市场", Modifier.weight(1f)) { tab = 0 }
                PillAction("兼容音源库", Modifier.weight(1f)) { tab = 1 }
            }

            if (tab == 0) {
                state.message?.takeIf { it.isNotBlank() }?.let {
                    Text(it, color = LabelSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                }
                if (state.items.isEmpty() && !state.checking) {
                    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("官方市场暂未获取到条目", color = LabelPrimary, fontSize = 15.sp)
                            Spacer(Modifier.height(8.dp))
                            Text("可点击右上角刷新重试，或切换到「兼容音源库」，也可以通过音源管理页导入本地 .meisource。", color = LabelSecondary, fontSize = 12.sp)
                        }
                    }
                } else {
                    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.items, key = { it.entry.packageId }) { item ->
                            val e = item.entry
                            val busy = state.busyPackageId == e.packageId || itemBusyKey == e.packageId
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SurfaceElevated).padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(e.name, color = LabelPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                        Text("v${e.version} · ${if (item.trustedOrigin) "官方来源" else e.repository}", color = LabelSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (item.installedVersion != null) {
                                            Text("已安装 v${item.installedVersion}", color = SystemBlue, fontSize = 11.sp)
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    OutlinedButton(
                                        enabled = !busy && itemBusyKey == null,
                                        onClick = {
                                            itemBusyKey = e.packageId
                                            scope.launch {
                                                try {
                                                    val prep = withContext(Dispatchers.IO) {
                                                        if (item.installedVersion != null) host.updateManager.prepareUpdate(e.packageId)
                                                        else host.updateManager.prepareMarketInstall(e.packageId)
                                                    }
                                                    onDismiss()
                                                    onRequestReview(
                                                        PendingPluginInstall(
                                                            manifest = prep.plugin.manifest,
                                                            onConfirm = { cfg ->
                                                                withContext(Dispatchers.IO) {
                                                                    val ins = host.updateManager.installReviewed(prep)
                                                                    if (cfg.isNotEmpty()) host.pluginManager.configure(ins.manifest.id, cfg)
                                                                    bridge.notifySessionChanged()
                                                                    null
                                                                }
                                                            },
                                                            onCancel = { withContext(Dispatchers.IO) { runCatching { host.updateManager.discardPrepared(prep) } } },
                                                        ),
                                                    )
                                                } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                                    onBanner("准备插件失败：${shortMsg(t)}", true)
                                                } finally { itemBusyKey = null }
                                            }
                                        },
                                    ) {
                                        Text(if (busy) "准备中…" else if (item.installedVersion == null) "安装" else if (item.updateAvailable) "更新" else "重装", color = SystemBlue, fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(compatItems, key = { "${it.repository}:${it.id}" }) { entry ->
                        val key = "compat:${entry.id}"
                        val busy = itemBusyKey != null
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SurfaceElevated).padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.name, color = LabelPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    Text("v${entry.version} · ${entry.format} · ${entry.path}", color = LabelSecondary, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Spacer(Modifier.width(8.dp))
                                OutlinedButton(
                                    enabled = !busy,
                                    onClick = {
                                        itemBusyKey = key
                                        scope.launch {
                                            val tmp = File(context.cacheDir, "compat-install-${System.currentTimeMillis()}.pkg")
                                            try {
                                                val prep = withContext(Dispatchers.IO) {
                                                    host.compatibilityMarket.download(entry, tmp)
                                                    host.pluginManager.inspectFile(Uri.fromFile(tmp))
                                                }
                                                onDismiss()
                                                onRequestReview(
                                                    PendingPluginInstall(
                                                        manifest = prep.manifest,
                                                        onConfirm = { cfg ->
                                                            withContext(Dispatchers.IO) {
                                                                try {
                                                                    val ins = host.pluginManager.install(prep, true)
                                                                    if (cfg.isNotEmpty()) host.pluginManager.configure(ins.manifest.id, cfg)
                                                                    bridge.notifySessionChanged()
                                                                    null
                                                                } finally { runCatching { tmp.delete() } }
                                                            }
                                                        },
                                                        onCancel = {
                                                            withContext(Dispatchers.IO) {
                                                                runCatching { host.pluginManager.discardPrepared(prep) }
                                                                runCatching { tmp.delete() }
                                                            }
                                                        },
                                                    ),
                                                )
                                            } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                                runCatching { tmp.delete() }
                                                onBanner("兼容音源下载失败：${shortMsg(t)}", true)
                                            } finally { itemBusyKey = null }
                                        }
                                    },
                                ) {
                                    Text(if (itemBusyKey == key) "下载中…" else "安装", color = SystemBlue, fontSize = 13.sp)
                                }
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun PluginAccountDialog(
    host: OrbisPluginHost,
    bridge: PluginMusicBridge,
    plugin: InstalledPlugin,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by remember(plugin.manifest.id) { mutableStateOf<SourceAccount?>(null) }
    var loadingAccount by remember(plugin.manifest.id) { mutableStateOf(true) }
    var busy by remember(plugin.manifest.id) { mutableStateOf(false) }
    var message by remember(plugin.manifest.id) { mutableStateOf<String?>(null) }
    var isError by remember(plugin.manifest.id) { mutableStateOf(false) }

    var method by remember(plugin.manifest.id) { mutableStateOf("qr") }
    var phone by remember(plugin.manifest.id) { mutableStateOf("") }
    var password by remember(plugin.manifest.id) { mutableStateOf("") }
    var smsCode by remember(plugin.manifest.id) { mutableStateOf("") }
    var cookieText by remember(plugin.manifest.id) { mutableStateOf("") }
    var smsCountdown by remember(plugin.manifest.id) { mutableIntStateOf(0) }
    var challengeId by remember(plugin.manifest.id) { mutableStateOf<String?>(null) }

    var qrKey by remember(plugin.manifest.id) { mutableStateOf<String?>(null) }
    var qrUrl by remember(plugin.manifest.id) { mutableStateOf<String?>(null) }
    var qrStatus by remember(plugin.manifest.id) { mutableStateOf("正在获取二维码…") }
    var qrExpired by remember(plugin.manifest.id) { mutableStateOf(false) }
    var qrRefreshNonce by remember(plugin.manifest.id) { mutableIntStateOf(0) }

    val instanceId = "script:${plugin.manifest.id}:default"
    fun findProvider(): MusicProvider? {
        val ps = host.registry.providers.value
        return ps.firstOrNull { it.instanceId.value == instanceId }
            ?: ps.firstOrNull { it.displayName == plugin.manifest.name || it.id == plugin.manifest.providerId }
    }

    suspend fun fetchAccountNow() {
        try {
            val p = findProvider()
            account = if (p != null) {
                try { host.accountOf(p) }
                catch (c: kotlinx.coroutines.CancellationException) { throw c }
                catch (_: Throwable) { null }
            } else null
        } finally {
            loadingAccount = false
        }
    }

    LaunchedEffect(plugin.manifest.id) {
        try { withContext(Dispatchers.IO) { host.ensureStarted() } }
        catch (c: kotlinx.coroutines.CancellationException) { throw c }
        catch (_: Throwable) { }
        fetchAccountNow()
    }

    LaunchedEffect(smsCountdown) {
        if (smsCountdown > 0) {
            delay(1000)
            smsCountdown -= 1
        }
    }

    fun parseObj(el: JsonElement): JsonObject? = if (el.isJsonObject) el.asJsonObject else null

    fun finishAuthIfTrue(res: JsonElement, okMsg: String = "登录成功"): Boolean {
        val obj = parseObj(res)
        val authed = obj?.get("authenticated")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean == true
        if (authed) {
            isError = false
            message = okMsg
            bridge.notifySessionChanged()
            scope.launch { fetchAccountNow() }
            qrKey = null
            return true
        }
        return false
    }

    suspend fun rawLoginInvoke(action: String, params: JsonObject, timeoutMs: Long = 120_000L): JsonElement {
        var p = findProvider()
        if (p == null) {
            withContext(Dispatchers.IO) { host.ensureStarted() }
            p = findProvider()
        }
        val provider = p ?: throw IllegalStateException("插件未就绪或未启用，请先启用插件")
        val bound = host.featuresFor(provider)
        return withTimeout(timeoutMs) { bound.invoke("login", action, params, allowSessionChange = true) }
    }

    // QR 状态轮询（每 2 秒；弹窗关闭或切走方法时自动取消）
    LaunchedEffect(qrKey, qrRefreshNonce) {
        val key = qrKey ?: return@LaunchedEffect
        qrStatus = "请使用网易云音乐 App 扫码"
        qrExpired = false
        while (isActive) {
            delay(2_000)
            try {
                val res = rawLoginInvoke("qrStatus", JsonObject().apply { addProperty("key", key) }, timeoutMs = 12_000L)
                val obj = parseObj(res)
                val code = obj?.get("code")?.let { if (it.isJsonPrimitive) it.asString.toIntOrNull() else null } ?: 0
                when {
                    code == 803 || finishAuthIfTrue(res, "扫码登录成功") -> {
                        qrKey = null
                        qrStatus = "登录成功"
                        break
                    }
                    code == 800 -> {
                        qrExpired = true
                        qrStatus = "二维码已过期，点击刷新"
                        break
                    }
                    code == 802 -> qrStatus = "已扫码，请在手机上确认"
                    else -> qrStatus = "等待扫码…"
                }
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
                /* 单次轮询超时只跳过本轮，继续下一轮 while */
            } catch (c: CancellationException) { throw c }
            catch (error: Throwable) {
                if (error is CancellationException) throw error
                /* 单次网络抖动忽略 */
            }
        }
    }

    val requestQr: () -> Unit = {
        if (!busy) scope.launch {
            busy = true
            isError = false
            message = null
            qrKey = null
            qrUrl = null
            qrExpired = false
            qrStatus = "正在获取二维码…"
            try {
                val res = rawLoginInvoke("qrKey", JsonObject(), timeoutMs = 20_000L)
                val obj = parseObj(res)
                val k = obj?.get("key")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty().ifBlank { obj?.get("unikey")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty() }
                if (k.isBlank()) throw IllegalStateException("未获取到二维码标识")
                qrKey = k
                qrUrl = obj?.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotBlank() } ?: ("https://music.163.com/login?codekey=" + Uri.encode(k))
                qrStatus = "请使用网易云音乐 App 扫码"
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
                isError = true
                qrStatus = "二维码获取超时，点击重试"
                message = "二维码获取超时，请检查网络后重试"
            } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                isError = true
                qrStatus = "二维码获取失败：${shortMsg(t)}"
                message = shortMsg(t)
            } finally { busy = false }
        }
    }

    LaunchedEffect(method, plugin.manifest.id) {
        if (method == "qr" && qrKey == null && !busy && account == null) requestQr()
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(Modifier.fillMaxSize().background(PureBlack).imePadding().navigationBarsPadding()) {
            OrbisTopBar(title = "${plugin.manifest.name} · 账号", onBack = onDismiss)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 当前账号卡片
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SurfaceElevated).padding(16.dp)) {
                    if (loadingAccount) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), color = SystemBlue, strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("正在检查登录状态…", color = LabelSecondary, fontSize = 13.sp)
                        }
                    } else if (account != null) {
                        val acc = account!!
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(PureBlack)) {
                                if (acc.avatarUrl.isNotBlank()) {
                                    AsyncImage(model = acc.avatarUrl, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(acc.displayName.ifBlank { "已登录用户" }, color = LabelPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text(acc.membership?.label ?: "会话已加密保存在本机", color = LabelSecondary, fontSize = 12.sp)
                            }
                            TextButton(enabled = !busy, onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        val p = findProvider() ?: throw IllegalStateException("插件未运行")
                                        host.featuresFor(p).logout()
                                        account = null
                                        bridge.notifySessionChanged()
                                        isError = false
                                        message = "已退出登录"
                                    } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                        isError = true
                                        message = "退出失败：${shortMsg(t)}"
                                    } finally { busy = false }
                                }
                            }) { Text("退出", color = SystemRed, fontSize = 13.sp) }
                        }
                    } else {
                        Text("当前未登录", color = LabelPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text("选择下方任一方式登录。Cookie 与凭证通过 Android Keystore AES-GCM 加密存储，网页登录使用独立隔离的 WebView Profile。", color = LabelSecondary, fontSize = 12.sp, lineHeight = 18.sp)
                    }
                }

                if (message != null) {
                    Text(message!!, color = if (isError) SystemRed else SystemBlue, fontSize = 12.sp, lineHeight = 18.sp)
                }

                if (challengeId != null) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceElevated).padding(14.dp)) {
                        Text("该手机号已关联其它账号，需要确认是否为本人操作。", color = LabelPrimary, fontSize = 13.sp, lineHeight = 19.sp)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(enabled = !busy, onClick = {
                                val cid = challengeId ?: return@Button
                                scope.launch {
                                    busy = true
                                    try {
                                        val res = rawLoginInvoke("confirmPhoneReuseLogin", JsonObject().apply { addProperty("challengeId", cid) })
                                        finishAuthIfTrue(res, "二次确认登录成功")
                                        challengeId = null
                                    } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout; isError = true; message = "操作超时，请稍后重试" } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                        isError = true; message = shortMsg(t)
                                    } finally { busy = false }
                                }
                            }) { Text("确认是本人", fontSize = 12.sp) }
                            OutlinedButton(enabled = !busy, onClick = { challengeId = null }) { Text("取消", fontSize = 12.sp) }
                        }
                    }
                }

                // 登录方式切换胶囊
                val methods = listOf("qr" to "扫码登录", "web" to "网页登录", "password" to "密码登录", "sms" to "短信登录", "cookie" to "Cookie 登录")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    methods.take(3).forEach { (key, label) ->
                        MethodChip(label, method == key, Modifier.weight(1f)) { method = key }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    methods.drop(3).forEach { (key, label) ->
                        MethodChip(label, method == key, Modifier.weight(1f)) { method = key }
                    }
                    Spacer(Modifier.weight(1f))
                }

                when (method) {
                    "qr" -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        val content = qrUrl
                        if (content != null) {
                            val bmp by produceState<Bitmap?>(null, content) {
                                value = withContext(Dispatchers.Default) { runCatching { makeQrBitmap(content, 560) }.getOrNull() }
                            }
                            Box(
                                Modifier.size(210.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (bmp != null) Image(bitmap = bmp!!.asImageBitmap(), contentDescription = "登录二维码", modifier = Modifier.fillMaxSize())
                                else CircularProgressIndicator(Modifier.size(24.dp), color = SystemBlue, strokeWidth = 2.dp)
                                if (qrExpired) {
                                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).clickable { requestQr() }, contentAlignment = Alignment.Center) {
                                        Text("已过期\n点击刷新", color = Color.White, fontSize = 14.sp)
                                    }
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(qrStatus, color = LabelSecondary, fontSize = 13.sp)
                            TextButton(onClick = { requestQr() }, enabled = !busy) { Text("刷新二维码", color = SystemBlue, fontSize = 13.sp) }
                        } else {
                            Spacer(Modifier.height(12.dp))
                            Text(qrStatus, color = if (isError) SystemRed else LabelSecondary, fontSize = 13.sp)
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(onClick = { requestQr() }, enabled = !busy) { Text("获取二维码") }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                    "web" -> Column(Modifier.fillMaxWidth()) {
                        Text("在网易云官方网页内完成登录或扫码（music.163.com）。登录态在独立沙箱 Profile 中采集并写回插件加密存储。", color = LabelSecondary, fontSize = 12.sp, lineHeight = 19.sp)
                        Spacer(Modifier.height(12.dp))
                        Button(enabled = !busy, onClick = {
                            scope.launch {
                                busy = true; isError = false; message = null
                                try {
                                    val res = rawLoginInvoke("webLogin", JsonObject(), timeoutMs = 180_000L)
                                    if (!finishAuthIfTrue(res, "网页登录成功")) { isError = false; message = "网页授权已结束，请查看账号状态"; fetchAccountNow() }
                                } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout; isError = true; message = "网页登录超时或未完成，请查看账号状态" } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                    isError = true; message = "网页登录未完成：${shortMsg(t)}"
                                } finally { busy = false }
                            }
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (busy) "等待网页登录中…" else "打开网页登录", fontSize = 14.sp)
                        }
                    }
                    "password" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DarkInput(phone, { phone = it.filter { ch -> ch.isDigit() || ch == '+' }.take(20) }, "手机号", enabled = !busy)
                        DarkInput(password, { password = it }, "密码", enabled = !busy, isPassword = true)
                        Text("如出现滑块验证，请在弹出窗口中完成拖动验证。", color = LabelSecondary, fontSize = 11.sp)
                        Button(enabled = !busy, onClick = {
                            val ph = phone.trim()
                            if (ph.length < 5 || password.isEmpty()) { isError = true; message = "请填写完整手机号与密码"; return@Button }
                            scope.launch {
                                busy = true; isError = false; message = null; challengeId = null
                                try {
                                    val params = JsonObject().apply {
                                        addProperty("phone", ph); addProperty("countryCode", "86"); addProperty("password", password)
                                    }
                                    val res = rawLoginInvoke("loginWithMobilePassword", params)
                                    if (!finishAuthIfTrue(res)) {
                                        val obj = parseObj(res)
                                        if (obj?.get("status")?.takeIf { it.isJsonPrimitive }?.asString == "phone_reuse_confirmation") {
                                            challengeId = obj.get("challengeId")?.takeIf { it.isJsonPrimitive }?.asString
                                            isError = false; message = obj.get("message")?.takeIf { it.isJsonPrimitive }?.asString ?: "需要二次确认手机号归属"
                                        } else { isError = true; message = "登录未通过，请检查账号或改用扫码登录" }
                                    }
                                } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout; isError = true; message = "密码登录超时，请检查网络后重试" } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                    isError = true; message = "密码登录失败：${shortMsg(t)}"
                                } finally { busy = false }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "登录中…" else "登录", fontSize = 14.sp) }
                    }
                    "sms" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DarkInput(phone, { phone = it.filter { ch -> ch.isDigit() || ch == '+' }.take(20) }, "手机号", enabled = !busy, modifier = Modifier.weight(1f))
                            OutlinedButton(enabled = !busy && smsCountdown == 0, onClick = {
                                val ph = phone.trim()
                                if (ph.length < 5) { isError = true; message = "请输入正确手机号"; return@OutlinedButton }
                                scope.launch {
                                    busy = true; isError = false; message = null
                                    try {
                                        val params = JsonObject().apply { addProperty("phone", ph); addProperty("countryCode", "86") }
                                        val res = rawLoginInvoke("requestMobileSmsCode", params)
                                        smsCountdown = 60
                                        if (finishAuthIfTrue(res, "验证码验证通过并已登录")) return@launch
                                        isError = false
                                        message = "短信已发送；若运营商要求上行短信验证，请点击下方「上行短信登录」"
                                    } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout; isError = true; message = "获取验证码超时，请稍后重试" } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                        isError = true; message = "获取验证码失败：${shortMsg(t)}"
                                    } finally { busy = false }
                                }
                            }) { Text(if (smsCountdown > 0) "${smsCountdown}s" else "获取验证码", fontSize = 12.sp) }
                        }
                        DarkInput(smsCode, { smsCode = it.filter { ch -> ch.isDigit() }.take(8) }, "短信验证码（4-8 位数字）", enabled = !busy)
                        Button(enabled = !busy, onClick = {
                            val ph = phone.trim()
                            if (smsCode.length !in 4..8) { isError = true; message = "请输入 4-8 位数字验证码"; return@Button }
                            scope.launch {
                                busy = true; isError = false; message = null
                                try {
                                    val params = JsonObject().apply { addProperty("phone", ph); addProperty("countryCode", "86"); addProperty("code", smsCode) }
                                    val res = rawLoginInvoke("loginWithMobileSms", params)
                                    if (!finishAuthIfTrue(res)) { isError = true; message = "验证码登录未通过" }
                                } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout; isError = true; message = "短信登录超时，请稍后重试" } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                    isError = true; message = "短信登录失败：${shortMsg(t)}"
                                } finally { busy = false }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "验证中…" else "验证码登录", fontSize = 14.sp) }
                        TextButton(enabled = !busy, onClick = {
                            val ph = phone.trim()
                            if (ph.length < 5) { isError = true; message = "请先输入手机号"; return@TextButton }
                            scope.launch {
                                busy = true; isError = false
                                try {
                                    val params = JsonObject().apply { addProperty("phone", ph); addProperty("countryCode", "86") }
                                    val res = rawLoginInvoke("loginWithUpSms", params)
                                    finishAuthIfTrue(res, "上行短信登录成功")
                                } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout; isError = true; message = "上行短信验证超时，请稍后重试" } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                    isError = true; message = "上行短信验证未完成：${shortMsg(t)}"
                                } finally { busy = false }
                            }
                        }) { Text("需要本机发短信？点击使用上行短信登录", color = LabelSecondary, fontSize = 12.sp) }
                    }
                    "cookie" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("支持粘贴完整的 MUSIC_U 值（不含 MUSIC_U= 也可）或整串网易云 Cookie（如 MUSIC_U=xxx; __csrf=yyy）。",
                            color = LabelSecondary, fontSize = 12.sp, lineHeight = 18.sp)
                        DarkInput(cookieText, { cookieText = it }, "MUSIC_U 或完整 Cookie", enabled = !busy, singleLine = false, modifier = Modifier.height(110.dp))
                        Button(enabled = !busy, onClick = {
                            var ck = cookieText.trim()
                            if (ck.isEmpty()) { isError = true; message = "请输入 Cookie 或 MUSIC_U"; return@Button }
                            if (!ck.contains("MUSIC_U=") && !ck.contains("=")) ck = "MUSIC_U=$ck"
                            scope.launch {
                                busy = true; isError = false; message = null
                                try {
                                    val res = rawLoginInvoke("importCookie", JsonObject().apply { addProperty("cookie", ck) })
                                    if (!finishAuthIfTrue(res)) { isError = true; message = "Cookie 无效或已过期，请重新获取" }
                                    else cookieText = ""
                                } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout; isError = true; message = "Cookie 登录超时，请稍后重试" } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                                    isError = true; message = "Cookie 登录失败：${shortMsg(t)}"
                                } finally { busy = false }
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "验证中…" else "导入并登录", fontSize = 14.sp) }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun MethodChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(20.dp))
            .background(if (selected) SystemBlue else SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Color.White else LabelPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun PluginPlaylistsDialog(
    host: OrbisPluginHost,
    bridge: PluginMusicBridge,
    plugin: InstalledPlugin,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val scope = rememberCoroutineScope()
    var loading by remember(plugin.manifest.id) { mutableStateOf(true) }
    var playlists by remember(plugin.manifest.id) { mutableStateOf<List<SourcePlaylist>>(emptyList()) }
    var selectedTitle by remember { mutableStateOf<String?>(null) }
    var tracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var tracksLoading by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(plugin.manifest.id) {
        loading = true
        hint = null
        try {
            val prov = host.registry.providers.value.firstOrNull { it.instanceId.value == "script:${plugin.manifest.id}:default" || it.displayName == plugin.manifest.name }
            if (prov == null) {
                hint = "插件尚未运行，请先启用插件"
            } else {
                playlists = bridge.userPlaylists(prov)
                if (playlists.isEmpty()) hint = "未获取到歌单（未登录时部分平台不返回个人歌单，可先去「账号」登录）"
            }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
            hint = "歌单加载超时，请稍后重试"
        } catch (c: kotlinx.coroutines.CancellationException) {
            throw c
        } catch (error: Throwable) {
            hint = "歌单加载失败：${shortMsg(error)}"
        } finally {
            loading = false
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(PureBlack).navigationBarsPadding()) {
            OrbisTopBar(title = selectedTitle ?: "${plugin.manifest.name} · 歌单", onBack = {
                if (selectedTitle != null) { selectedTitle = null; tracks = emptyList() } else onDismiss()
            })
            if (loading || tracksLoading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), color = SystemBlue, strokeWidth = 2.dp)
                }
            }
            hint?.let { Text(it, color = LabelSecondary, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
            if (selectedTitle == null) {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(playlists, key = { it.ref.playlistId }) { pl ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceElevated).clickable {
                                val prov = host.registry.providers.value.firstOrNull { it.instanceId.value == "script:${plugin.manifest.id}:default" || it.displayName == plugin.manifest.name }
                                if (prov != null) scope.launch {
                                    tracksLoading = true
                                    hint = null
                                    try {
                                        tracks = bridge.tracksOfPlaylist(prov, pl.ref.playlistId)
                                        selectedTitle = pl.title
                                        if (tracks.isEmpty()) hint = "未获取到曲目（可能未登录、歌单为空或加载超时）"
                                    } catch (c: kotlinx.coroutines.CancellationException) {
                                        throw c
                                    } catch (error: Throwable) {
                                        hint = "曲目加载失败：${shortMsg(error)}"
                                    } finally {
                                        tracksLoading = false
                                    }
                                }
                            }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(PureBlack)) {
                                if (pl.artworkUrl.isNotBlank()) AsyncImage(model = pl.artworkUrl, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(pl.title, color = LabelPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (pl.trackCount > 0) "${pl.trackCount} 首" else pl.creatorName, color = LabelSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                    if (tracks.isNotEmpty()) {
                        Button(onClick = {
                            app.container.musicPlayback.playQueue(tracks, 0)
                            onDismiss()
                        }, modifier = Modifier.fillMaxWidth()) { Text("播放全部（${tracks.size} 首）") }
                        Spacer(Modifier.height(10.dp))
                    }
                    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(tracks, key = { it.id }) { t ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceElevated)
                                    .clickable {
                                        app.container.musicPlayback.playSingle(t, tracks)
                                        onDismiss()
                                    }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(t.title, color = LabelPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(t.artist, color = LabelSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PluginManageDialog(
    host: OrbisPluginHost,
    bridge: PluginMusicBridge,
    plugin: InstalledPlugin,
    onDismiss: () -> Unit,
    onRequestDelete: () -> Unit,
    onBanner: (String, Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var showPermDetail by remember { mutableStateOf(false) }
    val values = remember(plugin.manifest.id, plugin.status) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loaded by remember(plugin.manifest.id) { mutableStateOf(false) }
    var domainText by remember(plugin.manifest.id) { mutableStateOf(plugin.manifest.permissions.network.joinToString(", ")) }

    LaunchedEffect(plugin.manifest.id) {
        values.value = withContext(Dispatchers.IO) { runCatching { host.pluginManager.configuration(plugin.manifest.id) }.getOrDefault(emptyMap()) }
        loaded = true
    }

    OrbisDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceElevated,
        title = { Text("管理 ${plugin.manifest.name}", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("包名：${plugin.manifest.id}", color = LabelSecondary, fontSize = 11.sp)
                Text("接口版本：API ${plugin.manifest.apiVersion}  ·  状态：${plugin.status}", color = LabelSecondary, fontSize = 11.sp)
                if (plugin.manifest.features.isNotEmpty()) {
                    Text("已声明功能：", color = LabelPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    plugin.manifest.features.forEach { (k, v) ->
                        Text("$k：${v.joinToString(", ")}", color = LabelSecondary, fontSize = 11.sp, lineHeight = 16.sp)
                    }
                }
                if (plugin.manifest.config.isNotEmpty()) {
                    Text("插件配置：", color = LabelPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    plugin.manifest.config.forEach { field ->
                        val cur = values.value[field.key].orEmpty()
                        Text(field.label, color = LabelSecondary, fontSize = 11.sp)
                        Spacer(Modifier.height(4.dp))
                        DarkInput(cur, { nv -> values.value = values.value + (field.key to nv) }, field.label, isPassword = field.secret)
                        Spacer(Modifier.height(6.dp))
                    }
                }
                TextButton(onClick = { showPermDetail = !showPermDetail }) {
                    Text(if (showPermDetail) "收起权限明细" else "查看全部声明权限", color = SystemBlue, fontSize = 12.sp)
                }
                if (showPermDetail) {
                    Text("网络域名：${plugin.manifest.permissions.network.joinToString(", ")}", color = LabelSecondary, fontSize = 11.sp, lineHeight = 16.sp)
                    if (plugin.manifest.permissions.nativeSdks.isNotEmpty()) Text("原生 SDK：${plugin.manifest.permissions.nativeSdks.joinToString(", ")}", color = LabelSecondary, fontSize = 11.sp)
                    if (plugin.manifest.permissions.effects.isNotEmpty()) Text("宿主效果：${plugin.manifest.permissions.effects.joinToString(", ")}", color = LabelSecondary, fontSize = 11.sp)
                }
                if (plugin.manifest.compatibility != null) {
                    Text("兼容源域名覆盖（逗号分隔）：", color = LabelPrimary, fontSize = 12.sp)
                    DarkInput(domainText, { domainText = it }, "example.com, api.example.com")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy && loaded, onClick = {
                scope.launch {
                    busy = true
                    try {
                        withContext(Dispatchers.IO) {
                            host.pluginManager.configure(plugin.manifest.id, values.value.filterValues { it.isNotBlank() })
                            if (plugin.manifest.compatibility != null) {
                                val domains = domainText.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
                                host.pluginManager.configureCompatibilityDomains(plugin, domains)
                            }
                        }
                        bridge.notifySessionChanged()
                        onBanner("已保存插件配置", false)
                        onDismiss()
                    } catch (c: CancellationException) { throw c } catch (t: Throwable) {
                        onBanner("保存配置失败：${shortMsg(t)}", true)
                    } finally { busy = false }
                }
            }) { Text("保存", color = SystemBlue) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onRequestDelete) { Text("卸载", color = SystemRed) }
                TextButton(onClick = onDismiss) { Text("关闭", color = LabelSecondary) }
            }
        },
    )
}

private fun makeQrBitmap(text: String, size: Int): Bitmap {
    val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8")
    val matrix = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val w = matrix.width
    val h = matrix.height
    val pixels = IntArray(w * h)
    for (y in 0 until h) {
        val rowOffset = y * w
        for (x in 0 until w) {
            pixels[rowOffset + x] = if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.RGB_565)
}

private fun shortMsg(t: Throwable): String {
    if (t is SourceException) {
        return when (t.code) {
            SourceErrorCode.AUTH_REQUIRED -> "请先登录账号"
            SourceErrorCode.AUTH_EXPIRED -> "登录已过期，请重新登录"
            SourceErrorCode.TIMEOUT -> "请求超时，请检查网络后重试"
            SourceErrorCode.CANCELLED -> "已取消"
            SourceErrorCode.PLAYBACK_RESTRICTED -> "受版权或会员限制"
            SourceErrorCode.PERMISSION_DENIED -> "权限被插件安全策略拒绝（可能需要补充域名或权限审查）"
            SourceErrorCode.UNSUPPORTED -> "当前环境不支持该操作"
            else -> t.message?.takeIf { it.isNotBlank() && it != t.code.name }?.take(120) ?: "请求未完成（${t.code.name}）"
        }
    }
    val msg = t.message.orEmpty().trim()
    return when {
        msg.isBlank() -> t.javaClass.simpleName
        msg.length <= 120 -> msg
        else -> msg.take(120) + "…"
    }
}
