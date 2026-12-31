package com.wye.orbis.ui.settings

import android.content.Context
import android.net.Uri
import io.github.neoruaa.glasmio.icons.SfIcon
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.imageLoader
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.books.BookLibrary
import com.wye.orbis.ui.components.*
import com.wye.orbis.ui.navigation.OrbisTab
import com.wye.orbis.ui.theme.*
import com.wye.orbis.ui.video.VideoSettingsScreen
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
fun SettingsGroupScreen(group: SettingsGroup, onBack: () -> Unit, onOpenAudioSources: () -> Unit) {
    if (group == SettingsGroup.VideoPlayback) {
        VideoSettingsScreen(onBack = onBack, showDataSource = false)
        return
    }
    val context = LocalContext.current
    val app = (context.applicationContext as OrbisApplication).container
    val prefs = context.getSharedPreferences("appearance", 0)
    val appearance = LocalAppearance.current
    val scope = rememberCoroutineScope()
    var confirmation by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    fun notify(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    confirmation?.let { (message, action) ->
        AlertDialog(onDismissRequest = { confirmation = null }, title = { Text(message) },
            confirmButton = { TextButton({
                confirmation = null
                scope.launch {
                    try { action(); notify("已完成") }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { notify("操作失败，请重试") }
                }
            }) { Text("确认") } },
            dismissButton = { TextButton({ confirmation = null }) { Text("取消") } })
    }
    OrbisGlassPage {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            OrbisTopBar(title = group.title, onBack = onBack)
            Column(Modifier.fillMaxWidth().weight(1f).frostedScroll().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (group) {
                    SettingsGroup.Appearance -> {
                        Options("颜色模式", listOf("跟随系统", "浅色", "深色"), appearance.mode) {
                            prefs.edit().putInt("home", it).apply()
                        }
                        Toggle("播放器流动背景", appearance.fluid) { prefs.edit().putBoolean("fluid", it).apply() }
                        Toggle("莫奈取色", appearance.monet) { prefs.edit().putBoolean("monet", it).apply() }
                        androidx.compose.animation.AnimatedVisibility(appearance.monet) {
                            Panel {
                                accents.forEachIndexed { i, (name, color) ->
                                    Choice(name, appearance.monet && i == appearance.accent, color) {
                                        prefs.edit().putInt("accent", i).putBoolean("monet", true).apply()
                                    }
                                }
                            }
                        }
                    }
                    SettingsGroup.Navigation -> {
                        Options("启动页面", OrbisTab.entries.map { it.label }, appearance.start) {
                            prefs.edit().putInt("start", it).apply()
                        }
                        Toggle("滚动时收起底栏", appearance.compactBar) { prefs.edit().putBoolean("compact", it).apply() }
                    }
                    SettingsGroup.Reading -> {
                        val book = remember { BookLibrary(context).prefs }
                        var size by remember { mutableIntStateOf(book.getInt("size", 19)) }
                        var spacing by remember { mutableIntStateOf(book.getInt("spacing", 10)) }
                        var serif by remember { mutableStateOf(book.getBoolean("serif", true)) }
                        var paper by remember { mutableIntStateOf(book.getInt("theme", 0)) }
                        Panel {
                            Text("阅读字号  $size", Modifier.padding(16.dp), fontSize = size.sp)
                            Slider(size.toFloat(), { size = it.toInt(); book.edit().putInt("size", size).apply() },
                                Modifier.padding(horizontal = 16.dp), valueRange = 14f..32f, steps = 17)
                            Text("行间距  $spacing", Modifier.padding(16.dp))
                            Slider(spacing.toFloat(), { spacing = it.toInt(); book.edit().putInt("spacing", spacing).apply() },
                                Modifier.padding(horizontal = 16.dp), valueRange = 4f..20f, steps = 15)
                        }
                        Toggle("衬线字体", serif) { serif = it; book.edit().putBoolean("serif", it).apply() }
                        Options("阅读背景", listOf("深夜", "暖纸", "白昼"), paper) {
                            paper = it; book.edit().putInt("theme", it).apply()
                        }
                    }
                    SettingsGroup.AudioPlayback -> {
                        val music = remember { app.musicPlayback }
                        val queue = music.queueManager
                        val shuffle by queue.shuffleEnabled.collectAsStateWithLifecycle()
                        val repeat by queue.repeatMode.collectAsStateWithLifecycle()
                        val minutes by music.sleepMinutes.collectAsStateWithLifecycle()
                        Options("音库默认页面", listOf("首页", "发现", "媒体库"), appearance.audioStart) {
                            prefs.edit().putInt("audioStart", it).apply()
                        }
                        Toggle("在书库和影库自动隐藏迷你条", appearance.hideMiniInLibraries) {
                            prefs.edit().putBoolean("hideMiniInLibraries", it).apply()
                        }
                        Caption("隐藏时音乐继续播放。点迷你条的关闭按钮会结束播放并保留历史进度。")
                        Toggle("播放超过 3 秒，上一首先从头播放", appearance.restartPrevious) {
                            prefs.edit().putBoolean("restartPrevious", it).apply()
                        }
                        Toggle("随机播放", shuffle) { queue.toggleShuffle() }
                        Options("循环播放", listOf("关闭", "单曲循环", "列表循环"), repeat, queue::setRepeatMode)
                        val times = listOf(0, 15, 30, 45, 60)
                        Options(if (minutes > 0) "定时关闭 · 剩余 $minutes 分钟" else "定时关闭",
                            times.map { if (it == 0) "关闭" else "$it 分钟" }, times.indexOf(minutes)) {
                            music.setSleepTimer(times[it])
                        }
                        Action("音源与账号", onOpenAudioSources)
                    }
                    SettingsGroup.Security -> {
                        val account = app.musicRepository.account
                        val login by account.signedIn.collectAsStateWithLifecycle()
                        val cloud by app.musicSourceStore.personal.collectAsStateWithLifecycle(initialValue = null)
                        Caption(when {
                            cloud != null -> "网易云音乐 · 已同步 ${cloud?.playlists?.size} 个歌单"
                            login != null -> "自定义音源授权在本次应用运行期间有效"
                            else -> "暂无已同步账号"
                        })
                        Action("管理音源账号", onOpenAudioSources)
                        if (login != null) Action("退出自定义音源账号") { account.logout() }
                        Action("清除影视搜索记录") {
                            confirmation = "清除全部影视搜索记录？" to suspend { app.videoLibraryStore.clearSearches() }
                        }
                        Action("清除音乐播放记录") {
                            confirmation = "清除最近播放和对应的播放进度？" to suspend { app.musicLibraryStore.clearRecent() }
                        }
                    }
                    SettingsGroup.Backup -> {
                        Caption("备份外观、导航和阅读偏好。书籍、媒体、历史记录及账号信息不包含在文件中。")
                        val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                            if (uri != null) scope.launch {
                                val ok = runCatching { withContext(Dispatchers.IO) { transfer(context, uri, false) } }.isSuccess
                                notify(if (ok) "偏好已导出" else "无法写入文件")
                            }
                        }
                        val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                            if (uri != null) confirmation = "用备份覆盖当前外观、导航和阅读偏好？" to suspend {
                                withContext(Dispatchers.IO) { transfer(context, uri, true) }
                            }
                        }
                        Action("导出偏好") { save.launch("Orbis-preferences.json") }
                        Action("从文件恢复偏好") { load.launch(arrayOf("application/json", "text/plain")) }
                    }
                    SettingsGroup.Storage -> {
                        val loader = context.imageLoader
                        var bytes by remember { mutableLongStateOf(-1L) }
                        suspend fun measure() { bytes = withContext(Dispatchers.IO) { loader.diskCache?.size ?: 0L } }
                        LaunchedEffect(Unit) { measure() }
                        Caption(if (bytes < 0) "正在统计图片缓存" else "磁盘图片缓存  %.1f MB".format(bytes / 1048576.0))
                        Action("清理图片缓存") {
                            confirmation = "清理封面缓存？原始文件和播放进度会保留。" to suspend {
                                withContext(Dispatchers.IO) { loader.memoryCache?.clear(); loader.diskCache?.clear() }
                                measure()
                            }
                        }
                    }
                    SettingsGroup.About -> {
                        val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
                        Text("Orbis", fontWeight = FontWeight.Bold, fontSize = 32.sp)
                        Caption("版本 $version\nAndroid ${android.os.Build.VERSION.RELEASE}")
                        var showLicense by remember { mutableStateOf(false) }
                        Action("开源许可 · ZXing Core 3.5.3") { showLicense = true }
                        if (showLicense) {
                            val license = remember { context.assets.open("ZXing-LICENSE.txt").bufferedReader().use { it.readText() } }
                            AlertDialog(onDismissRequest = { showLicense = false },
                                title = { Text("ZXing Core 3.5.3") },
                                text = { Text(license, Modifier.frostedScroll(), fontSize = 13.sp) },
                                confirmButton = { TextButton({ showLicense = false }) { Text("关闭") } })
                        }
                        Action("应用信息与权限") {
                            context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")))
                        }
                    }
                    SettingsGroup.VideoPlayback -> Unit
                }
                Spacer(Modifier.height(100.dp))
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(SurfaceElevated), content = content)
}

