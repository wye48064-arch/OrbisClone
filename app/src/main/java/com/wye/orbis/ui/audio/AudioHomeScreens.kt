package com.wye.orbis.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.audio.MusicPlaylist
import com.wye.orbis.data.audio.MusicTrack

import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.launch

@Composable
private fun MusicHeading(title: String, collapseProgress: () -> Float, subtitle: String = "") {
    Column(
        Modifier.fillMaxWidth()
            .graphicsLayer {
                val p = collapseProgress().coerceIn(0f, 1f)
                alpha = 1f - p
                scaleX = 1f - .05f * p
                scaleY = scaleX
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f)
            }
            .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
    ) {
        Text(title, color = LabelPrimary, fontSize = 32.sp, fontWeight = FontWeight.Bold)
        if (subtitle.isNotEmpty()) {
            Text(subtitle, color = LabelSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
fun RecommendedPage(
    addLocal: () -> Unit,
    barLink: OrbisBarScrollLink,
    list: LazyListState,
    inset: Dp,
    vm: AudioViewModel,
    onOpenSources: () -> Unit,
    onOpenCollection: (String, String) -> Unit,
    onPlay: (List<MusicTrack>, Int) -> Unit,
    collapseProgress: () -> Float = { 0f },
) {
    val home by vm.home.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val loading by vm.homeLoading.collectAsStateWithLifecycle()
    val selectedId by vm.selected.collectAsStateWithLifecycle()
    val enabledCount = sources.count { it.enabled }
    val sourceBadge = sources.find { it.id == selectedId }?.name ?: if (selectedId == "local" || selectedId == null) "本地音乐" else "精选"

    LazyColumn(Modifier.fillMaxSize().nestedScroll(barLink), state = list,
        contentPadding = PaddingValues(top = inset, bottom = 164.dp)) {
        item("heading") { MusicHeading("首页", collapseProgress, "专属精选推荐") }
        item("feed") {
        val minHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp - inset - 120.dp).coerceAtLeast(0.dp)
        Column(Modifier.fillMaxWidth().heightIn(min = minHeight)) {
        if (home.usingPlaceholder) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 80.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (loading) {
                    CircularProgressIndicator(color = SystemBlue)
                } else {
                    SfIcon("music.note", null, tint = SystemBlue, size = 48.dp)
                    Text(if (enabledCount == 0) "添加你的音乐" else "暂无推荐",
                        Modifier.padding(top = 18.dp), color = LabelPrimary, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text(if (enabledCount == 0) "从设备选择歌曲，或添加已授权的音源" else "当前音源暂未返回歌单",
                        Modifier.padding(vertical = 12.dp), color = LabelSecondary, fontSize = 14.sp)
                    io.github.neoruaa.glasmio.ui.GlasmioButton(onClick = addLocal) {
                        Text("添加本地音乐", color = LabelPrimary, fontSize = 16.sp)
                    }
                    Text("管理音源", Modifier.clickable(onClick = onOpenSources).padding(14.dp), color = SystemBlue, fontSize = 15.sp)
                }
            }
            return@Column
        }
        if (loading) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(13.dp), color = LabelSecondary, strokeWidth = 1.6.dp)
                Spacer(Modifier.width(8.dp))
                Text("正在刷新音源内容…", color = LabelSecondary, fontSize = 12.sp)
            }
        }

        val featured = home.playlists.take(7)
        if (featured.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val width = minOf(286.dp, maxWidth - if (featured.size > 1) 68.dp else 40.dp)
            val row = rememberLazyListState()
            LazyRow(state = row, contentPadding = PaddingValues(horizontal = 20.dp),
                flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(row),
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(featured, key = { _, item -> item.id }) { _, album ->
                    FeaturedAlbum(album, Modifier.width(width).aspectRatio(1.05f), sourceBadge) {
                        onOpenCollection("playlist", album.id)
                    }
                }
            }
        }
        // Coda 首页「听歌模式」彩色渐变方卡：只给真实有曲目的模式，点击即播
        val modeSongs = listOf(
            Triple("今日精选", "sparkles", home.dailyTracks),
            Triple("新歌速递", "waveform", home.newTracks),
            Triple("全部歌曲", "list.bullet", home.playlists.flatMap { it.tracks }.distinctBy { it.id }),
        ).filter { it.third.isNotEmpty() }
        if (modeSongs.isNotEmpty()) {
            Column(Modifier.padding(horizontal = 20.dp)) { AudioSectionHeader(title = "听歌模式") }
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(modeSongs) { i, (label, icon, songs) ->
                    val pal = com.wye.orbis.ui.components.albumPalette(seedFor("mode-$label-$i"))
                    val c = pal[4]
                    val dark = Color(c.red * .72f, c.green * .72f, c.blue * .72f, 1f)
                    val brush = Brush.linearGradient(listOf(pal[1], dark))
                    Column(
                        Modifier.width(126.dp).height(112.dp).clip(RoundedCornerShape(20.dp))
                            .background(brush)
                            .clickable { onPlay(songs, 0) }
                            .padding(14.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Box(Modifier.size(30.dp).background(Color.White.copy(.22f), CircleShape), contentAlignment = Alignment.Center) {
                            SfIcon(icon, null, tint = Color.White, size = 15.dp)
                        }
                        Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        val daily = home.dailyTracks
        if (daily.isNotEmpty()) {
            Column(Modifier.padding(horizontal = 20.dp)) { AudioSectionHeader(title = "精选歌曲") }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val width = minOf(420.dp, maxWidth - if (daily.size > 3) 32.dp else 0.dp)
                LazyRow {
                    itemsIndexed(daily.chunked(3)) { page, tracks ->
                        Column(Modifier.width(width)) {
                            tracks.forEachIndexed { i, track ->
                                AudioTrackRow(track, onClick = { onPlay(daily, page * 3 + i) })
                            }
                        }
                    }
                }
            }
        }
        if (home.playlists.size > 1) {
            Column(Modifier.padding(horizontal = 20.dp)) { AudioSectionHeader(title = "专辑与歌单") }
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(home.playlists, key = { _, item -> item.id }) { _, album ->
                    AudioPlaylistCard(album, { onOpenCollection("playlist", album.id) }, Modifier.width(164.dp))
                }
            }
        }
        val fresh = home.newTracks
        if (fresh.isNotEmpty()) Column(Modifier.padding(horizontal = 20.dp)) {
            AudioSectionHeader(title = "更多歌曲")
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(fresh, key = { _, item -> "new-${item.id}" }) { index, track ->
                CompactTrackCard(
                    track = track,
                    onClick = { onPlay(fresh, index) },
                )
            }
        }
        }
        }
    }
}

