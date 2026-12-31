package com.wye.orbis.ui.home

import androidx.compose.material3.*
import androidx.compose.ui.draw.drawWithCache
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import com.wye.orbis.ui.video.toBrief
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.books.Book
import com.wye.orbis.data.books.BookLibrary
import com.wye.orbis.data.video.*
import com.wye.orbis.ui.components.*
import com.wye.orbis.ui.navigation.OrbisTab
import com.wye.orbis.ui.theme.*
import com.wye.orbis.ui.video.watchProgressPlaybackRequest
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.launch
import kotlin.math.abs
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

// 竖向轨道把相邻项压进中心页高度的一半左右：上下书影贴着主封面堆叠。
private const val ORBIT_STACK_SCALE = 0.48f
private const val ORBIT_Y_COMPENSATION = 1f - ORBIT_STACK_SCALE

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
    onAppearance: (Boolean) -> Unit,
    onTab: (OrbisTab) -> Unit,
    onRead: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onMusic: () -> Unit,
    onDetail: (VideoBrief) -> Unit,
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
    val wave = remember { Animatable(0f) }
    LaunchedEffect(selected) {
        if (selected != shown) {
            wave.animateTo(1f, tween(185, easing = LinearEasing))
            shown = selected
            wave.snapTo(-1f)
        }
        wave.animateTo(0f, tween(220, easing = LinearEasing))
    }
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
                ) { onRead(book.id) }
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
                    if (filter == 2) "重新播放" else "继续观看",
                    if (movie.durationMs > 0) (movie.positionMs.toFloat() / movie.durationMs).coerceIn(0f, 1f) else null
                ) { onPlay(watchProgressPlaybackRequest(movie).copy(fromStart = filter == 2)) }
            }
        }
    }
    val mode = remember { context.getSharedPreferences("appearance", 0) }
    var theme by remember { mutableIntStateOf(mode.getInt("home", 0)) }
    val dark = if (theme == 0) isSystemInDarkTheme() else theme == 2
    LaunchedEffect(dark) { onAppearance(dark) }
    val palette = remember(dark, androidx.compose.ui.platform.LocalConfiguration.current) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    val ink = if (dark) Color.White else Color(0xFF111216)
    val canvas = if (dark) Color(0xFF030509) else lerp(Color.White, palette.primaryContainer, .28f)
    val tint = lerp(shown.color, palette.primary, .48f)
    var expanded by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(expanded) { expanded = false }
    GlasmioTheme(isDark = dark, colorScheme = palette) {
      MaterialTheme(colorScheme = palette) {
       OrbisGlassPage(background = canvas) {
        Box(Modifier.fillMaxSize().drawWithCache {
            val brush = Brush.radialGradient(listOf(lerp(canvas, tint, if (dark) .20f else .24f), canvas),
                center = Offset(size.width / 2f, size.height / 2f), radius = size.maxDimension.coerceAtLeast(1f) * .62f)
            onDrawBehind { drawRect(brush) }
        }) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(bottom = if (mini == null) 86.dp else 146.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    GlasmioMenu(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                        itemCount = Shelf.entries.size,
                        anchor = { open ->
                            GlasmioButton(onClick = open) {
                                Text(selected.label, color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(7.dp))
                                SfIcon("chevron.down", "切换区域", tint = ink, size = 12.dp)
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
                    Spacer(Modifier.weight(1f))
                    var choosing by remember { mutableStateOf(false) }
                    GlasmioMenu(expanded = choosing, onExpandedChange = { choosing = it }, itemCount = 3,
                        anchor = { open ->
                            GlasmioIconButton(onClick = open) {
                                SfIcon(if (dark) "moon" else "sun.max", "首页外观", tint = ink, size = 19.dp)
                            }
                        }) { backdrop, close ->
                        listOf("跟随系统", "浅色", "深夜").forEachIndexed { index, label ->
                            GlasmioMenuItem(label, {
                                close()
                                theme = index
                                mode.edit().putInt("home", index).apply()
                            }, systemName = if (theme == index) "checkmark" else listOf("gearshape","sun.max","moon")[index],
                                backdrop = backdrop)
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)
                    .horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    selected.filters.forEachIndexed { i, label ->
                        val active = filters[selected.ordinal] == i
                        Text(label, Modifier.clip(CircleShape)
                            .background(if (active) SystemBlue.copy(.16f) else ink.copy(.055f))
                            .border(.7.dp, if (active) SystemBlue.copy(.5f) else ink.copy(.16f), CircleShape)
                            .clickable { filters = filters.copyOf().apply { this[selected.ordinal] = i } }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                            color = if (active) (if (dark) Color(0xFF76B8FF) else Color(0xFF0063CF)) else ink.copy(.72f),
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().graphicsLayer().halftone(wave, canvas)) {
                    ArchiveOrbit(
                        shelf = shown,
                        filter = filter,
                        items = editions,
                        stars = stars,
                        ink = ink,
                        wave = wave,
                        paused = expanded,
                        toggleStar = { id ->
                            stars = if (id in stars) stars - id else stars + id
                            prefs.edit().putStringSet("favorites", stars).apply()
                        },
                        openLibrary = { onTab(shown.tab) },
                    )
                }
            }
        }
       }
      }
    }
}

// 过渡中点只切换一次内容，两个库不会同时绘制到轨道上。
private fun Modifier.halftone(wave: Animatable<Float, AnimationVector1D>, canvas: Color) = drawWithCache {
    // 同一斜线上的点共用半径。缓存坐标，帧内仅绘制变化的斜带。
    val pitch = 12.dp.toPx()
    val veil = if (android.os.Build.VERSION.SDK_INT >= 33) runCatching {
        android.graphics.RuntimeShader("""
            uniform float stepSize;
            uniform float span;
            uniform float phase;
            uniform float3 ink;
            half4 main(float2 p) {
                float2 cell = floor(p / stepSize + 0.5);
                float r = clamp((phase * 1.35 - (cell.x + cell.y) / span) * 3., 0., 1.);
                float d = length(p - cell * stepSize) - stepSize * .775 * r;
                float a = (1. - smoothstep(-.75, .75, d)) * min(1., r * stepSize);
                return half4(ink * a, a);
            }
        """).apply {
            setFloatUniform("stepSize", pitch)
            setFloatUniform("span", (size.width + size.height) / pitch + 2f)
            setFloatUniform("ink", canvas.red, canvas.green, canvas.blue)
        }
    }.getOrNull() else null
    val paint = android.graphics.Paint().apply { shader = veil }
    val cols = (size.width / pitch).toInt() + 2
    val rows = (size.height / pitch).toInt() + 2
    val bands by lazy { List(rows + cols - 1) { d ->
        (maxOf(0, d - rows + 1)..minOf(d, cols - 1)).map { Offset(it * pitch, (d - it) * pitch) }
    } }
    onDrawWithContent {
        drawContent()
        val phase = abs(wave.value)
        if (phase <= 0f) return@onDrawWithContent
        if (android.os.Build.VERSION.SDK_INT >= 33 && veil != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            veil.setFloatUniform("phase", phase)
            drawContext.canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
            return@onDrawWithContent
        }
        bands.forEachIndexed { d, points ->
            val radius = (phase * 1.35f - d.toFloat() / bands.size).times(3f).coerceIn(0f, 1f)
            if (radius > 0f) drawPoints(points, PointMode.Points, canvas, pitch * 1.55f * radius, StrokeCap.Round)
        }
    }
}

@Composable
private fun ArchiveOrbit(
    shelf: Shelf,
    filter: Int,
    items: List<Edition>,
    stars: Set<String>,
    ink: Color,
    wave: Animatable<Float, AnimationVector1D>,
    paused: Boolean,
    toggleStar: (String) -> Unit,
    openLibrary: () -> Unit,
) {
    val pager = rememberPagerState { items.size.coerceAtLeast(1) }
    val scope = rememberCoroutineScope()
    val slots = rememberSaveable { IntArray(Shelf.entries.size * 3) }
    LaunchedEffect(shelf, filter, items.isEmpty()) {
        if (items.isEmpty()) return@LaunchedEffect
        val slot = shelf.ordinal * 3 + filter
        pager.scrollToPage(slots[slot].coerceIn(0, pager.pageCount - 1))
        snapshotFlow { pager.settledPage }.collect { slots[slot] = it }
    }
    val enter = remember { Animatable(0f) }
    val dragOffset = remember { Animatable(0f) }
    LaunchedEffect(shelf, filter) {
        dragOffset.snapTo(0f)
        enter.snapTo(0f)
        enter.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 320f))
    }
    val index = pager.currentPage.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    val current = items.getOrNull(index)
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
        val detailLimit = maxHeight * 0.65f
        val compact = maxHeight < 380.dp
        val horizontal = maxWidth > maxHeight * 1.4f
        val artwork: @Composable (Modifier) -> Unit = { area ->
            BoxWithConstraints(area) {
                val pageHeight = minOf(maxHeight * 0.72f, maxWidth * (if (shelf == Shelf.Music) 0.65f else 0.84f), 410.dp)
                val edge = (maxHeight - pageHeight) / 2
                val pageHeightPx = with(LocalDensity.current) { pageHeight.toPx() }
                val triggerPx = with(LocalDensity.current) { 80.dp.toPx() }
                val coverHeight = if (items.isEmpty()) pageHeight * 0.81f else pageHeight

                val dragModifier = if (items.size <= 1 && !paused) {
                    Modifier.pointerInput(shelf, filter, items.size, pageHeightPx) {
                        var startOffset = 0f
                        var totalDrag = 0f
                        var waveTriggered = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                startOffset = dragOffset.value
                                totalDrag = 0f
                                waveTriggered = false
                            },
                            onDragEnd = {
                                scope.launch {
                                    dragOffset.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 320f))
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    dragOffset.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 320f))
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                totalDrag += dragAmount
                                val next = (startOffset - totalDrag / pageHeightPx).coerceIn(-1f, 1f)
                                scope.launch { dragOffset.snapTo(next) }
                                if (!waveTriggered && abs(totalDrag) >= triggerPx) {
                                    waveTriggered = true
                                    scope.launch {
                                        wave.animateTo(1f, tween(185, easing = LinearEasing))
                                        wave.animateTo(0f, tween(220, easing = LinearEasing))
                                    }
                                }
                            },
                        )
                    }
                } else {
                    Modifier
                }

                Box(Modifier.fillMaxSize().then(dragModifier)) {
                    if (items.size <= 1) {
                        val ghostItem = items.getOrNull(0)
                        for (slot in listOf(-1f, 1f)) {
                            Box(
                                Modifier.fillMaxSize().graphicsLayer {
                                    val scroll = dragOffset.value
                                    val arcOffset = scroll - slot
                                    val yOffset = slot - scroll + arcOffset * ORBIT_Y_COMPENSATION
                                    applyOrbitTransform(
                                        arcOffset = arcOffset,
                                        yOffset = yOffset,
                                        travel = wave.value,
                                        enter = enter.value,
                                        pageHeightPx = pageHeightPx,
                                        ghostAlpha = 0.35f * (0.4f + enter.value * 0.6f),
                                    )
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                ShelfCover(
                                    shelf = shelf,
                                    item = ghostItem,
                                    height = coverHeight,
                                    arcProvider = {
                                        (dragOffset.value - slot + wave.value * 0.65f).coerceIn(-1f, 1f)
                                    },
                                    interactive = false,
                                    open = {},
                                )
                            }
                        }
                    }
                    VerticalPager(
                        state = pager,
                        contentPadding = PaddingValues(vertical = edge),
                        pageSpacing = 8.dp,
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize(),
                        key = { "${shelf.name}:${items.getOrNull(it)?.id ?: "empty"}" },
                        userScrollEnabled = items.size > 1 && !paused,
                        flingBehavior = PagerDefaults.flingBehavior(
                            state = pager,
                            pagerSnapDistance = PagerSnapDistance.atMost(pager.pageCount.coerceAtLeast(1)),
                            snapAnimationSpec = spring(dampingRatio = 0.85f, stiffness = 320f),
                        ),
                    ) { page ->
                        val item = items.getOrNull(page)
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            val offset = if (items.size > 1) {
                                ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                            } else {
                                dragOffset.value
                            }
                            applyOrbitTransform(
                                arcOffset = offset,
                                yOffset = if (items.size > 1) offset * ORBIT_Y_COMPENSATION else -offset * ORBIT_STACK_SCALE,
                                travel = wave.value,
                                enter = enter.value,
                                pageHeightPx = pageHeightPx,
                            )
                        }, contentAlignment = Alignment.Center) {
                            val itemHeight = if (item == null) pageHeight * 0.81f else pageHeight
                            ShelfCover(
                                shelf = shelf,
                                item = item,
                                height = itemHeight,
                                arcProvider = {
                                    val offset = if (items.size > 1) {
                                        ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                                    } else {
                                        dragOffset.value
                                    }
                                    (offset + wave.value * 0.65f).coerceIn(-1f, 1f)
                                },
                                interactive = true,
                                open = {
                                    if (abs(wave.value) > .02f || pager.isScrollInProgress) return@ShelfCover
                                    if (page == index) (item?.open ?: openLibrary)()
                                    else scope.launch { pager.animateScrollToPage(page) }
                                },
                            )
                        }
                    }
                }
            }
        }
        val details: @Composable (Modifier) -> Unit = { area ->
            Column(area.padding(horizontal = 22.dp, vertical = if (compact) 4.dp else 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(current?.title ?: emptyTitle, color = ink, fontWeight = FontWeight.Bold,
                            fontSize = if (compact) 20.sp else 25.sp, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis)
                        val caption = current?.caption ?: hint
                        if (caption.isNotBlank()) Text(caption, color = ink.copy(.68f), fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                    }
                    if (current != null && shelf == Shelf.Books) {
                        BookHeart(current.id in stars) { toggleStar(current.id) }
                    }
                }
                current?.progress?.let { progress ->
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(ink.copy(.15f))) {
                            Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(SystemBlue))
                        }
                        Text("${(progress * 100).roundToInt()}%", Modifier.padding(start = 12.dp),
                            color = ink.copy(.68f), fontSize = 12.sp)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = if (compact) 9.dp else 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlasmioButton(onClick = current?.open ?: openLibrary, modifier = Modifier.weight(1f).height(48.dp)) {
                        SfIcon(if (shelf == Shelf.Books) "book" else if (current == null) "arrow.right" else "play.fill",
                            null, tint = SystemBlue, size = 17.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(current?.action ?: "进入${shelf.tab.label}", color = ink, fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    if (items.size > 1) {
                        Text("${index+1} / ${items.size}", color = ink.copy(.68f), fontSize = 12.sp)
                        for (delta in listOf(-1, 1)) {
                            val target = (index + delta + items.size) % items.size
                            GlasmioIconButton(
                                onClick = { scope.launch { pager.animateScrollToPage(target) } },
                                modifier = Modifier.size(40.dp),
                            ) {
                                SfIcon(if (delta < 0) "chevron.up" else "chevron.down",
                                    if (delta < 0) "上一项" else "下一项", tint = ink, size = 15.dp)
                            }
                        }
                    }
                }
            }
        }
        if (horizontal) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                artwork(Modifier.weight(1f).fillMaxHeight())
                details(Modifier.weight(1.15f).verticalScroll(rememberScrollState()))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                artwork(Modifier.weight(1f).fillMaxWidth())
                details(Modifier.fillMaxWidth().heightIn(max = detailLimit).verticalScroll(rememberScrollState()))
            }
        }
    }
}