@Composable
private fun Caption(label: String) = Text(label, color = LabelSecondary, fontSize = 14.sp)

@Composable
private fun Action(label: String, click: () -> Unit) {
    Panel { Text(label, Modifier.fillMaxWidth().clickable(onClick = click).padding(16.dp), color = SystemBlue) }
}

@Composable
private fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Panel {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { change(!value) }.padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = LabelPrimary)
            Switch(value, change)
        }
    }
}

@Composable
private fun Choice(label: String, checked: Boolean, color: Color? = null, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = click).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (color != null) {
            Box(Modifier.size(22.dp).background(color, CircleShape))
            Spacer(Modifier.width(12.dp))
        }
        Text(label, Modifier.weight(1f), color = LabelPrimary)
        if (checked) Text("✓", color = SystemBlue, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Options(label: String, items: List<String>, selected: Int, change: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Panel {
        Row(Modifier.fillMaxWidth().clickable { open = true }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), color = LabelPrimary)
            Text(items.getOrNull(selected).orEmpty(), color = LabelSecondary, fontSize = 15.sp)
            Spacer(Modifier.width(8.dp))
            SfIcon("chevron.down", null, tint = LabelSecondary, size = 12.dp)
        }
    }
    if (open) ModalBottomSheet(
        onDismissRequest = { open = false }, containerColor = PureBlack,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
            .padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), color = LabelPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                IconButton({ open = false }) { SfIcon("xmark", "关闭", tint = LabelPrimary, size = 16.dp) }
            }
            Spacer(Modifier.height(12.dp))
            Panel {
                items.forEachIndexed { i, name ->
                    Choice(name, selected == i) { open = false; change(i) }
                    if (i < items.lastIndex) HorizontalDivider(Modifier.padding(start = 16.dp), color = Separator)
                }
            }
        }
    }
}