@Composable
private fun FeaturedAlbum(album: MusicPlaylist, modifier: Modifier, badge: String = "", open: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.clip(shape).clickable(onClick = open)) {
        AudioCover(album.coverUrl, seedFor(album.id), Modifier.matchParentSize(), 22.dp)
        val pal = com.wye.orbis.ui.components.albumPalette(seedFor(album.id))
        Box(Modifier.matchParentSize().background(Brush.linearGradient(
            listOf(pal[1].copy(alpha = .42f), Color.Transparent, pal[4].copy(alpha = .28f), Color.Black.copy(.86f)))))
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Transparent, .40f to Color.Transparent, 1f to Color.Black.copy(.55f))))
        if (badge.isNotBlank()) {
            Row(
                Modifier.align(Alignment.TopStart).padding(14.dp).clip(RoundedCornerShape(10.dp))
                    .background(Color.Black.copy(.38f)).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(badge, color = Color.White.copy(.92f), fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            Text(album.subtitle.ifBlank { "${album.trackCount} 首歌曲" }, color = Color.White.copy(.82f),
                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(album.title, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
        Box(Modifier.matchParentSize().border(.65.dp, Color.White.copy(.20f), shape))
    }
}

@Composable
private fun CompactTrackCard(
    track: MusicTrack,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.width(128.dp).audioScaleClickable(onClick = onClick)) {
        AudioCover(
            coverUrl = track.coverUrl,
            seed = seedFor(track.id),
            modifier = Modifier.size(128.dp),
            cornerRadius = 13.dp,
        )
        Text(
            text = track.title,
            color = LabelPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp),
        )
        Text(
            text = track.artist,
            color = LabelSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
fun ExplorePage(
    onOpenCollection: (String, String) -> Unit,
    barLink: OrbisBarScrollLink,
    list: LazyListState,
    inset: Dp,
    vm: AudioViewModel,
    onPlay: (List<MusicTrack>, Int) -> Unit,
    collapseProgress: () -> Float = { 0f },
) {
    val state by vm.explore.collectAsStateWithLifecycle()
    val home by vm.home.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    androidx.compose.runtime.LaunchedEffect(state.query) { if (state.query.isNotBlank()) list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize().nestedScroll(barLink), state = list,
        contentPadding = PaddingValues(top = inset, bottom = 164.dp)) {
        item("heading") { MusicHeading("发现", collapseProgress) }
        item(key = "search") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 4.dp, bottom = 6.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(SurfaceElevated)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SfIcon(systemName = "magnifyingglass", contentDescription = null, tint = LabelSecondary, size = 17.dp)
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = state.query,
                    onValueChange = { vm.onQueryChange(it) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = TextStyle(color = LabelPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(SystemBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                    decorationBox = { inner ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (state.query.isEmpty()) {
                                Text("搜索歌曲、歌手", color = LabelSecondary, fontSize = 15.sp)
                            }
                            inner()
                        }
                    },
                )
                if (state.query.isNotEmpty()) {
                    Box(
                        modifier = Modifier.size(30.dp).clip(CircleShape).clickable { vm.clearQuery() },
                        contentAlignment = Alignment.Center,
                    ) {
                        SfIcon(systemName = "xmark.circle.fill", contentDescription = "清空", tint = LabelSecondary, size = 17.dp)
                    }
                }
            }
        }
        if (state.query.isBlank()) {
            val albums = home.playlists
            val artists = albums.asSequence().flatMap { it.tracks.asSequence() }.map { it.artist }
                .filter { it.isNotBlank() && it != "未知艺人" }.distinct().take(10).toList()
            // Coda 探索页浅粉胶囊标签：点击即搜该艺人
            if (artists.isNotEmpty()) item(key = "artist-tags") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    itemsIndexed(artists) { _, artist ->
                        Text(artist, color = Color(0xFFFF8DA1), fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.clip(CircleShape).background(Color(0xFFFF5A78).copy(.13f))
                                .clickable { vm.onQueryChange(artist) }.padding(horizontal = 14.dp, vertical = 7.dp))
                    }
                }
            }
            val chart = home.charts.firstOrNull { it.entries.isNotEmpty() }
            if (chart != null) {
                item(key = "chart-title") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("排行榜", color = LabelPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("  ›", color = LabelSecondary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Text(chart.subtitle.ifBlank { chart.title }, color = LabelSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                val chartTracks = chart.entries.map { it.track }
                itemsIndexed(chart.entries.take(10), key = { _, e -> "chart-${e.rank}-${e.track.id}" }) { i, entry ->
                    ChartRankRow(entry, onClick = { onPlay(chartTracks, i) })
                }
            }
            if (albums.isEmpty() && chart == null) item {
                Text("在左上角选择音源或添加本地音乐", Modifier.fillParentMaxHeight().padding(20.dp), color = LabelSecondary)
            } else if (albums.isNotEmpty()) {
                if (chart == null) item(key = "featured") {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                        FeaturedAlbum(albums.first(), Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1.12f)) {
                            onOpenCollection("playlist", albums.first().id)
                        }
                    }
                }
                if (artists.isNotEmpty()) item(key = "artists") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        itemsIndexed(artists) { _, artist ->
                            io.github.neoruaa.glasmio.ui.GlasmioButton(onClick = { onOpenCollection("artist", artist) }) {
                                Text(artist, color = LabelPrimary, fontSize = 15.sp)
                            }
                        }
                    }
                }
                itemsIndexed(albums.drop(if (chart == null) 1 else 0).chunked(2)) { _, pair ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        pair.forEach { album ->
                            AudioPlaylistCard(album, { onOpenCollection("playlist", album.id) }, Modifier.weight(1f))
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                val tracks = albums.asSequence().flatMap { it.tracks.asSequence() }.distinctBy { it.id }.take(10).toList()
                if (tracks.isNotEmpty()) item { Column(Modifier.padding(horizontal = 20.dp)) { AudioSectionHeader(title = "随心听") } }
                itemsIndexed(tracks) { i, song -> AudioTrackRow(song, onClick = { onPlay(tracks, i) }) }
            }
        } else {
            val results = state.results.orEmpty()
            item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                if (state.searching) CircularProgressIndicator(Modifier.size(24.dp), color = SystemBlue)
                else Text(state.error ?: if (results.isEmpty()) "没有找到相关内容" else "找到 ${results.size} 首歌曲", color = LabelSecondary)
            } }
            itemsIndexed(results) { i, song -> AudioTrackRow(song, onClick = { onPlay(results, i) }) }
        }
    }
}