private fun GraphicsLayerScope.applyOrbitTransform(
    arcOffset: Float,
    yOffset: Float,
    travel: Float,
    enter: Float,
    pageHeightPx: Float,
    ghostAlpha: Float? = null,
) {
    val arc = (arcOffset + travel * 0.65f).coerceIn(-1f, 1f)
    val distance = abs(arc)
    val entrance = enter.coerceIn(0f, 1f)
    cameraDistance = 14f * density
    rotationX = 60f + (arc * -78f - 60f) * entrance
    rotationZ = arc * 6f
    translationX = -distance * size.width * 0.08f
    translationY = (yOffset - travel * 0.40f) * pageHeightPx
    val scale = 1f - distance * 0.22f
    scaleX = scale
    scaleY = scale
    val baseAlpha = 1f - distance * 0.55f
    alpha = ghostAlpha ?: (0.4f + (baseAlpha - 0.4f) * entrance)
}

@Composable
private fun ShelfCover(
    shelf: Shelf,
    item: Edition?,
    height: Dp,
    arcProvider: () -> Float,
    interactive: Boolean = true,
    open: () -> Unit = {},
) {
    val music = shelf == Shelf.Music
    val width = if (music) height else height * 0.71f
    val shape = RoundedCornerShape(if (music) 6.dp else 10.dp)
    val blue = when (shelf) {
        Shelf.Books -> when (Math.floorMod(item?.title?.hashCode() ?: 0, 3)) {
            1 -> Color(0xFF506182)
            2 -> Color(0xFF1D4F85)
            else -> Color(0xFF478BCF)
        }
        Shelf.Music -> Color(0xFF607EAB)
        Shelf.Movies -> Color(0xFF394C69)
    }
    val coverHeightPx = with(LocalDensity.current) { height.toPx() }
    val depthPx = coverHeightPx * 0.06f
    val depth = height * 0.06f
    val sideShape = RoundedCornerShape(if (shelf == Shelf.Books) 3.dp else 5.dp)
    val baseModifier = Modifier.size(width, height)
    val outerModifier = if (interactive) baseModifier.clickable(onClick = open) else baseModifier

    Box(outerModifier) {
        if (music || shelf == Shelf.Movies) {
            val discFactor = if (music) 0.93f else 0.80f
            val discOffset = width * if (music) 0.21f else 0.14f
            Canvas(Modifier.align(Alignment.CenterEnd).offset(x = discOffset).size(width * discFactor)) {
                val r = size.minDimension / 2
                drawCircle(Brush.sweepGradient(listOf(Color.Black, Color(0xFF54585E), Color.Black,
                    Color(0xFF09090A), Color(0xFF494C52), Color.Black)), r)
                for (i in 12..40) drawCircle(Color.White.copy(alpha = 0.12f), i * r / 41, style = Stroke(1f))
                drawCircle(SystemBlue, r * 0.28f)
                drawCircle(PureBlack, r * 0.05f)
            }
        }

        val sideBrush = when (shelf) {
            Shelf.Books -> Brush.verticalGradient(listOf(Color(0xFFF5EDDD), Color(0xFFD8C9AC)))
            Shelf.Music -> Brush.horizontalGradient(listOf(
                Color.White.copy(alpha = 0.30f), Color(0xFF1A2C46).copy(alpha = 0.92f),
                Color.White.copy(alpha = 0.17f)))
            Shelf.Movies -> Brush.horizontalGradient(listOf(
                Color(0xFFBBD8FA).copy(alpha = 0.42f), Color(0xFF314C74).copy(alpha = 0.9f),
                Color(0xFFBBD8FA).copy(alpha = 0.22f)))
        }
        val sideBorder = when (shelf) {
            Shelf.Books -> Color(0xFF8F826B).copy(alpha = 0.5f)
            Shelf.Music -> Color.White.copy(alpha = 0.30f)
            Shelf.Movies -> Color(0xFFBBD8FA).copy(alpha = 0.58f)
        }
        Box(
            Modifier.align(Alignment.TopStart)
                .offset(x = if (shelf == Shelf.Books) width * 0.03f else 0.dp)
                .size(if (shelf == Shelf.Books) width * 0.94f else width, depth)
                .graphicsLayer {
                    translationY = if (arcProvider() >= 0f) coverHeightPx - depthPx * 0.28f else -depthPx * 0.72f
                }
                .clip(sideShape)
                .background(sideBrush)
                .border(0.8.dp, sideBorder, sideShape)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                if (shelf == Shelf.Books) {
                    val stroke = 1.dp.toPx().coerceAtLeast(1f)
                    val lineColor = Color(0xFF97886F).copy(alpha = 0.6f)
                    for (i in 1..4) {
                        val y = size.height * i / 5f
                        drawLine(lineColor, Offset(size.width * 0.05f, y), Offset(size.width * 0.95f, y), stroke)
                    }
                } else {
                    val stroke = 0.8.dp.toPx().coerceAtLeast(1f)
                    drawLine(Color.White.copy(alpha = 0.34f), Offset(size.width * 0.10f, 0f),
                        Offset(size.width * 0.10f, size.height), stroke)
                    drawLine(Color.White.copy(alpha = 0.16f), Offset(size.width * 0.92f, 0f),
                        Offset(size.width * 0.92f, size.height), stroke)
                }
            }
        }

        Box(Modifier.fillMaxSize().clip(shape)
            .background(Brush.linearGradient(listOf(blue, Color(0xFF10243F), Color(0xFF070D17))))
            .border(1.dp, Color.White.copy(alpha = 0.24f), shape)) {
            Canvas(Modifier.fillMaxSize()) {
                val unit = size.minDimension
                for (i in 0..14) {
                    drawCircle(Color.White.copy(alpha = 0.12f), unit * (0.26f + i * 0.033f),
                        center = Offset(size.width * 0.83f, size.height * 0.92f), style = Stroke(1.dp.toPx()))
                }
            }
            if (item == null) {
                SfIcon(shelf.symbol, null, tint = Color.White, size = width * 0.25f, modifier = Modifier.align(Alignment.Center))
            } else {
                Text(item.title, Modifier.align(Alignment.CenterStart).padding(18.dp), color = Color.White,
                    fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                item.cover?.let { AsyncImage(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            }
            if (shelf == Shelf.Books) {
                Box(Modifier.fillMaxHeight().width(width * 0.11f).background(
                    Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.58f),
                        Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.08f), Color.Transparent))))
                Box(Modifier.fillMaxHeight().width(1.dp).offset(x = width * 0.095f)
                    .background(Color.White.copy(alpha = 0.22f)))
            } else {
                Box(Modifier.fillMaxHeight().width(width * 0.08f).background(
                    Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.42f),
                        Color.White.copy(alpha = 0.12f), Color.Transparent))))
            }
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0.12f), Color.Transparent, Color.Black.copy(alpha = 0.12f)))))
            if (music) {
                Box(Modifier.fillMaxSize().clip(shape).border(2.dp,
                    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.64f), Color.White.copy(alpha = 0.14f),
                        Color.White.copy(alpha = 0.44f), Color.White.copy(alpha = 0.12f))), shape))
                Box(Modifier.fillMaxSize().padding(4.dp).clip(RoundedCornerShape(3.dp))
                    .border(0.8.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(3.dp)))
            } else if (shelf == Shelf.Movies) {
                Box(Modifier.fillMaxSize().clip(shape).border(1.5.dp,
                    Brush.linearGradient(listOf(Color(0xFFD8EAFF).copy(alpha = 0.60f),
                        Color(0xFF8BB9EF).copy(alpha = 0.26f), Color.White.copy(alpha = 0.44f))), shape))
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(3.dp)
                    .background(Color(0xFFB8D8FF).copy(alpha = 0.16f)))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                    .background(Color(0xFFB8D8FF).copy(alpha = 0.14f)))
            }
        }
    }
}
