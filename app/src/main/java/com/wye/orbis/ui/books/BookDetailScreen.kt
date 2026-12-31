package com.wye.orbis.ui.books

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.wye.orbis.data.books.Book
import com.wye.orbis.data.books.BookLibrary
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.theme.LocalDark
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * Book detail page (aligns with the reference detail layout):
 * blurred cover ambient header, cover + title + author + chapter meta, expandable synopsis,
 * chapter catalog with current-chapter dot and order toggle, and the bottom two pill actions
 * ("移出书架 / 加回书架" and "继续阅读 / 开始阅读").
 *
 * Entering detail has NO particles. Particles run ONLY when tapping "继续阅读/开始阅读" or a chapter
 * (and when returning from the reader via exit reverse particles).
 */
@Composable
fun BookDetailScreen(
    id: String,
    autoPlay: Boolean,
    onBack: () -> Unit,
    onNavigateToReader: (String) -> Unit,
) {
    val context = LocalContext.current
    val library = remember { BookLibrary(context) }
    val prefs = library.prefs
    val dark = LocalDark.current
    val density = LocalDensity.current
    val paper = if (dark) Color(0xFF0B0E14) else Color(0xFFF6F7F9)
    val ink = if (dark) Color(0xFFF3F4F6) else Color(0xFF17181C)
    val sub = ink.copy(alpha = 0.60f)
    val card = if (dark) Color(0xFF171C26) else Color.White

    var book by remember(id) { mutableStateOf<Book?>(null) }
    var loaded by remember(id) { mutableStateOf(false) }
    var summary by remember(id) { mutableStateOf("") }
    var summaryExpanded by remember(id) { mutableStateOf(false) }
    var descending by rememberSaveable(id) { mutableStateOf(false) }
    var hidden by remember(id) { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var autoTriggered by remember(id) { mutableStateOf(false) }

    LaunchedEffect(id, tick) {
        val found = library.bookById(id)
        book = found
        hidden = library.isHiddenOnShelf(id)
        loaded = true
        if (found != null) {
            summary = runCatching {
                val raw = library.chapter(found, prefs.getInt("chapter:$id", 0).coerceIn(found.chapters.indices))
                raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && it != found.chapters.firstOrNull().orEmpty() }
                    .take(8).joinToString("").let { s ->
                        if (s.length < 40 && found.chapters.size > 1) {
                            val more = library.chapter(found, 1).replace(Regex("\\s+"), "")
                            (s + more).take(260)
                        } else s.take(260)
                    }
            }.getOrDefault("").ifBlank {
                "${found.author.ifBlank { "佚名" }} 所著的《${found.title}》，全书共 ${found.chapters.size} 章，约 ${(found.total / 10000.0).let { String.format("%.1f", it) }} 万字。点击下方按钮进入阅读。"
            }
        }
    }

    val currentChapter = if (book != null) prefs.getInt("chapter:$id", 0).coerceIn(book!!.chapters.indices) else 0
    val progress = if (book != null) prefs.getFloat("progress:$id", 0f).coerceIn(0f, 1f) else 0f
    val started = book != null && (prefs.contains("read:$id") || progress > 0f || currentChapter > 0)

    val dotSizePx = with(density) { 1.95.dp.toPx() }
    fun startReadingFrom(chapterIndex: Int, keepOffset: Boolean) {
        val b = book ?: return
        if (ReadingParticleTransition.active) return
        val safeIdx = chapterIndex.coerceIn(b.chapters.indices)
        val offset = if (keepOffset && safeIdx == prefs.getInt("chapter:$id", 0)) prefs.getInt("offset:$id", 0) else 0
        prefs.edit().putInt("chapter:$id", safeIdx).putInt("offset:$id", offset)
            .putLong("read:$id", System.currentTimeMillis()).apply()
        ReadingParticleTransition.enter(
            appContext = context.applicationContext,
            bookId = id,
            coverFile = b.cover,
            title = b.title,
            dotSizePx = dotSizePx,
            onNavigateToReader = { onNavigateToReader(id) },
        )
    }

    // auto=1 entry from Home action button: detail renders normally first, then immediately launches enter particle transition.
    LaunchedEffect(loaded, book?.id, autoPlay) {
        val b = book
        if (autoPlay && loaded && b != null && !autoTriggered) {
            autoTriggered = true
            withTimeoutOrNull(500L) {
                snapshotFlow { ReadingParticleTransition.coverRect }.first { it != null }
            }
            awaitFrame()
            awaitFrame()
            startReadingFrom(prefs.getInt("chapter:$id", 0).coerceIn(b.chapters.indices), keepOffset = true)
        }
    }

    OrbisGlassPage(background = paper) {
        Box(Modifier.fillMaxSize().background(paper)) {
            val b = book
            if (b != null) {
                // Blurred cover ambient top header fading to paper
                Box(Modifier.fillMaxWidth().height(330.dp)) {
                    AsyncImage(
                        model = b.cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            if (android.os.Build.VERSION.SDK_INT >= 31) {
                                renderEffect = android.graphics.RenderEffect.createBlurEffect(
                                    34f, 34f, android.graphics.Shader.TileMode.CLAMP
                                ).asComposeRenderEffect()
                            }
                            runCatching {}
                        }
                    )
                    Box(
                        Modifier.fillMaxSize().background(
                            Brush.verticalGradient(
                                listOf(paper.copy(0.58f), paper.copy(0.88f), paper)
                            )
                        )
                    )
                }
            }

            if (!loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = SystemBlue)
                }
            } else if (b == null) {
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    Text("书籍不可用，可能已被移出", color = ink, fontSize = 16.sp)
                    Spacer(Modifier.height(12.dp))
                    Text("返回", color = SystemBlue, modifier = Modifier.clickable(onClick = onBack).padding(12.dp))
                }
            } else {
                val indices: List<Int> = if (descending) b.chapters.indices.reversed().toList() else b.chapters.indices.toList()
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 138.dp),
                ) {
                    item("topbar") {
                        Row(
                            Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlasmioIconButton(onClick = onBack, size = 44.dp) {
                                SfIcon("chevron.left", "返回", tint = ink, size = 20.dp)
                            }
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    item("hero") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp)) {
                            Box(
                                Modifier.width(110.dp).height(152.dp)
                                    .onGloballyPositioned { coords ->
                                        val r = coords.boundsInRoot()
                                        ReadingParticleTransition.reportCoverBounds(r)
                                    }
                            ) {
                                Box(
                                    Modifier.fillMaxSize()
                                        .graphicsLayer {
                                            alpha = if (ReadingParticleTransition.active) {
                                                ((ReadingParticleTransition.progress - 0.06f) / 0.14f).coerceIn(0f, 1f)
                                            } else 1f
                                        }
                                        .shadow(14.dp, RoundedCornerShape(7.dp), clip = false)
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(card),
                                ) {
                                    if (b.cover != null) {
                                        AsyncImage(b.cover, b.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    } else {
                                        com.wye.orbis.ui.components.DefaultArtwork(
                                            com.wye.orbis.ui.components.ArtworkKind.Book,
                                            b.id.hashCode(), Modifier.fillMaxSize()
                                        )
                                        Text(b.title, Modifier.align(Alignment.Center).padding(10.dp),
                                            color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    }
                                    Box(
                                        Modifier.fillMaxHeight().width(7.dp).background(
                                            Brush.horizontalGradient(
                                                listOf(Color.Black.copy(0.5f), Color.White.copy(0.18f), Color.Transparent)
                                            )
                                        )
                                    )
                                }
                            }
                            Column(Modifier.weight(1f).padding(start = 20.dp, top = 2.dp)) {
                                Text(b.title, color = ink, fontSize = 21.sp, lineHeight = 27.sp,
                                    fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                Text("作者：${b.author.ifBlank { "佚名" }}", color = ink, fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 10.dp), maxLines = 1,
                                    overflow = TextOverflow.Ellipsis)
                                Text("${b.chapters.size} 章 · 约 ${String.format("%.1f", b.total / 10000.0)} 万字",
                                    color = sub, fontSize = 13.sp, modifier = Modifier.padding(top = 7.dp))
                                Box(
                                    Modifier.padding(top = 10.dp).clip(RoundedCornerShape(5.dp))
                                        .background(SystemBlue.copy(0.13f)).padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(if (started) "在读 · ${(progress * 100).roundToInt()}%" else "本地藏书 · 离线可读",
                                        color = SystemBlue, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                    item("summary") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 24.dp)) {
                            Text("简介", color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text(summary, color = ink.copy(0.86f), fontSize = 15.sp, lineHeight = 24.sp,
                                maxLines = if (summaryExpanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 10.dp))
                            if (summary.length > 110) {
                                Row(
                                    Modifier.clickable { summaryExpanded = !summaryExpanded }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(if (summaryExpanded) "收起" else "展开全部", color = sub, fontSize = 13.sp)
                                    Spacer(Modifier.width(4.dp))
                                    SfIcon(if (summaryExpanded) "chevron.up" else "chevron.down", null, tint = sub, size = 12.dp)
                                }
                            }
                        }
                    }
                    item("catalog_header") {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 20.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("目录", color = ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("  ${b.chapters.size} 章", color = sub, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(if (descending) "倒序" else "正序", color = sub, fontSize = 13.sp,
                                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(ink.copy(0.06f))
                                    .clickable { descending = !descending }.padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                    items(count = b.chapters.size, key = { "ch_${indices.getOrElse(it) { -1 }}" }) { pos ->
                        val i = indices.getOrNull(pos) ?: return@items
                        val isCurrent = i == currentChapter
                        Column {
                            Row(
                                Modifier.fillMaxWidth().clickable { startReadingFrom(i, keepOffset = false) }
                                    .padding(horizontal = 24.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(Modifier.width(16.dp), contentAlignment = Alignment.Center) {
                                    if (isCurrent) Box(Modifier.size(5.dp).clip(CircleShape).background(SystemBlue))
                                }
                                Text(String.format("%02d", i + 1), color = if (isCurrent) SystemBlue else sub,
                                    fontSize = 13.sp, modifier = Modifier.width(34.dp))
                                Text(b.chapters[i], color = if (isCurrent) ink else ink.copy(0.88f),
                                    fontSize = 15.sp, fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            }
                            Box(Modifier.fillMaxWidth().padding(start = 64.dp).height(0.5.dp).background(ink.copy(0.07f)))
                        }
                    }
                }

                // Bottom floating capsules with soft paper gradient protection
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(
                        Brush.verticalGradient(listOf(Color.Transparent, paper.copy(0.88f), paper))
                    ).navigationBarsPadding().padding(horizontal = 22.dp, vertical = 14.dp)
                ) {
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            Modifier.weight(0.94f).height(62.dp).shadow(6.dp, RoundedCornerShape(31.dp))
                                .clip(RoundedCornerShape(31.dp)).background(card)
                                .clickable {
                                    val next = !hidden
                                    library.setHiddenOnShelf(id, next)
                                    hidden = next
                                    tick++
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            SfIcon(if (hidden) "bookmark.fill" else "bookmark", null,
                                tint = if (hidden) SystemBlue else ink, size = 18.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(if (hidden) "加回书架" else "移出书架", color = ink, fontSize = 15.sp,
                                fontWeight = FontWeight.Medium)
                        }
                        Row(
                            Modifier.weight(1.16f).height(62.dp).shadow(6.dp, RoundedCornerShape(31.dp))
                                .clip(RoundedCornerShape(31.dp)).background(card)
                                .clickable {
                                    startReadingFrom(
                                        prefs.getInt("chapter:$id", 0).coerceIn(b.chapters.indices),
                                        keepOffset = true,
                                    )
                                }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                Modifier.size(32.dp).clip(CircleShape).background(SystemBlue.copy(0.13f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon("play.fill", null, tint = SystemBlue, size = 13.dp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(if (started) "继续阅读" else "开始阅读", color = ink,
                                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text("${(progress * 100).roundToInt()}% · ${b.chapters.getOrNull(currentChapter).orEmpty().take(8)}",
                                    color = sub, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}