private fun transfer(context: Context, uri: Uri, restore: Boolean) {
    val app = context.getSharedPreferences("appearance", 0)
    val books = BookLibrary(context).prefs
    val resolver = context.contentResolver
    val data = if (restore) requireNotNull(resolver.openInputStream(uri)).bufferedReader().use {
        val buffer = CharArray(8193)
        var size = 0
        while (size < buffer.size) {
            val n = it.read(buffer, size, buffer.size - size)
            if (n <= 0) break
            size += n
        }
        require(size < buffer.size)
        JSONObject(String(buffer, 0, size)).also { json -> require(json.getInt("orbisPreferences") == 1) }
    } else JSONObject().put("orbisPreferences", 1)
    val changes = listOf(
        Triple(app, mapOf("home" to (0..2), "start" to (0..3), "accent" to accents.indices, "audioStart" to (0..2)), listOf("monet", "compact", "hideMiniInLibraries", "fluid", "restartPrevious")),
        Triple(books, mapOf("theme" to (0..2), "size" to (14..32), "spacing" to (4..20)), listOf("serif"))
    ).map { (store, numbers, flags) ->
        val edit = store.edit()
        for (key in numbers.keys + flags) {
            if (!restore) store.all[key]?.let { data.put(key, it) }
            else if (!data.has(key)) edit.remove(key)
            else if (key in flags) edit.putBoolean(key, data.getBoolean(key))
            else edit.putInt(key, data.getInt(key).also { require(it in numbers.getValue(key)) })
        }
        edit
    }
    if (restore) changes.forEach { check(it.commit()) }
    else requireNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(data.toString()) }
}