@Composable
private fun ChartRankRow(entry: com.wye.orbis.data.audio.MusicChartEntry, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AudioCover(entry.track.coverUrl, seedFor(entry.track.id), Modifier.size(52.dp), 11.dp)
        Column(Modifier.weight(1f).padding(horizontal = 13.dp)) {
            Text(entry.track.title, color = LabelPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.track.artist, color = LabelSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${entry.rank}", color = if (entry.rank <= 3) Color(0xFFFF5A6E) else LabelSecondary,
                fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(
                when {
                    entry.change > 0 -> "▲ ${entry.change}"
                    entry.change < 0 -> "▼ ${-entry.change}"
                    else -> "—"
                },
                color = when {
                    entry.change > 0 -> Color(0xFFFF5A6E)
                    entry.change < 0 -> Color(0xFF34C759)
                    else -> LabelSecondary
                },
                fontSize = 10.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/* ------------------------------ 音乐库页 ------------------------------ */

@Composable
fun LibraryPage(
    barLink: OrbisBarScrollLink,
    list: LazyListState,
    inset: Dp,
    vm: AudioViewModel,
    onOpenSources: () -> Unit,
    onOpenCollection: (String, String) -> Unit,
    onOpenList: (String) -> Unit,
    onPlay: (List<MusicTrack>, Int) -> Unit,
    collapseProgress: () -> Float = { 0f },
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val sources by vm.sources.collectAsStateWithLifecycle()
    val playlists by vm.libraryPlaylists.collectAsStateWithLifecycle()
    val recents by app.container.musicLibraryStore.recentTracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val liked by app.container.musicLibraryStore.likedTracks.collectAsStateWithLifecycle(emptyList())
    val local by app.container.musicLibraryStore.localTracks.collectAsStateWithLifecycle(emptyList())
    val loginIds by vm.account.signedInIds.collectAsStateWithLifecycle()
    val names by vm.account.accountNames.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val tracks = when (tab) { 1 -> liked; 2 -> recents; 3 -> local; else -> emptyList() }
    LazyColumn(Modifier.fillMaxSize().nestedScroll(barLink), state = list,
        contentPadding = PaddingValues(top = inset, bottom = 164.dp)) {
        item("heading") { MusicHeading("媒体库", collapseProgress, "歌单、收藏与本地音乐") }
        item(key = "account") {
            // Coda library.png 账号摘要卡：左头像 + 账号摘要 + 4 个圆形快捷按钮
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(22.dp)).background(SurfaceElevated)
                    .border(.8.dp, Separator, RoundedCornerShape(22.dp)).padding(16.dp),
            ) {
                Row(Modifier.fillMaxWidth().clickable(onClick = onOpenSources), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).background(SystemBlue.copy(.16f), CircleShape), contentAlignment = Alignment.Center) {
                        SfIcon(if (loginIds.isEmpty()) "person" else "person.fill", null, tint = SystemBlue, size = 22.dp)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(
                            when {
                                loginIds.size > 1 -> "已登录 ${loginIds.size} 个音源账号"
                                loginIds.size == 1 -> names[loginIds.first()] ?: sources.find { it.id in loginIds }?.name ?: "已登录音源"
                                else -> "音源与账号"
                            },
                            color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                        Text(if (loginIds.isNotEmpty()) "已登录 · 点击管理多平台授权" else if (sources.isEmpty()) "点击添加音源或导入本地音乐" else "登录账号或管理音源",
                            color = LabelSecondary, fontSize = 12.sp)
                    }
                    SfIcon("chevron.right", null, tint = LabelSecondary, size = 12.dp)
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val actions: List<Triple<String, String, () -> Unit>> = listOf(
                        Triple("person", "账号") { onOpenSources() },
                        Triple("heart", "收藏") { tab = 1; scope.launch { list.scrollToItem(0) }; Unit },
                        Triple("clock", "最近") { tab = 2; scope.launch { list.scrollToItem(0) }; Unit },
                        Triple("music.note", "本地") { tab = 3; scope.launch { list.scrollToItem(0) }; Unit },
                    )
                    actions.forEach { (icon, desc, action) ->
                        Box(
                            Modifier.weight(1f).height(42.dp).clip(CircleShape)
                                .background(LabelPrimary.copy(alpha = .07f))
                                .border(.7.dp, Separator, CircleShape)
                                .clickable(onClick = action),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SfIcon(icon, desc, tint = if ((icon == "heart" && tab == 1) || (icon == "clock" && tab == 2) || (icon == "music.note" && tab == 3)) SystemBlue else LabelPrimary, size = 15.dp)
                            }
                        }
                    }
                }
            }
        }
        item(key = "categories") {
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                itemsIndexed(listOf("歌单", "收藏", "最近播放", "本地音乐")) { i, label ->
                    val active = tab == i
                    Text(label, Modifier.clip(CircleShape)
                        .background(if (active) SystemBlue.copy(.16f) else SurfaceElevated)
                        .border(.7.dp, if (active) SystemBlue.copy(.46f) else Separator, CircleShape)
                        .clickable { tab = i; scope.launch { list.scrollToItem(0) } }
                        .padding(horizontal = 15.dp, vertical = 10.dp),
                        fontSize = 14.sp, color = if (active) SystemBlue else LabelPrimary)
                }
            }
        }
        if (tab == 0) {
            item(key = "playlist-header") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.clickable { scope.launch { list.scrollToItem(0) } }, verticalAlignment = Alignment.CenterVertically) {
                        Text("全部歌单", color = LabelPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text(" ›", color = LabelSecondary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(6.dp))
                        Text("${playlists.size}", color = LabelSecondary, fontSize = 15.sp)
                    }
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(34.dp).clip(CircleShape).background(SurfaceElevated).clickable(onClick = onOpenSources),
                        contentAlignment = Alignment.Center) {
                        SfIcon("plus", "添加音源", tint = LabelPrimary, size = 14.dp)
                    }
                }
            }
            if (playlists.isEmpty()) item { EmptyLibrary("还没有歌单", Modifier.fillParentMaxHeight()) }
            itemsIndexed(playlists.chunked(2), key = { i, pair -> "grid:${pair.firstOrNull()?.id ?: i}" }) { _, pair ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    pair.forEach { album ->
                        AudioPlaylistCard(album, { onOpenCollection("playlist", album.id) }, Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            if (tracks.isEmpty()) item { EmptyLibrary(listOf("", "还没有收藏歌曲", "最近没有播放", "还没有添加本地音乐")[tab], Modifier.fillParentMaxHeight()) }
            else item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.clip(CircleShape).background(SystemBlue.copy(.16f)).clickable { onPlay(tracks, 0) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SfIcon("play.fill", null, tint = SystemBlue, size = 12.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("播放全部 · ${tracks.size} 首", color = SystemBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.weight(1f))
                    if (tab != 3) Text("管理", color = LabelSecondary, fontSize = 13.sp,
                        modifier = Modifier.clickable { onOpenList(if (tab == 1) "favorites" else "recent") }.padding(8.dp))
                }
            }
            itemsIndexed(tracks) { i, song -> AudioTrackRow(song, onClick = { onPlay(tracks, i) }) }
        }
    }
}

@Composable
private fun EmptyLibrary(text: String, modifier: Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 64.dp), contentAlignment = Alignment.Center) {
        Text(text, color = LabelSecondary)
    }
}
