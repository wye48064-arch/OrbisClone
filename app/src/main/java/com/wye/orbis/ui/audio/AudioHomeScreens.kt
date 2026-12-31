package com.wye.orbis.ui.audio

import com.wye.netease.NetEase
import com.wye.orbis.data.audio.asPlaylist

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
import com.wye.orbis.ui.components.liquid.orbisBarViewport
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.launch

@Composable
private fun MusicHeading(title: String) {
    Text(title, Modifier.fillMaxWidth().padding(start = 20.dp, bottom = 10.dp),
        color = LabelPrimary, fontSize = 32.sp, fontWeight = FontWeight.Bold)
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
) {
    val home by vm.home.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val loading by vm.homeLoading.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val enabledCount = sources.count { it.enabled && (selected.isEmpty() || it.id == selected) }

    LazyColumn(Modifier.fillMaxSize().nestedScroll(barLink).orbisBarViewport(barLink, "Audio", list), state = list,
        contentPadding = PaddingValues(top = inset, bottom = 164.dp)) {
        item("heading") { MusicHeading("首页") }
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
                            if (enabledCount > 0) TextButton(vm::refreshHome) { Text("重新加载") }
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

                val featured = home.playlists.take(if (home.playlists.size > 5) 4 else 1)
                if (featured.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    val width = minOf(370.dp, maxWidth - if (featured.size > 1) 60.dp else 40.dp)
                    val row = rememberLazyListState()
                    LazyRow(state = row, contentPadding = PaddingValues(horizontal = 20.dp),
                        flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(row),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(featured, key = { _, item -> item.id }) { _, album ->
                            FeaturedAlbum(album, Modifier.width(width).aspectRatio(1.22f)) {
                                onOpenCollection("playlist", album.id)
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
                        itemsIndexed(home.playlists.drop(featured.size), key = { _, item -> item.id }) { _, album ->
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
private fun FeaturedAlbum(album: MusicPlaylist, modifier: Modifier, open: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(modifier.clip(shape).clickable(onClick = open)) {
        AudioCover(album.coverUrl, seedFor(album.id), Modifier.matchParentSize(), 22.dp)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            0f to Color.Transparent, .42f to Color.Transparent, 1f to Color.Black.copy(.84f))))
        Column(Modifier.align(Alignment.BottomStart).padding(18.dp)) {
            Text(album.subtitle.ifBlank { "${album.trackCount} 首歌曲" }, color = Color.White.copy(.8f),
                fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(album.title, fontSize = 23.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
                color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.matchParentSize().border(.65.dp, Color.White.copy(.18f), shape))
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
) {
    val state by vm.explore.collectAsStateWithLifecycle()
    val home by vm.home.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    androidx.compose.runtime.LaunchedEffect(state.query) { if (state.query.isNotBlank()) list.scrollToItem(0) }
    LazyColumn(Modifier.fillMaxSize().nestedScroll(barLink).orbisBarViewport(barLink, "Audio", list), state = list,
        contentPadding = PaddingValues(top = inset, bottom = 164.dp)) {
        item("heading") { MusicHeading("发现") }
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
            if (albums.isEmpty()) item {
                Text("在左上角选择音源或添加本地音乐", Modifier.fillParentMaxHeight().padding(20.dp), color = LabelSecondary)
            } else {
                item(key = "featured") {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), contentAlignment = Alignment.Center) {
                        FeaturedAlbum(albums.first(), Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1.12f)) {
                            onOpenCollection("playlist", albums.first().id)
                        }
                    }
                }
                val artists = albums.asSequence().flatMap { it.tracks.asSequence() }.map { it.artist }
                    .filter { it.isNotBlank() && it != "未知艺人" }.distinct().take(12).toList()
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
                itemsIndexed(albums.drop(1).chunked(2)) { _, pair ->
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

/* ------------------------------ 音乐库页 ------------------------------ */

@Composable
fun LibraryPage(
    addLocal: () -> Unit,
    barLink: OrbisBarScrollLink,
    list: LazyListState,
    inset: Dp,
    vm: AudioViewModel,
    onOpenSources: () -> Unit,
    onOpenCollection: (String, String) -> Unit,
    onOpenList: (String) -> Unit,
    onPlay: (List<MusicTrack>, Int) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val sources by vm.sources.collectAsStateWithLifecycle()
    val saved by vm.libraryPlaylists.collectAsStateWithLifecycle()
    val cloud = rememberCloudAccount()
    val id by vm.selected.collectAsStateWithLifecycle()
    val personal by vm.personal.collectAsStateWithLifecycle()
    val useCloud = (id.isEmpty() || id == NetEase.ID) && sources.any { it.id == NetEase.ID && it.enabled }
    val playlists = remember(saved, personal, useCloud) {
        if (useCloud) personal?.playlists.orEmpty().map { it.asPlaylist() } + saved else saved
    }
    val recents by app.container.musicLibraryStore.recentTracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val liked by app.container.musicLibraryStore.likedTracks.collectAsStateWithLifecycle(emptyList())
    val local by app.container.musicLibraryStore.localTracks.collectAsStateWithLifecycle(emptyList())
    val login by vm.account.signedIn.collectAsStateWithLifecycle()
    val profile by vm.account.displayName.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val tracks = when (tab) { 1 -> liked; 2 -> recents; 3 -> local; else -> emptyList() }
    LazyColumn(Modifier.fillMaxSize().nestedScroll(barLink).orbisBarViewport(barLink, "Audio", list), state = list,
        contentPadding = PaddingValues(top = inset, bottom = 164.dp)) {
        item("heading") { MusicHeading("媒体库") }
        item(key = "account") {
            Row(Modifier.fillMaxWidth().clickable {
                if (useCloud) cloud(CloudAction.Sync) else onOpenSources()
            }.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(50.dp).background(SystemBlue.copy(.15f), CircleShape), contentAlignment = Alignment.Center) {
                    SfIcon("person", null, tint = SystemBlue, size = 24.dp)
                }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(if (useCloud) personal?.name ?: "网易云音乐" else profile ?: sources.find { it.id == login }?.name ?: "音源与账号",
                        color = LabelPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Text(if (useCloud) {
                        if (personal == null) "登录并同步歌单" else "已同步 ${personal?.playlists?.size} 个歌单 · 点按刷新"
                    } else if (login != null) "已登录 · 管理授权" else if (sources.isEmpty()) "添加音源" else "登录或管理音源",
                        color = LabelSecondary, fontSize = 13.sp)
                }
                SfIcon("chevron.right", null, tint = LabelSecondary, size = 13.dp)
            }
        }
        item("library-actions") {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                TextButton(addLocal) { Text("添加本地音乐") }
                Spacer(Modifier.weight(1f))
                TextButton(onOpenSources) { Text("管理音源") }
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
            if (playlists.isEmpty()) item { EmptyLibrary("还没有歌单", Modifier.fillParentMaxHeight()) }
            itemsIndexed(playlists, key = { _, album -> "album:" + album.id }) { _, album ->
                Row(Modifier.fillMaxWidth().clickable { onOpenCollection("playlist", album.id) }
                    .padding(horizontal = 20.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    AudioCover(album.coverUrl, seedFor(album.id), Modifier.size(68.dp), 13.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                        Text(album.title, color = LabelPrimary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(album.subtitle.ifBlank { "${album.trackCount} 首" }, fontSize = 13.sp, color = LabelSecondary, maxLines = 1)
                    }
                    SfIcon("chevron.right", null, tint = LabelSecondary, size = 12.dp)
                }
            }
        } else {
            if (tracks.isEmpty()) item { EmptyLibrary(listOf("", "还没有收藏歌曲", "最近没有播放", "还没有添加本地音乐")[tab], Modifier.fillParentMaxHeight()) }
            else item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton({ onPlay(tracks, 0) }) { Text("播放全部 · ${tracks.size} 首") }
                    Spacer(Modifier.weight(1f))
                    if (tab != 3) TextButton({ onOpenList(if (tab == 1) "favorites" else "recent") }) { Text("管理") }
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
