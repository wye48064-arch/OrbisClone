package com.wye.orbis.ui.books

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.wye.orbis.data.books.*
import com.wye.orbis.ui.components.OrbisDialog
import com.wye.orbis.ui.theme.*

private fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

@Composable
fun ReaderScreen(id: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val library = remember { BookLibrary(context) }
    var book by remember(id) { mutableStateOf<Book?>(null) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        book = library.bookById(id) ?: library.shelf().firstOrNull { it.id == id }
        error = book == null
    }
    Box(Modifier.fillMaxSize().background(PureBlack), contentAlignment = Alignment.Center) {
        if (error) TextButton(onBack) { Text("书籍不可用，返回书架", color = SystemBlue) }
        else book?.let { ReadingPages(it, library, onBack) } ?: CircularProgressIndicator(color = SystemBlue)
    }
}

@Composable
private fun ReadingPages(book: Book, library: BookLibrary, onBack: () -> Unit) {
    val prefs = library.prefs
    val id = book.id
    var chapter by remember { mutableIntStateOf(prefs.getInt("chapter:$id", 0).coerceIn(book.chapters.indices)) }
    var anchor by remember { mutableIntStateOf(prefs.getInt("offset:$id", 0)) }
    var controls by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf("") }
    var size by remember { mutableIntStateOf(prefs.getInt("size", 19)) }
    var spacing by remember { mutableIntStateOf(prefs.getInt("spacing", 10)) }
    var theme by remember { mutableIntStateOf(prefs.getInt("theme", 0)) }
    var serif by remember { mutableStateOf(prefs.getBoolean("serif", true)) }
    var brightness by remember { mutableFloatStateOf(prefs.getFloat("brightness", -1f)) }
    var marks by remember { mutableStateOf(prefs.getStringSet("marks:$id", emptySet()).orEmpty().toSet()) }
    var content by remember(chapter) { mutableStateOf<String?>(null) }
    var failed by remember(chapter) { mutableStateOf(false) }
    LaunchedEffect(chapter) {
        content = runCatching { library.chapter(book, chapter) }.getOrNull()
        failed = content == null
    }
    val window = LocalContext.current.activity()?.window
    DisposableEffect(window) {
        val old = window?.attributes?.screenBrightness ?: -1f
        onDispose { if (window != null) window.attributes = window.attributes.apply { screenBrightness = old } }
    }
    LaunchedEffect(brightness) {
        if (window != null) window.attributes = window.attributes.apply { screenBrightness = brightness }
    }
    LaunchedEffect(size, spacing, theme, serif, brightness) {
        prefs.edit().putInt("size", size).putInt("spacing", spacing).putInt("theme", theme)
            .putBoolean("serif", serif).putFloat("brightness", brightness).apply()
    }
    val paper = listOf(PureBlack, Color(0xFFF1E8D4), Color(0xFFF8F9FB))[theme]
    val ink = if (theme == 0) Color(0xFFDDDDDF) else Color(0xFF312F2B)
    val style = TextStyle(color = ink, fontSize = size.sp, lineHeight = (size + spacing).sp,
        fontFamily = if (serif) FontFamily.Serif else FontFamily.SansSerif)
    fun go(index: Int, offset: Int = 0) {
        chapter = index.coerceIn(book.chapters.indices)
        anchor = offset.coerceIn(0, book.lengths[chapter] - 1)
        panel = ""
    }
    fun jump(fraction: Float) {
        var chars = (fraction * (book.total - 1)).toInt()
        for ((i, length) in book.lengths.withIndex()) {
            if (chars < length) { go(i, chars); return }
            chars -= length
        }
    }
    val measurer = rememberTextMeasurer()
    val context = LocalContext.current
    val density = LocalDensity.current
    val dotPx = with(density) { 1.95.dp.toPx() }
    fun exitReading() {
        if (panel.isNotEmpty()) { panel = ""; return }
        if (ReadingParticleTransition.active) return
        ReadingParticleTransition.exit(
            appContext = context.applicationContext,
            bookId = book.id,
            coverFile = book.cover,
            title = book.title,
            dotSizePx = dotPx,
            onBackToDetail = onBack,
        )
    }
    BackHandler { exitReading() }
    Column(Modifier.fillMaxSize().background(paper).systemBarsPadding().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
            if (controls) TextButton({ exitReading() }) { Text("书架", color = SystemBlue) }
            Text(book.chapters[chapter], color = ink.copy(alpha = 0.68f), fontSize = 13.sp,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (controls) TextButton({ panel = "书签" }) { Text("书签", color = SystemBlue) }
        }
        val body = content
        if (failed) { Text("本章内容无法读取", color = ink); return@Column }
        if (body == null) { CircularProgressIndicator(color = SystemBlue); return@Column }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val pages = remember(body, style, width, height, measurer) {
                val layout = measurer.measure(AnnotatedString(body), style, constraints = Constraints(maxWidth = width))
                buildList {
                    add(0)
                    var first = 0
                    for (i in 1 until layout.lineCount) {
                        if (layout.getLineBottom(i) - layout.getLineTop(first) > height - 4) {
                            val start = layout.getLineStart(i)
                            if (start in 1 until body.length) add(start)
                            first = i
                        }
                    }
                }
            }
            val page = pages.indexOfLast { it <= anchor }.coerceAtLeast(0)
            val start = pages[page]
            val end = pages.getOrNull(page + 1) ?: body.length
            val finished = end == body.length && chapter == book.chapters.lastIndex
            val progress = if (finished) 1f else book.progress(chapter, start)
            LaunchedEffect(chapter, start, progress) {
                prefs.edit().putInt("chapter:$id", chapter).putInt("offset:$id", start)
                    .putLong("read:$id", System.currentTimeMillis()).putFloat("progress:$id", progress).apply()
            }
            fun turn(delta: Int) {
                val target = page + delta
                when {
                    target in pages.indices -> anchor = pages[target]
                    delta > 0 && chapter < book.chapters.lastIndex -> go(chapter + 1)
                    delta < 0 && chapter > 0 -> go(chapter - 1, Int.MAX_VALUE)
                    else -> controls = true
                }
            }
            val text = body.substring(start, end).trimEnd('\n')
            val lineHeightPx = with(density) { (size + spacing).sp.toPx() }
            val layoutInfo: androidx.compose.ui.text.TextLayoutResult? = remember(text, style, width) {
                if (text.isBlank() || width <= 0) null
                else runCatching { measurer.measure(AnnotatedString(text), style = style, constraints = Constraints(maxWidth = width)) }.getOrNull()
            }
            var lastReportedKey by remember { mutableIntStateOf(0) }
            Box(Modifier.fillMaxSize()
                .onGloballyPositioned { coords ->
                    val b = coords.boundsInRoot()
                    val key = b.hashCode() * 31 + (layoutInfo?.lineCount ?: 0) * 7 + text.hashCode()
                    if (key != lastReportedKey) {
                        lastReportedKey = key
                        val lines = layoutInfo?.let { res ->
                            (0 until minOf(res.lineCount, 48)).map { i ->
                                androidx.compose.ui.geometry.Rect(
                                    b.left + res.getLineLeft(i),
                                    b.top + res.getLineTop(i),
                                    b.left + res.getLineRight(i),
                                    b.top + res.getLineBottom(i),
                                )
                            }
                        }.orEmpty()
                        ReadingParticleTransition.reportReaderGeometry(b, lines, lineHeightPx)
                    }
                }
                .pointerInput(chapter, page, panel.isEmpty()) {
                    var totalDy = 0f
                    detectVerticalDragGestures(onDragStart = { totalDy = 0f }, onDragEnd = {
                        if (totalDy > 110.dp.toPx() && panel.isEmpty()) exitReading()
                    }) { change, dy ->
                        totalDy += dy
                        if (totalDy > 0f) change.consume()
                    }
                }
                .pointerInput(chapter, page, pages) {
                    detectTapGestures { pos ->
                        when {
                            pos.x < width * 0.28f -> turn(-1)
                            pos.x > width * 0.72f -> turn(1)
                            else -> controls = !controls
                        }
                    }
                }
                .pointerInput(chapter, page, pages) {
                    var drag = 0f
                    detectHorizontalDragGestures(onDragStart = { drag = 0f }, onDragEnd = {
                        if (kotlin.math.abs(drag) > 36.dp.toPx()) turn(if (drag < 0) 1 else -1)
                    }) { change, dx -> change.consume(); drag += dx }
                }) {
                AnimatedContent(start to text, transitionSpec = {
                    val sign = if (targetState.first > initialState.first) 1 else -1
                    slideInHorizontally(tween(200)) { it * sign } togetherWith
                        slideOutHorizontally(tween(200)) { -it * sign }
                }, label = "readingPage") { (_, pageText) ->
                    Text(pageText, Modifier.fillMaxSize().background(paper).graphicsLayer {
                        alpha = ReadingParticleTransition.readerTextAlpha
                    }, style = style)
                }
            }
            if (panel.isNotEmpty()) {
                val here = "$chapter:$start"
                OrbisDialog({ panel = "" }, title = { Text(panel, fontWeight = FontWeight.Bold) }, text = {
                    when (panel) {
                        "目录" -> LazyColumn(Modifier.heightIn(max = 440.dp)) {
                            itemsIndexed(book.chapters) { i, label ->
                                Text(label, color = if (chapter == i) SystemBlue else LabelPrimary,
                                    modifier = Modifier.fillMaxWidth().clickable { go(i) }.padding(vertical = 12.dp))
                            }
                        }
                        "书签" -> Column {
                            TextButton({
                                marks = if (here in marks) marks - here else marks + here
                                prefs.edit().putStringSet("marks:$id", marks).apply()
                            }) { Text(if (here in marks) "移除此页书签" else "添加此页书签", color = SystemBlue) }
                            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                                itemsIndexed(marks.sortedBy { it.substringBefore(':').toInt() }) { _, mark ->
                                    val c = mark.substringBefore(':').toInt()
                                    val pos = mark.substringAfter(':').toInt()
                                    Text("${book.chapters[c]} · ${(book.progress(c, pos)*100).toInt()}%",
                                        modifier = Modifier.fillMaxWidth().clickable { go(c, pos) }.padding(vertical = 12.dp))
                                }
                            }
                        }
                        else -> Column(Modifier.verticalScroll(rememberScrollState())) {
                            TextButton({ serif = !serif }) { Text(if (serif) "字体 · 衬线" else "字体 · 无衬线", color = SystemBlue) }
                            Text("字号  $size")
                            Slider(size.toFloat(), { size = it.toInt() }, valueRange = 14f..32f)
                            Text("行距  $spacing")
                            Slider(spacing.toFloat(), { spacing = it.toInt() }, valueRange = 4f..20f)
                            Row { listOf("夜间", "纸张", "明亮").forEachIndexed { i, name ->
                                TextButton({ theme = i }) { Text(name, color = if (theme == i) SystemBlue else LabelPrimary) }
                            } }
                            Text("亮度")
                            Slider(brightness.takeIf { it >= 0 } ?: 0.5f, { brightness = it }, valueRange = 0.03f..1f)
                            TextButton({ brightness = -1f }) { Text("跟随系统亮度", color = SystemBlue) }
                        }
                    }
                }, confirmButton = { TextButton({ panel = "" }) { Text("完成", color = SystemBlue) } })
            }
        }
        // 工具栏独立于正文尺寸，隐藏时不重新分页。
        val progress = book.progress(chapter, anchor)
        var preview by remember { mutableStateOf<Float?>(null) }
        Column(Modifier.height(90.dp)) {
            if (controls) {
                Slider(preview ?: progress, { preview = it }, onValueChangeFinished = {
                    preview?.let { jump(it) }
                    preview = null
                }, modifier = Modifier.height(38.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ panel = "目录" }) { Text("目录", color = SystemBlue) }
                    Text("${((preview ?: progress) * 100).toInt()}%", color = ink.copy(alpha = 0.65f), fontSize = 12.sp)
                    TextButton({ panel = "阅读设置" }) { Text("Aa", color = SystemBlue) }
                }
            } else Text("${(progress * 100).toInt()}%", color = ink.copy(alpha = 0.5f), fontSize = 12.sp)
        }
    }
}
