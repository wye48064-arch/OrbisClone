package com.wye.orbis.ui.books

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontFamily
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
        Column(
            Modifier
                .fillMaxSize()
                .background(PureBlack)
                .orbisHairlineGrid(),
        ) {
            OrbisLargeTitleBar(
                title = "书库",
                eyebrow = "01 / BOOKS · ${books.size.toString().padStart(2, '0')} 本本地",
                showRule = true,
            ) {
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
            if (busy) LinearProgressIndicator(
                Modifier.fillMaxWidth().height(2.dp),
                color = SignalVermilion,
                trackColor = Separator,
            )
            if (message.isNotEmpty()) {
                Text(
                    message,
                    Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    color = BodyText,
                    fontSize = 13.sp,
                )
            }
            if (books.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 120.dp),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .background(PaperBg, RoundedCornerShape(6.dp))
                            .border(1.dp, PaperRule, RoundedCornerShape(6.dp))
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                    ) {
                        OrbisMetaTag(
                            text = "00 / 空书架 · LOCAL ARCHIVE",
                            showDot = true,
                            dotColor = SignalVermilion,
                            textColor = PaperStone,
                        )
                        Text(
                            "从一本书开始。",
                            modifier = Modifier.padding(top = 14.dp),
                            color = PaperInk,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            letterSpacing = (-0.5).sp,
                        )
                        Text(
                            "支持本地 TXT / EPUB 精排导入，藏品与进度仅留在本机。",
                            modifier = Modifier.padding(top = 8.dp),
                            color = PaperBody,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                        )
                        Spacer(Modifier.height(22.dp))
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(PaperInk)
                                .clickable(onClick = ::importBook)
                                .padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OrbisSignalDot(color = SignalVermilion, size = 5.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "导入电子书",
                                color = PaperBg,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            } else {
                Row(
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (listOf("全部", "在读 · 记录") + groups).forEachIndexed { index, label ->
                        val active = if (history) index == 1 else if (group.isBlank()) index == 0 else index >= 2 && label == group
                        OrbisEditorialPill(
                            label = label,
                            selected = active,
                            accentDot = true,
                            onClick = { history = index == 1; group = if (index >= 2) label else "" },
                        )
                    }
                }
                OrbisCrosshairRule(horizontalInset = 20.dp)
                val connection = barLink.barState?.nestedScrollConnection
                LazyVerticalGrid(
                    GridCells.Fixed(columns),
                    state = state,
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 180.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.weight(1f).then(if (connection != null) Modifier.nestedScroll(connection) else Modifier),
                ) {
                    if (!history && group.isBlank() && recent != null) item(span = { GridItemSpan(maxLineSpan) }) {
                        val chapter = recent.chapters.getOrNull(prefs.getInt("chapter:" + recent.id, 0)).orEmpty()
                        val pct = (progress(recent) * 100).toInt().coerceIn(0, 100)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(PaperBg)
                                .border(1.dp, PaperRule, RoundedCornerShape(6.dp))
                                .clickable { onRead(recent.id) }
                                .padding(14.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Cover(recent, Modifier.width(56.dp), onPaper = true)
                                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                                    OrbisMetaTag(
                                        text = "正在阅读 · ${pct.toString().padStart(2, '0')}%",
                                        showDot = true,
                                        dotColor = SignalVermilion,
                                        textColor = PaperSignalText,
                                    )
                                    Text(
                                        recent.title,
                                        fontFamily = FontFamily.Serif,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 20.sp,
                                        color = PaperInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                    if (chapter.isNotBlank()) {
                                        Text(
                                            chapter,
                                            color = PaperBody,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                    }
                                }
                                SfIcon("chevron.right", null, tint = PaperStone, size = 15.dp)
                            }
                            Spacer(Modifier.height(12.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(PaperLine),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(progress(recent).coerceIn(0.02f, 1f))
                                        .fillMaxHeight()
                                        .background(SignalVermilion),
                                )
                            }
                        }
                    }
                    if (visible.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            "暂无阅读记录",
                            color = LabelSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                    items(visible, key = { it.id }) { book ->
                        val isReading = lastRead(book) > 0L
                        val pct = (progress(book) * 100).toInt().coerceIn(0, 100)
                        val status = if (!isReading) "UNREAD" else "${pct.toString().padStart(2, '0')}%"
                        val open = Modifier.clickable { onRead(book.id) }
                        @Composable fun Caption(modifier: Modifier) {
                            Column(modifier) {
                                Text(
                                    book.title,
                                    color = LabelPrimary,
                                    fontFamily = FontFamily.Serif,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = if (columns == 1) 16.sp else 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    if (isReading) {
                                        OrbisSignalDot(color = SignalVermilion, size = 4.dp)
                                        Spacer(Modifier.width(5.dp))
                                    }
                                    Text(
                                        listOf(status, groupOf(book)).filter(String::isNotBlank).joinToString(" · "),
                                        color = if (isReading) AnnotationGold else LabelSecondary,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        letterSpacing = 0.4.sp,
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Box(Modifier.size(32.dp).clickable { edit = book }, contentAlignment = Alignment.Center) {
                                        SfIcon("ellipsis", "管理分组", size = 14.dp, tint = LabelSecondary)
                                    }
                                }
                            }
                        }
                        if (columns == 1) {
                            Column {
                                Row(open.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Cover(book, Modifier.width(52.dp))
                                    Caption(Modifier.padding(start = 14.dp).weight(1f))
                                }
                                Box(Modifier.fillMaxWidth().padding(top = 12.dp).height(1.dp).background(Separator))
                            }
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
                    groups.forEach { g -> TextButton({ name = g }) { Text(g, color = SignalVermilion) } }
                }
            }
        }, confirmButton = {
            TextButton({
                prefs.edit().putString("group:" + book.id, name.trim()).apply()
                edit = null
                group = ""
                version++
            }) { Text("完成", color = SignalVermilion) }
        })
    }
}

@Composable
private fun Cover(book: Book, modifier: Modifier, onPaper: Boolean = false) {
    val ink = listOf(0xFF1F2329, 0xFF2B2420, 0xFF1D2824, 0xFF2A261E)
    Box(
        modifier
            .aspectRatio(0.7f)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(ink[Math.floorMod(book.title.hashCode(), ink.size)]))
            .border(1.dp, if (onPaper) PaperLine else HairlineRule, RoundedCornerShape(3.dp)),
    ) {
        Text(
            book.title,
            color = PaperBg,
            fontFamily = FontFamily.Serif,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(9.dp),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        book.cover?.let { AsyncImage(it, book.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}
