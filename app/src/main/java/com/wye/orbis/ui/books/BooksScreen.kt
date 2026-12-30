package com.wye.orbis.ui.books

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.compose.AsyncImage
import com.wye.orbis.data.books.*
import com.wye.orbis.ui.components.*
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.theme.*
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import kotlinx.coroutines.launch

@Composable
fun BooksScreen(barLink: OrbisBarScrollLink, onOpenSettings: () -> Unit, onRead: (String) -> Unit) {
    val context = LocalContext.current
    val library = remember { BookLibrary(context) }
    val prefs = library.prefs
    val scope = rememberCoroutineScope()
    var books by remember { mutableStateOf<List<Book>>(emptyList()) }
    var grid by remember { mutableStateOf(prefs.getBoolean("grid", true)) }
    var group by rememberSaveable { mutableStateOf("") }
    var history by rememberSaveable { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Book?>(null) }
    var more by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var version by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        version++
        onPauseOrDispose {}
    }
    LaunchedEffect(version) { books = library.shelf() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            message = ""
            try {
                library.import(uri)
                group = ""
                history = false
                version++
            } catch (e: Exception) {
                message = e.message ?: "无法读取这本书"
            } finally { busy = false }
        }
    }
    fun importBook() {
        if (!busy) picker.launch(arrayOf("text/plain", "application/epub+zip", "application/octet-stream"))
    }
    fun groupOf(book: Book) = prefs.getString("group:" + book.id, "").orEmpty()
    fun lastRead(book: Book) = prefs.getLong("read:" + book.id, 0L)
    fun progress(book: Book) = prefs.getFloat("progress:" + book.id, 0f)
    val groups = books.map(::groupOf).filter { it.isNotEmpty() }.distinct()
    val visible = books.filter { if (history) lastRead(it) > 0 else group.isBlank() || groupOf(it) == group }
    val recent = books.firstOrNull { lastRead(it) > 0 }
    val columns = if (grid && !history) 3 else 1
    val state = rememberLazyGridState()
    LaunchedEffect(group, history, grid) { state.scrollToItem(0) }
    OrbisGlassPage {
        Column(Modifier.fillMaxSize().background(PureBlack)) {
            OrbisLargeTitleBar("书库") {
                GlasmioIconButton(onClick = ::importBook) {
                    SfIcon("plus", "导入电子书", size = 19.dp, tint = LabelPrimary)
                }
                Spacer(Modifier.width(6.dp))
                Box {
                    GlasmioIconButton(onClick = { more = true }) {
                        SfIcon("ellipsis", "书架选项", size = 20.dp, tint = LabelPrimary)
                    }
                    GlassPopupMenu(more, { more = false }, listOf(
                        GlassMenuEntry(if (grid) "列表显示" else "网格显示") {
                            more = false
                            grid = !grid
                            prefs.edit().putBoolean("grid", grid).apply()
                        },
                        GlassMenuEntry("导入本地文件") { more = false; importBook() },
                        GlassMenuEntry("在线书源 · 暂未开放", enabled = false) {},
                    ))
                }
                Spacer(Modifier.width(6.dp))
                OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = SystemBlue)
            if (message.isNotEmpty()) Text(message, Modifier.padding(20.dp), color = LabelSecondary)
            if (books.isEmpty()) {
                Column(Modifier.fillMaxWidth().weight(1f).padding(bottom = 110.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    SfIcon("book", null, size = 52.dp, tint = LabelSecondary)
                    Text("从一本书开始", modifier = Modifier.padding(top = 18.dp), color = LabelPrimary,
                        fontWeight = FontWeight.Bold, fontSize = 21.sp)
                    Text("支持本地 TXT 和 EPUB", color = LabelSecondary, fontSize = 14.sp)
                    TextButton(onClick = ::importBook) { Text("导入电子书", color = SystemBlue) }
                }
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
                    (listOf("全部", "阅读记录") + groups).forEachIndexed { index, label ->
                        val active = if (history) index == 1 else if (group.isBlank()) index == 0 else index >= 2 && label == group
                        Text(label, color = if (active) SystemBlue else LabelSecondary,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, fontSize = 15.sp,
                            modifier = Modifier.clickable { history = index == 1; group = if (index >= 2) label else "" }
                                .padding(horizontal = 9.dp, vertical = 12.dp))
                    }
                }
                val connection = barLink.barState?.nestedScrollConnection
                LazyVerticalGrid(GridCells.Fixed(columns), state = state,
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 180.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.weight(1f).then(if (connection != null) Modifier.nestedScroll(connection) else Modifier)) {
                    if (!history && group.isBlank() && recent != null) item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().clickable { onRead(recent.id) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Cover(recent, Modifier.width(64.dp))
                            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                                Text("继续阅读", fontSize = 13.sp, color = SystemBlue)
                                Text(recent.title, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = LabelPrimary, maxLines = 1)
                                Text(recent.chapters.getOrNull(prefs.getInt("chapter:" + recent.id, 0)).orEmpty(),
                                    color = LabelSecondary, fontSize = 13.sp, maxLines = 1)
                            }
                            SfIcon("chevron.right", null, tint = LabelSecondary, size = 16.dp)
                        }
                    }
                    if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Text("暂无阅读记录", color = LabelSecondary) }
                    items(visible, key = { it.id }) { book ->
                        val status = if (lastRead(book) == 0L) "未读" else "${(progress(book) * 100).toInt()}%"
                        val open = Modifier.clickable { onRead(book.id) }
                        @Composable fun Caption(modifier: Modifier) {
                            Column(modifier) {
                                Text(book.title, color = LabelPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(listOf(status, groupOf(book)).filter(String::isNotBlank).joinToString(" · "),
                                        color = LabelSecondary, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                    Box(Modifier.size(36.dp).clickable { edit = book }, contentAlignment = Alignment.Center) {
                                        SfIcon("ellipsis", "管理分组", size = 16.dp, tint = LabelSecondary)
                                    }
                                }
                            }
                        }
                        if (columns == 1) Row(open, verticalAlignment = Alignment.CenterVertically) {
                            Cover(book, Modifier.width(56.dp))
                            Caption(Modifier.padding(start = 14.dp).weight(1f))
                        } else Column(open) {
                            Cover(book, Modifier.fillMaxWidth())
                            Caption(Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
        }
    }
    edit?.let { book ->
        var name by remember(book.id) { mutableStateOf(groupOf(book)) }
        OrbisDialog({ edit = null }, title = { Text("书架分组", fontWeight = FontWeight.Bold) }, text = {
            Column {
                Text(book.title, maxLines = 1)
                OutlinedTextField(name, { name = it.take(24) }, singleLine = true, label = { Text("分组名称，留空移出") })
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    groups.forEach { g -> TextButton({ name = g }) { Text(g, color = SystemBlue) } }
                }
            }
        }, confirmButton = {
            TextButton({
                prefs.edit().putString("group:" + book.id, name.trim()).apply()
                edit = null
                group = ""
                version++
            }) { Text("完成", color = SystemBlue) }
        })
    }
}

@Composable
private fun Cover(book: Book, modifier: Modifier) {
    val ink = listOf(0xFF283D4B, 0xFF503737, 0xFF29423D, 0xFF493F2B)
    Box(modifier.aspectRatio(0.7f).clip(RoundedCornerShape(5.dp))
        .background(Color(ink[Math.floorMod(book.title.hashCode(), ink.size)]))) {
        Text(book.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(9.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
        book.cover?.let { AsyncImage(it, book.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
