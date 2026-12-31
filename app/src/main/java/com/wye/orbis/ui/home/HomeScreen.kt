package com.wye.orbis.ui.home

import androidx.compose.foundation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.books.Book
import com.wye.orbis.data.books.BookLibrary
import com.wye.orbis.data.video.*
import com.wye.orbis.ui.components.*
import com.wye.orbis.ui.navigation.OrbisTab
import com.wye.orbis.ui.theme.*
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class Shelf(val tab: OrbisTab, val label: String, val color: Color, val filters: List<String>) {
    Books(OrbisTab.Books, "书区", Color(0xFF76ACFF), listOf("全部", "在读", "收藏")),
    Music(OrbisTab.Audio, "音区", Color(0xFF79CCFF), listOf("在听", "收藏")),
    Movies(OrbisTab.Video, "影区", Color(0xFF97B8E6), listOf("在看", "收藏", "已看完")),
}

private val Shelf.symbol: String
    get() = when (this) {
        Shelf.Books -> "book"
        Shelf.Music -> "music.note"
        Shelf.Movies -> "film"
    }

private val Shelf.orbitKind: OrbitKind
    get() = when (this) {
        Shelf.Books -> OrbitKind.Book
        Shelf.Music -> OrbitKind.Music
        Shelf.Movies -> OrbitKind.Movie
    }

private data class Edition(
    val id: String,
    val title: String,
    val caption: String,
    val cover: Any?,
    val action: String,
    val progress: Float? = null,
    val open: () -> Unit,
)

@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onTab: (OrbisTab) -> Unit,
    onRead: (String) -> Unit,
    onMusic: () -> Unit,
    onDetail: (VideoBrief) -> Unit,
    onOpenBook: (id: String, auto: Boolean) -> Unit = { id, _ -> onRead(id) },
) {
    val context = LocalContext.current
    val app = (context.applicationContext as OrbisApplication).container
    val library = remember { BookLibrary(context) }
    val prefs = library.prefs
    var books by remember { mutableStateOf<List<Book>>(emptyList()) }
    var stars by remember { mutableStateOf(emptySet<String>()) }
    var revision by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { revision++; onPauseOrDispose {} }
    LaunchedEffect(revision) {
        books = library.shelf()
        stars = prefs.getStringSet("favorites", null).orEmpty().toSet()
    }
    val recent by app.musicLibraryStore.recentTracks.collectAsStateWithLifecycle(emptyList())
    val positions by app.musicLibraryStore.positions.collectAsStateWithLifecycle(emptyMap())
    val liked by app.musicLibraryStore.likedTracks.collectAsStateWithLifecycle(emptyList())
    val videos by app.videoLibraryStore.progressList.collectAsStateWithLifecycle(emptyList())
    val saved by app.videoLibraryStore.favorites.collectAsStateWithLifecycle(emptyList())
    val settings by app.videoSettingsStore.settings.collectAsStateWithLifecycle(VideoSourceConfig())
    val mini = app.currentMusicPlayback()?.queueManager?.currentTrack?.collectAsStateWithLifecycle()?.value
    var selected by rememberSaveable { mutableStateOf(Shelf.Books) }
    var shown by remember { mutableStateOf(selected) }
    // Tab or filter changes now switch content immediately; ArchiveOrbit plays the 3D flip-in
    // (rotationX 60 -> 0 spring). No dot-matrix / halftone / particles on switching.
    LaunchedEffect(selected) { shown = selected }
    var filters by rememberSaveable { mutableStateOf(IntArray(Shelf.entries.size)) }
    val filter = filters[shown.ordinal]
    fun progress(book: Book) = prefs.getFloat("progress:" + book.id, 0f).coerceIn(0f, 1f)
    val editions = remember(shown, filter, books, stars, revision, recent, positions, liked, videos, saved, settings.imageBase) {
        when (shown) {
            Shelf.Books -> books.filter {
                when (filter) {
                    1 -> prefs.contains("read:" + it.id) && progress(it) < 1f
                    2 -> it.id in stars
                    else -> true
                }
            }.map { book ->
                val started = prefs.contains("read:" + book.id)
                val chapter = book.chapters.getOrNull(prefs.getInt("chapter:" + book.id, 0)).orEmpty()
                Edition(book.id, book.title,
                    if (started) chapter else book.author.ifBlank { "共 ${book.chapters.size} 章" },
                    book.cover, if (started) "继续阅读" else "开始阅读", progress(book).takeIf { started }
                ) { onOpenBook(book.id, true) }
            }
            Shelf.Music -> {
                val tracks = (if (filter == 0) recent else liked).filterNot { it.isPlaceholder }.distinctBy { it.id }
                tracks.mapIndexed { index, track ->
                    val ms = positions[track.id]?.takeIf { it > 0 && (track.durationMs <= 0 || it < track.durationMs) } ?: 0L
                    Edition(track.id, track.title, listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                        track.coverUrl, if (ms > 0) "继续播放" else "播放",
                        if (track.durationMs > 0) ms.toFloat() / track.durationMs else null) {
                        val playback = app.musicPlayback
                        if (playback.queueManager.currentTrack.value?.id != track.id) playback.playQueue(tracks, index, ms)
                        else if (!playback.queueManager.isPlaying.value) playback.queueManager.togglePlayPause()
                        onMusic()
                    }
                }
            }
            Shelf.Movies -> if (filter == 1) {
                saved.sortedByDescending { it.addedAt }.map { movie ->
                    Edition(movie.key, movie.title, movie.year, imageUrl(settings.imageBase, "w500", movie.posterPath ?: movie.backdropPath),
                        "影片详情") { onDetail(movie.toBrief()) }
                }
            } else videos.sortedByDescending { it.updatedAt }.filter {
                val finished = it.durationMs > 0 && it.positionMs >= it.durationMs
                finished == (filter == 2)
            }.map { movie ->
                val minutes = movie.positionMs / 60000
                Edition(movie.key, movie.title,
                    if (filter == 2) "已看完" else if (minutes > 0) "已看 $minutes 分钟" else "已看 ${movie.positionMs / 1000} 秒",
                    imageUrl(settings.imageBase, "w500", movie.posterPath ?: movie.backdropPath),
                    "影片详情",
                    if (movie.durationMs > 0) (movie.positionMs.toFloat() / movie.durationMs).coerceIn(0f, 1f) else null
                ) { onDetail(VideoBrief(
                    mediaType = MediaType.from(movie.mediaType) ?: MediaType.Movie,
                    tmdbId = movie.tmdbId, title = movie.title, posterPath = movie.posterPath,
                    backdropPath = movie.backdropPath, year = movie.year.orEmpty(), score = null, overview = "",
                    sourceId = movie.sourceId.orEmpty().ifBlank { VideoSourceIds.TMDB },
                    vodId = movie.vodId.orEmpty()
                )) }
            }
        }
    }
    val mode = remember { context.getSharedPreferences("appearance", 0) }
    val appearance = LocalAppearance.current
    val theme = appearance.mode
    val dark = LocalDark.current
    val palette = remember(dark, androidx.compose.ui.platform.LocalConfiguration.current) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    val ink = if (dark) Color.White else Color(0xFF111216)
    val canvas = if (dark) Color(0xFF030509) else Color(0xFFF7F8FB)
    val tint = if (appearance.monet) SystemBlue else lerp(shown.color, palette.primary, .48f)
    var expanded by remember { mutableStateOf(false) }
    var gridOpenExternal by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(expanded) { expanded = false }
    OrbisGlassPage(background = canvas) {
        Box(Modifier.fillMaxSize().pointerInput(expanded || gridOpenExternal) {
            if (!expanded && !gridOpenExternal) {
                var dx = 0f
                detectHorizontalDragGestures(
                    onDragStart = { dx = 0f },
                    onDragEnd = {
                        if (abs(dx) > minOf(size.width * .17f, 68.dp.toPx())) {
                            val step = if (dx < 0) 1 else -1
                            selected = Shelf.entries[Math.floorMod(selected.ordinal + step, Shelf.entries.size)]
                        }
                    },
                ) { change, distance -> change.consume(); dx += distance }
            }
        }.drawWithCache {
            val brush = Brush.radialGradient(listOf(lerp(canvas, tint, if (dark) .16f else .055f), canvas),
                center = Offset(size.width / 2f, size.height / 2f), radius = size.maxDimension.coerceAtLeast(1f) * .62f)
            onDrawBehind { drawRect(brush) }
        }) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(bottom = if (mini == null) 86.dp else 146.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.Top) {
                    Column(horizontalAlignment = Alignment.Start) {
                        GlasmioMenu(
                            expanded = expanded,
                            onExpandedChange = { expanded = it },
                            itemCount = Shelf.entries.size,
                            anchor = { open ->
                                GlasmioButton(onClick = open) {
                                    Text(selected.label, color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.width(7.dp))
                                    SfIcon(if (gridOpenExternal) "chevron.up" else "chevron.down", "切换区域", tint = ink, size = 12.dp)
                                }
                            },
                        ) { backdrop, close ->
                            Shelf.entries.forEach { shelf ->
                                GlasmioMenuItem(
                                    shelf.label,
                                    {
                                        close()
                                        selected = shelf
                                    },
                                    systemName = if (selected == shelf) "checkmark" else shelf.symbol,
                                    backdrop = backdrop,
                                )
                            }
                        }
                        val totalCount = editions.size
                        val countLabel = when (shown) {
                            Shelf.Books -> if (filter == 2) "$totalCount 本收藏" else "$totalCount 本藏书"
                            Shelf.Music -> "$totalCount 首歌曲"
                            Shelf.Movies -> if (filter == 1) "$totalCount 部收藏" else "$totalCount 部影片"
                        }
                        Text("—  $countLabel", color = ink.copy(0.52f), fontSize = 11.sp,
                            modifier = Modifier.padding(start = 6.dp, top = 4.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    var choosing by remember { mutableStateOf(false) }
                    GlasmioMenu(expanded = choosing, onExpandedChange = { choosing = it }, itemCount = 3,
                        anchor = { open ->
                            GlasmioIconButton(onClick = open, size = 44.dp) {
                                // Drawn vector sun / crescent (SF subset font lacks sun.max / moon strings -> gear fallback)
                                Canvas(Modifier.size(19.dp)) {
                                    val r = size.minDimension * 0.5f
                                    val cx = size.width * 0.5f
                                    val cy = size.height * 0.5f
                                    if (dark) {
                                        val moonPath = androidx.compose.ui.graphics.Path().apply {
                                            addOval(androidx.compose.ui.geometry.Rect(cx - r * .85f, cy - r * .85f, cx + r * .85f, cy + r * .85f))
                                        }
                                        val cutPath = androidx.compose.ui.graphics.Path().apply {
                                            addOval(androidx.compose.ui.geometry.Rect(cx - r * .45f, cy - r * .92f, cx + r * 1.15f, cy + r * .58f))
                                        }
                                        val crescent = androidx.compose.ui.graphics.Path.combine(
                                            androidx.compose.ui.graphics.PathOperation.Difference, moonPath, cutPath
                                        )
                                        drawPath(crescent, ink)
                                    } else {
                                        drawCircle(ink, radius = r * 0.44f, center = Offset(cx, cy))
                                        for (i in 0 until 8) {
                                            val a = (i * Math.PI / 4.0).toFloat()
                                            val c = kotlin.math.cos(a)
                                            val s = kotlin.math.sin(a)
                                            drawLine(
                                                ink,
                                                Offset(cx + c * r * 0.62f, cy + s * r * 0.62f),
                                                Offset(cx + c * r * 0.95f, cy + s * r * 0.95f),
                                                strokeWidth = 2.4.dp.toPx(),
                                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                            )
                                        }
                                    }
                                }
                            }
                        }) { backdrop, close ->
                        listOf("跟随系统", "浅色", "深夜").forEachIndexed { index, label ->
                            GlasmioMenuItem(label, {
                                close()
                                mode.edit().putInt("home", index).apply()
                            }, systemName = if (theme == index) "checkmark" else listOf("gearshape","sun.max","moon.fill")[index],
                                backdrop = backdrop)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
                    .horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    selected.filters.forEachIndexed { i, label ->
                        val active = filters[selected.ordinal] == i
                        Text(label, Modifier.clip(CircleShape)
                            .background(if (active) SystemBlue.copy(.16f) else ink.copy(.055f))
                            .border(.7.dp, if (active) SystemBlue.copy(.5f) else ink.copy(.16f), CircleShape)
                            .clickable {
                                if (filters[selected.ordinal] != i) {
                                    filters = filters.copyOf().apply { this[selected.ordinal] = i }
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                            color = if (active) (if (appearance.monet) lerp(SystemBlue, ink, if (dark) .28f else .38f) else if (dark) Color(0xFF76B8FF) else Color(0xFF0063CF)) else ink.copy(.72f),
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    ArchiveOrbit(
                        shelf = shown,
                        filter = filter,
                        items = editions,
                        stars = stars,
                        ink = ink,
                        dark = dark,
                        paused = expanded,
                        onGridOpenChange = { gridOpenExternal = it },
                        toggleStar = { id ->
                            stars = if (id in stars) stars - id else stars + id
                            prefs.edit().putStringSet("favorites", stars).apply()
                        },
                        openLibrary = { onTab(shown.tab) },
                        openCover = { edition ->
                            if (shelfIsBook(shown)) onOpenBook(edition.id, false) else edition.open()
                        },
                    )
                }
            }
        }
    }
}

private fun shelfIsBook(shelf: Shelf) = shelf == Shelf.Books

private fun com.wye.orbis.data.video.VideoFavorite.toBrief(): VideoBrief = VideoBrief(
    mediaType = MediaType.from(mediaType) ?: MediaType.Movie,
    tmdbId = tmdbId,
    title = title,
    posterPath = posterPath,
    backdropPath = backdropPath,
    year = year.orEmpty(),
    score = null,
    overview = "",
    sourceId = sourceId.orEmpty().ifBlank { VideoSourceIds.TMDB },
    vodId = vodId.orEmpty(),
)

@Composable
private fun rememberOrbitVisuals(items: List<Edition>, kind: OrbitKind): Pair<Map<String, OrbitBookVisual>, Map<String, OrbitBookVisual>> {
    val context = LocalContext.current
    val tw = if (kind == OrbitKind.Music) 320 else 300
    val th = if (kind == OrbitKind.Music) 320 else 420
    val placeholders = remember(items, kind, tw, th) {
        items.associate { ed ->
            ed.id to OrbitBookVisual(ed.id, ed.title, kind, proceduralCoverBitmap(ed.title, kind).asImageBitmap())
        }
    }
    val loaded = remember(items, kind) { mutableStateMapOf<String, OrbitBookVisual>() }
    LaunchedEffect(items, kind) {
        val pending = items.filter { it.cover != null && !loaded.containsKey(it.id) }
        if (pending.isEmpty()) return@LaunchedEffect
        val decoded = withContext(Dispatchers.IO) {
            pending.mapNotNull { ed ->
                runCatching {
                    val req = ImageRequest.Builder(context).data(ed.cover).size(tw, th).allowHardware(false).build()
                    val res = context.imageLoader.execute(req)
                    val dr = (res as? SuccessResult)?.drawable ?: return@runCatching null
                    val iw = dr.intrinsicWidth.coerceAtLeast(1)
                    val ih = dr.intrinsicHeight.coerceAtLeast(1)
                    val full = android.graphics.Bitmap.createBitmap(iw, ih, android.graphics.Bitmap.Config.ARGB_8888)
                    val c = android.graphics.Canvas(full)
                    dr.setBounds(0, 0, iw, ih)
                    dr.draw(c)
                    val scale = max(tw.toFloat() / iw, th.toFloat() / ih)
                    val cw = (tw / scale).toInt().coerceIn(1, iw)
                    val ch = (th / scale).toInt().coerceIn(1, ih)
                    val left = ((iw - cw) / 2).coerceAtLeast(0)
                    val top = ((ih - ch) / 2).coerceAtLeast(0)
                    val cropped = android.graphics.Bitmap.createBitmap(full, left, top, cw, ch)
                    val out = if (cw == tw && ch == th) cropped else android.graphics.Bitmap.createScaledBitmap(cropped, tw, th, true)
                    ed.id to OrbitBookVisual(ed.id, ed.title, kind, out.asImageBitmap())
                }.getOrNull()
            }
        }
        for (r in decoded) loaded[r.first] = r.second
    }
    return placeholders to loaded
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArchiveOrbit(
    shelf: Shelf,
    filter: Int,
    items: List<Edition>,
    stars: Set<String>,
    ink: Color,
    dark: Boolean,
    paused: Boolean,
    onGridOpenChange: (Boolean) -> Unit,
    toggleStar: (String) -> Unit,
    openLibrary: () -> Unit,
    openCover: (Edition) -> Unit,
) {
    val center = 100_000
    val count = items.size.coerceAtLeast(1)
    fun itemIndex(page: Int) = Math.floorMod(page - center, count)
    val slots = rememberSaveable { IntArray(Shelf.entries.size * 3) }
    val slot = shelf.ordinal * 3 + filter
    val pager = key(slot) { rememberPagerState(initialPage = center + slots[slot]) { 2 * center + 1 } }
    val scope = rememberCoroutineScope()
    LaunchedEffect(pager, items.size) {
        snapshotFlow { pager.settledPage }.collect { page ->
            if (items.isNotEmpty()) slots[slot] = itemIndex(page)
            if (page < 1000 || page > 2 * center - 1000) pager.scrollToPage(center + itemIndex(page))
        }
    }

    // Flip-in entrance on shelf or filter switch: rotationX offset 60 -> 0 spring. No particles.
    val enter = remember { Animatable(1f) }
    LaunchedEffect(shelf, filter) {
        enter.snapTo(0f)
        enter.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 300f))
    }

    val density = LocalDensity.current
    val kind = shelf.orbitKind
    val (placeholders, loadedVisuals) = rememberOrbitVisuals(items, kind)
    val painter = remember { Book3DPainter() }

    var gridMode by remember { mutableStateOf(false) }
    var gridVisible by remember { mutableStateOf(false) }
    var openCenterIndex by remember { mutableIntStateOf(0) }

    fun currentOrbitIdx(): Int = itemIndex(pager.currentPage)

    fun openGrid() {
        if (gridVisible || items.isEmpty()) return
        openCenterIndex = currentOrbitIdx()
        gridMode = true
        gridVisible = true
        onGridOpenChange(true)
    }

    fun closeGrid(targetIndex: Int? = null, animatePager: Boolean = true) {
        if (!gridVisible || !gridMode) return
        gridMode = false
        val pageNow = pager.currentPage
        val curIdx = currentOrbitIdx()
        val target = if (targetIndex != null) {
            val d = Math.floorMod(targetIndex - curIdx + count / 2, count) - count / 2
            pageNow + d
        } else pageNow
        if (targetIndex != null && animatePager) {
            scope.launch {
                pager.animateScrollToPage(target, animationSpec = spring(dampingRatio = 0.85f, stiffness = 300f))
            }
        }
        scope.launch {
            delay(if (targetIndex != null) 560L else 470L)
            gridVisible = false
            onGridOpenChange(false)
            if (targetIndex != null) {
                val pNow = pager.currentPage
                val idxNow = itemIndex(pNow)
                val rem = Math.floorMod(targetIndex - idxNow + count / 2, count) - count / 2
                if (rem != 0) pager.scrollToPage(pNow + rem)
            }
        }
    }

    androidx.activity.compose.BackHandler(gridVisible) { closeGrid(null, animatePager = false) }

    val currentIdx = currentOrbitIdx()
    val current = items.getOrNull(currentIdx)
    val emptyTitle = when {
        shelf.filters[filter] == "收藏" -> "还没有收藏"
        shelf == Shelf.Books && filter == 0 -> "从一本书开始"
        shelf == Shelf.Books -> "暂无在读书籍"
        shelf == Shelf.Music -> "最近没有播放"
        filter == 2 -> "还没有看完的影片"
        else -> "暂无在看的影片"
    }
    val hint = when {
        shelf == Shelf.Books && filter == 0 -> "支持导入 TXT 和 EPUB"
        shelf == Shelf.Books && filter == 2 -> "在书架上点爱心收藏书籍"
        shelf == Shelf.Books -> "打开书籍后，可在这里继续阅读"
        shelf == Shelf.Music && filter == 1 -> "喜欢的歌曲会出现在这里"
        shelf == Shelf.Music -> "在音乐库里导入音源，开始聆听"
        filter == 1 -> "在影片详情页点爱心收藏"
        else -> "在影库选择一部影片开始观看"
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val maxH = maxHeight
        val maxW = maxWidth
        val compact = maxH < 380.dp
        val horizontal = maxW > maxH * 1.4f
        var stageCenterInRoot by remember { mutableStateOf(Offset.Zero) }

        val stage: @Composable (Modifier) -> Unit = { area ->
            BoxWithConstraints(area) {
                val stageH = maxHeight
                val stageW = maxWidth
                val coverHeight = when (shelf) {
                    Shelf.Music -> minOf(stageH * 0.44f, stageW * 0.66f, 236.dp)
                    else -> minOf(stageH * 0.49f, stageW * 0.74f, 258.dp)
                }
                val coverWidth = if (shelf == Shelf.Music) coverHeight else coverHeight * 0.71f
                val coverHeightPx = with(density) { coverHeight.toPx() }
                val coverWidthPx = with(density) { coverWidth.toPx() }

                Box(
                    Modifier.fillMaxSize().onGloballyPositioned { coords ->
                        stageCenterInRoot = coords.boundsInRoot().center
                    }
                ) {
                    // Ghost companion copies drawn outside pager when <= 1 item (spec point 6)
                    if (items.size <= 1 && !gridVisible) {
                        val ghostOffset = remember { Animatable(0f) }
                        val ghostScope = rememberCoroutineScope()
                        Box(
                            Modifier.fillMaxSize()
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures(
                                        onDragStart = { ghostScope.launch { ghostOffset.stop() } },
                                        onDragEnd = {
                                            ghostScope.launch {
                                                ghostOffset.animateTo(0f, spring(dampingRatio = 0.58f, stiffness = 260f))
                                            }
                                        },
                                        onDragCancel = {
                                            ghostScope.launch {
                                                ghostOffset.animateTo(0f, spring(dampingRatio = 0.58f, stiffness = 260f))
                                            }
                                        },
                                    ) { change, dy ->
                                        change.consume()
                                        scope.launch {
                                            ghostOffset.snapTo((ghostOffset.value - dy / (coverHeightPx * 0.42f)).coerceIn(-1.4f, 1.4f))
                                        }
                                    }
                                },
                        ) {
                            val ghostVisual = current?.let { loadedVisuals[it.id] ?: placeholders[it.id] }
                                ?: OrbitBookVisual("ghost", "Orbis", kind, proceduralCoverBitmap("Orbis", kind).asImageBitmap())
                            Canvas(Modifier.fillMaxSize()) {
                                val g = ghostOffset.value
                                val cx = size.width * 0.5f
                                val cy = size.height * 0.5f
                                val topS = (-1f + g * 0.85f).coerceIn(-2.4f, -0.15f)
                                val botS = (1f + g * 0.85f).coerceIn(0.15f, 2.4f)
                                val topPose = orbitPoseFor(topS, coverHeightPx, Offset(cx, cy))
                                val bottomPose = orbitPoseFor(botS, coverHeightPx, Offset(cx, cy))
                                painter.draw(this, ghostVisual, topPose.x, topPose.y,
                                    coverWidthPx, coverHeightPx, topPose.copy(alpha = (topPose.alpha * 0.55f).coerceAtMost(0.5f), shadow = 0f))
                                painter.draw(this, ghostVisual, bottomPose.x, bottomPose.y,
                                    coverWidthPx, coverHeightPx, bottomPose.copy(alpha = (bottomPose.alpha * 0.55f).coerceAtMost(0.5f), shadow = 0f))
                            }
                        }
                    }

                    // Headless pager for swipe/fling/snap mechanics; visible 3D stack drawn on one shared Canvas.
                    VerticalPager(
                        state = pager,
                        contentPadding = PaddingValues(vertical = ((stageH - coverHeight) / 2f).coerceAtLeast(0.dp)),
                        pageSpacing = 0.dp,
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize(),
                        overscrollEffect = null,
                        userScrollEnabled = !paused && !gridVisible && items.size > 1,
                        flingBehavior = PagerDefaults.flingBehavior(
                            state = pager,
                            pagerSnapDistance = PagerSnapDistance.atMost(6),
                            snapAnimationSpec = spring(dampingRatio = 0.85f, stiffness = 300f),
                        ),
                    ) { Box(Modifier.fillMaxSize()) }

                    // Shared orbit Canvas — zero recomposition while scrolling track (only draw phase reads pager offset)
                    if (!gridVisible) {
                        val hitRects = remember { Array(7) { Rect.Zero } }
                        val hitK = remember { IntArray(7) }
                        val drawOrderScratch = remember { IntArray(7) { it - 3 } }
                        val fallbackTitle = current?.title ?: "Orbis"
                        val fallbackVisual = remember(fallbackTitle, kind) {
                            OrbitBookVisual(
                                "fallback", fallbackTitle, kind,
                                current?.let { proceduralCoverBitmap(it.title, kind).asImageBitmap() }
                                    ?: proceduralCoverBitmap("Orbis", kind).asImageBitmap(),
                            )
                        }
                        Canvas(
                            Modifier
                                .fillMaxSize()
                                .orbitStageGestures(
                                    enabled = !paused && !gridVisible,
                                    onTap = { tap ->
                                        var handled = false
                                        val order = (0..6).sortedBy { if (it == 3) -1f else abs(it - 3).toFloat() }
                                        for (slotI in order) {
                                            if (hitRects[slotI].contains(tap) && items.isNotEmpty()) {
                                                if (slotI == 3) {
                                                    val c = current
                                                    if (c != null) openCover(c) else openLibrary()
                                                } else {
                                                    val pageForK = pager.currentPage + hitK[slotI]
                                                    scope.launch { pager.animateScrollToPage(pageForK) }
                                                }
                                                handled = true
                                                break
                                            }
                                        }
                                        if (!handled) {
                                            val c = current
                                            if (c != null) openCover(c) else openLibrary()
                                        }
                                    },
                                    onLongPress = { openGrid() },
                                    onPinchExpand = { openGrid() },
                                )
                        ) {
                            val cp = pager.currentPage
                            val frac = pager.currentPageOffsetFraction
                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val enterRot = (1f - enter.value) * 60f
                            // Insertion sort -3..3 descending by abs(k + frac) on preallocated array (no per-frame List alloc)
                            for (i in 0 until 7) drawOrderScratch[i] = i - 3
                            for (i in 1 until 7) {
                                val keyV = drawOrderScratch[i]
                                val keyD = abs(keyV + frac)
                                var j = i - 1
                                while (j >= 0 && abs(drawOrderScratch[j] + frac) < keyD) {
                                    drawOrderScratch[j + 1] = drawOrderScratch[j]
                                    j--
                                }
                                drawOrderScratch[j + 1] = keyV
                            }
                            for (i in 0 until 7) {
                                val k = drawOrderScratch[i]
                                val slotI = k + 3
                                val s = k + frac
                                // 0 items: orbit layer draws nothing (only the two ghost companions below/above).
                                // 1 item: orbit layer draws ONLY the center item; neighbors are ghost companions.
                                if (items.isEmpty() || (items.size == 1 && k != 0) || abs(s) > 2.85f) {
                                    hitRects[slotI] = Rect.Zero
                                    hitK[slotI] = 0
                                    continue
                                }
                                val pose = orbitPoseFor(s, coverHeightPx, Offset(cx, cy), enterRotation = enterRot)
                                hitK[slotI] = k
                                hitRects[slotI] = Rect(
                                    pose.x - coverWidthPx * pose.scale * 0.5f,
                                    pose.y - coverHeightPx * pose.scale * 0.28f,
                                    pose.x + coverWidthPx * pose.scale * 0.5f,
                                    pose.y + coverHeightPx * pose.scale * 0.28f,
                                )
                                val ed = items.getOrNull(itemIndex(cp + k))
                                val visual = if (ed != null) loadedVisuals[ed.id] ?: placeholders[ed.id] else null
                                val useVisual = visual ?: fallbackVisual
                                painter.draw(this, useVisual, pose.x, pose.y, coverWidthPx, coverHeightPx, pose,
                                    shadowTint = if (dark) 0xAA000000.toInt() else 0x4A000000)
                            }
                        }
                    }

                    if (gridVisible) {
                        OrbitGridOverlay(
                            items = items,
                            currentOrbitIndex = currentIdx,
                            openCenterIndex = openCenterIndex,
                            gridMode = gridMode,
                            coverWidthPx = coverWidthPx,
                            coverHeightPx = coverHeightPx,
                            stageCenterInRoot = stageCenterInRoot,
                            pager = pager,
                            pagerCenter = center,
                            placeholders = placeholders,
                            loadedVisuals = loadedVisuals,
                            painter = painter,
                            ink = ink,
                            dark = dark,
                            onPickItem = { idx -> closeGrid(idx, animatePager = true) },
                            onCollapseBlank = { closeGrid(null, animatePager = false) },
                            bottomInfo = { centerItem, centerIndex ->
                                GridBottomInfo(
                                    item = centerItem,
                                    index = centerIndex,
                                    total = items.size,
                                    shelf = shelf,
                                    ink = ink,
                                    onAction = {
                                        if (centerItem == null) openLibrary()
                                        else {
                                            closeGrid(null, animatePager = false)
                                            if (shelf == Shelf.Books) openCover(centerItem) else centerItem.open()
                                        }
                                    },
                                    onCollapse = { closeGrid(null, animatePager = false) },
                                )
                            },
                        )
                    }
                }
            }
        }
        val details: @Composable (Modifier) -> Unit = { area ->
            Column(area.padding(horizontal = 24.dp, vertical = if (compact) 2.dp else 8.dp)) {
                Text(
                    when (shelf) {
                        Shelf.Books -> if (current?.progress != null) "READING  /  正在读" else "LIBRARY  /  藏书"
                        Shelf.Music -> "MUSIC  /  音库"
                        Shelf.Movies -> "CINEMA  /  影库"
                    },
                    color = ink.copy(0.48f), fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(current?.title ?: emptyTitle, color = ink, fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 19.sp else 23.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val caption = current?.caption ?: hint
                        if (caption.isNotBlank()) Text(caption, color = ink.copy(.64f), fontSize = 13.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                    }
                    if (current != null && shelf == Shelf.Books) {
                        BookHeart(current.id in stars) { toggleStar(current.id) }
                    }
                }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val p = current?.progress ?: 0f
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(ink.copy(.13f))) {
                        Box(Modifier.fillMaxWidth(if (current?.progress != null) p else 0f).fillMaxHeight().background(SystemBlue))
                    }
                    Spacer(Modifier.width(10.dp))
                    val countText = if (items.isNotEmpty()) String.format("%02d / %02d", currentIdx + 1, items.size) else "00 / 00"
                    Text(if (current?.progress != null) "$countText · ${(p * 100).roundToInt()}%" else countText,
                        color = ink.copy(.66f), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Row(Modifier.fillMaxWidth().padding(top = if (compact) 6.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlasmioButton(onClick = current?.open ?: openLibrary, modifier = Modifier.height(46.dp).weight(1f)) {
                        SfIcon(if (shelf == Shelf.Books) "book" else if (current == null) "arrow.right" else "play.fill",
                            null, tint = SystemBlue, size = 16.dp)
                        Spacer(Modifier.width(7.dp))
                        Text(current?.action ?: "进入${shelf.tab.label}", color = ink, fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Text("长按滑动，展开书架", color = ink.copy(0.48f), fontSize = 11.sp, maxLines = 1,
                        modifier = Modifier.padding(start = 4.dp))
                    if (items.size > 1) {
                        for (delta in listOf(-1, 1)) {
                            GlasmioIconButton(
                                onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + delta) } },
                                modifier = Modifier.size(38.dp),
                            ) {
                                SfIcon(if (delta < 0) "chevron.up" else "chevron.down",
                                    if (delta < 0) "上一项" else "下一项", tint = ink, size = 14.dp)
                            }
                        }
                    }
                }
            }
        }
        if (gridVisible) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) { stage(Modifier.fillMaxSize()) }
            }
        } else if (horizontal) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                stage(Modifier.weight(1f).fillMaxHeight())
                details(Modifier.weight(1.15f).verticalScroll(rememberScrollState()))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                stage(Modifier.weight(1f).fillMaxWidth())
                details(Modifier.fillMaxWidth().heightIn(max = maxH * 0.42f))
            }
        }
    }
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun smooth(t: Float): Float = t * t * (3f - 2f * t)

@Composable
private fun OrbitGridOverlay(
    items: List<Edition>,
    currentOrbitIndex: Int,
    openCenterIndex: Int,
    gridMode: Boolean,
    coverWidthPx: Float,
    coverHeightPx: Float,
    stageCenterInRoot: Offset,
    pager: PagerState,
    pagerCenter: Int,
    placeholders: Map<String, OrbitBookVisual>,
    loadedVisuals: Map<String, OrbitBookVisual>,
    painter: Book3DPainter,
    ink: Color,
    dark: Boolean,
    onPickItem: (Int) -> Unit,
    onCollapseBlank: () -> Unit,
    bottomInfo: @Composable (Edition?, Int) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val count = items.size
    var gridRootRect by remember { mutableStateOf(Rect.Zero) }
    val cellRects = remember { mutableMapOf<Int, Rect>() }

    val centerGridIndex by remember(gridState, count) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val midY = info.viewportSize.height * 0.5f
            val vis = info.visibleItemsInfo
            if (vis.isEmpty()) openCenterIndex else vis.minByOrNull { abs((it.offset.y + it.size.height * 0.45f) - midY) }?.index ?: openCenterIndex
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .onGloballyPositioned { gridRootRect = it.boundsInRoot() }
                .pointerInput(gridMode) {
                    if (gridMode) {
                        detectTapGestures(
                            onTap = { onCollapseBlank() },
                            onLongPress = { onCollapseBlank() },
                        )
                    }
                },
        ) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                userScrollEnabled = gridMode,
            ) {
                items(count = count, key = { it }) { index ->
                    val item = items[index]
                    OrbitGridCell(
                        index = index,
                        item = item,
                        count = count,
                        openCenterIndex = openCenterIndex,
                        gridMode = gridMode,
                        highlighted = index == currentOrbitIndex || (index == centerGridIndex && !gridMode),
                        coverWidthPx = coverWidthPx,
                        coverHeightPx = coverHeightPx,
                        stageCenterInRoot = stageCenterInRoot,
                        gridRootRectProvider = { gridRootRect },
                        cellBoundsProvider = { cellRects[index] },
                        registerCellBounds = { r -> cellRects[index] = r },
                        pager = pager,
                        pagerCenter = pagerCenter,
                        visualProvider = { loadedVisuals[item.id] ?: placeholders.getValue(item.id) },
                        painter = painter,
                        ink = ink,
                        dark = dark,
                        onPick = { onPickItem(index) },
                    )
                }
            }
        }
        bottomInfo(items.getOrNull(centerGridIndex), centerGridIndex)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OrbitGridCell(
    index: Int,
    item: Edition,
    count: Int,
    openCenterIndex: Int,
    gridMode: Boolean,
    highlighted: Boolean,
    coverWidthPx: Float,
    coverHeightPx: Float,
    stageCenterInRoot: Offset,
    gridRootRectProvider: () -> Rect,
    cellBoundsProvider: () -> Rect?,
    registerCellBounds: (Rect) -> Unit,
    pager: PagerState,
    pagerCenter: Int,
    visualProvider: () -> OrbitBookVisual,
    painter: Book3DPainter,
    ink: Color,
    dark: Boolean,
    onPick: () -> Unit,
) {
    val density = LocalDensity.current
    val anim = remember { Animatable(0f) }
    val rel = remember(index, openCenterIndex, count) {
        Math.floorMod(index - openCenterIndex + count / 2, count) - count / 2
    }
    LaunchedEffect(gridMode) {
        if (gridMode) {
            delay(minOf(abs(rel) * 15, 140).toLong())
            anim.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 340f))
        } else {
            delay(minOf(abs(rel) * 10, 100).toLong())
            anim.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 340f))
        }
    }

    // Cover aspect ratio for this kind
    val aspect = coverWidthPx / coverHeightPx.coerceAtLeast(1f)
    val gridRootW = gridRootRectProvider().width.takeIf { it > 0f } ?: coverWidthPx * 3f
    val horizPadPx = with(density) { 20.dp.toPx() }
    val gapPx = with(density) { 12.dp.toPx() }
    val cellSlotW = ((gridRootW - horizPadPx * 2f - gapPx * 2f) / 3f).coerceAtLeast(40f)
    val gridCoverW = (cellSlotW - with(density) { 8.dp.toPx() }).coerceAtMost(cellSlotW)
    val gridCoverH = minOf(gridCoverW / aspect, with(density) { 156.dp.toPx() })
    val actualGridCoverW = gridCoverH * aspect
    val ringBlue = SystemBlue

    Column(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { if (gridMode && anim.value > 0.7f) onPick() },
                onLongClick = { /* Spec: no other menu on long-pressing a single grid item */ },
            )
            .onGloballyPositioned { registerCellBounds(it.boundsInRoot()) },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .width(with(density) { cellSlotW.toDp() })
                .height(with(density) { gridCoverH.toDp() })
                .graphicsLayer {
                    val p = anim.value
                    if (gridMode && p > 0.95f && gridRootRectProvider().height > 0f) {
                        val gRect = gridRootRectProvider()
                        val cRect = cellBoundsProvider()
                        val fracY = if (cRect != null) ((cRect.top + cRect.height * 0.42f - gRect.top) / gRect.height).coerceIn(0f, 1f) else 0.5f
                        val e = (max(0f, (0.24f - fracY) / 0.24f) + max(0f, (fracY - 0.76f) / 0.24f)).coerceIn(0f, 1f)
                        if (e > 0.02f) {
                            val r = e * 7.5f * density.density
                            renderEffect = android.graphics.RenderEffect.createBlurEffect(r, r, android.graphics.Shader.TileMode.CLAMP).asComposeRenderEffect()
                            alpha = (1f - e * 0.58f).coerceIn(0.2f, 1f)
                            rotationX = (if (fracY < 0.5f) 1f else -1f) * e * 14f
                        } else {
                            renderEffect = null
                            alpha = 1f
                            rotationX = 0f
                        }
                    } else {
                        renderEffect = null
                        alpha = 1f
                        rotationX = 0f
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val p = smooth(anim.value)
                val visual = visualProvider()

                // Live orbit pose (s position in item units). p is 0 at orbit and 1 at grid for BOTH expand and collapse,
                // so interpolation is a single pure lerp -> exact reverse trajectories and exact landing on picked item.
                val sClamped: Float = run {
                    val cp = pager.currentPage
                    val frac = pager.currentPageOffsetFraction
                    val centerContinuous = (cp - pagerCenter).toFloat() + frac
                    var d = (index - centerContinuous) % count
                    if (d > count / 2f) d -= count
                    if (d < -count / 2f) d += count
                    d.coerceIn(-3.4f, 3.4f)
                }

                val targetOrbit = orbitPoseFor(sClamped, coverHeightPx, Offset(0f, 0f))
                val rotX = targetOrbit.rotationX * (1f - p)
                val rotY = targetOrbit.rotationY * (1f - p)
                val rotZ = targetOrbit.rotationZ * (1f - p)

                val oyInOrbit = run {
                    val d = abs(sClamped)
                    when {
                        d <= 1f -> sClamped * coverHeightPx * 0.28f
                        else -> Math.signum(sClamped) * coverHeightPx * (0.28f + (d - 1f) * 0.34f)
                    }
                }
                val orbitRootCenter = Offset(stageCenterInRoot.x, stageCenterInRoot.y + oyInOrbit)
                val cellBounds = cellBoundsProvider()
                val localOrbitX: Float
                val localOrbitY: Float
                if (cellBounds != null) {
                    val canvasLeftInRoot = cellBounds.left + (cellBounds.width - size.width) * 0.5f
                    localOrbitX = orbitRootCenter.x - canvasLeftInRoot
                    localOrbitY = orbitRootCenter.y - cellBounds.top
                } else {
                    localOrbitX = size.width * 0.5f
                    localOrbitY = size.height * 0.5f + oyInOrbit
                }
                val endX = size.width * 0.5f
                val endY = size.height * 0.5f
                val drawXClean = lerp(localOrbitX, endX, p)
                val drawYClean = lerp(localOrbitY, endY, p)

                val drawW = actualGridCoverW
                val drawH = gridCoverH
                val pose = OrbitBookPose(
                    x = drawXClean, y = drawYClean,
                    rotationX = rotX, rotationY = rotY, rotationZ = rotZ,
                    scale = lerp(targetOrbit.scale * (coverWidthPx / drawW), 1f, p) * (if (highlighted) 1f + 0.04f * p else 1f),
                    alpha = if (abs(sClamped) > 3) lerp(0f, 1f, (p * 2.5f).coerceIn(0f, 1f)) else 1f,
                    shadow = (1f - p) * 0.75f,
                )
                painter.draw(
                    scope = this, visual = visual,
                    centerX = drawXClean, centerY = drawYClean,
                    widthPx = drawW, heightPx = drawH,
                    pose = pose,
                    shadowTint = if (dark) 0xAA000000.toInt() else 0x4A000000,
                )

                if (highlighted && p > 0.55f) {
                    val ringAlpha = ((p - 0.55f) / 0.45f).coerceIn(0f, 1f)
                    drawRoundRect(
                        color = ringBlue.copy(alpha = 0.88f * ringAlpha),
                        topLeft = Offset(endX - drawW * 0.5f - 4.dp.toPx(), endY - drawH * 0.5f - 4.dp.toPx()),
                        size = androidx.compose.ui.geometry.Size(drawW + 8.dp.toPx(), drawH + 8.dp.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }
        Text(
            item.title,
            color = ink.copy(0.88f),
            fontSize = 12.sp,
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .width(with(density) { cellSlotW.toDp() })
                .padding(horizontal = 2.dp, vertical = 4.dp)
                .graphicsLayer { alpha = ((anim.value - 0.55f) / 0.45f).coerceIn(0f, 1f) },
        )
    }
}

@Composable
private fun GridBottomInfo(
    item: Edition?,
    index: Int,
    total: Int,
    shelf: Shelf,
    ink: Color,
    onAction: () -> Unit,
    onCollapse: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onCollapse)
            .padding(horizontal = 24.dp, vertical = 8.dp)
    ) {
        Text(
            when (shelf) {
                Shelf.Books -> "LIBRARY  /  藏书"
                Shelf.Music -> "MUSIC  /  音库"
                Shelf.Movies -> "CINEMA  /  影库"
            },
            color = ink.copy(0.48f), fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp,
        )
        Text(item?.title ?: "", color = ink, fontWeight = FontWeight.Bold, fontSize = 21.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Text(item?.caption.orEmpty(), color = ink.copy(0.62f), fontSize = 13.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).height(4.dp).clip(CircleShape).background(ink.copy(0.13f)),
            ) {
                Box(Modifier.fillMaxWidth((index + 1f) / total.coerceAtLeast(1)).fillMaxHeight().background(SystemBlue))
            }
            Text(String.format("%02d / %02d", (index + 1).coerceIn(1, total.coerceAtLeast(1)), total),
                color = ink.copy(0.72f), fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 12.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("点击藏品定位收拢 · 点空白或长按返回", color = ink.copy(0.48f), fontSize = 11.sp,
                modifier = Modifier.weight(1f))
            GlasmioButton(onClick = onAction, modifier = Modifier.height(40.dp)) {
                Text(item?.action ?: "打开", color = ink, fontSize = 13.sp, maxLines = 1)
            }
        }
    }
}
