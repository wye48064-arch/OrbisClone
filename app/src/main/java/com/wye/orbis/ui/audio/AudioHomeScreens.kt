package com.wye.orbis.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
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
import com.wye.orbis.data.audio.MusicChartEntry
import com.wye.orbis.data.audio.MusicPlaylist
import com.wye.orbis.data.audio.MusicTrack

import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.components.liquid.orbisBarScroll
import com.wye.orbis.ui.components.liquid.rememberOrbisPageScrollState
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.Separator
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlin.math.abs

@Composable
private fun AudioScrollColumn(
    barLink: OrbisBarScrollLink,
    content: @Composable () -> Unit,
) {
    val scrollState = rememberOrbisPageScrollState(barLink)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // 空态内容不足一屏时也保留 120dp 可滚动余量，向上滑仍可触发底栏收缩。
        val contentMinHeight = (maxHeight - 164.dp).coerceAtLeast(0.dp) + 120.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .orbisBarScroll(barLink, scrollState),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = contentMinHeight),
            ) {
                content()
            }
            // 给迷你播放条 + 玻璃底栏留出空间
            Spacer(Modifier.height(164.dp))
        }
    }
}

@Composable
fun RecommendedPage(
    addLocal: () -> Unit,
    barLink: OrbisBarScrollLink,
    vm: AudioViewModel,
    onOpenSources: () -> Unit,
    onOpenCollection: (String, String) -> Unit,
    onPlay: (List<MusicTrack>, Int) -> Unit,
) {
    val home by vm.home.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val loading by vm.homeLoading.collectAsStateWithLifecycle()
    val enabledCount = sources.count { it.enabled }

    AudioScrollColumn(barLink) {
        Spacer(Modifier.height(4.dp))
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
            return@AudioScrollColumn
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

        // 歌单横滑
        Column(Modifier.padding(horizontal = 20.dp)) {
            AudioSectionHeader(
                title = "专辑与歌单",
                modifier = Modifier.padding(bottom = 0.dp),
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(home.playlists, key = { _, item -> item.id }) { _, playlist ->
                AudioPlaylistCard(
                    playlist = playlist,
                    onClick = { onOpenCollection("playlist", playlist.id) },
                    modifier = Modifier.width(202.dp),
                )
            }
        }

        val daily = home.dailyTracks
        if (daily.isNotEmpty()) Column(Modifier.padding(horizontal = 20.dp)) {
            AudioSectionHeader(title = "精选歌曲")
        }
        daily.forEachIndexed { index, track ->
            AudioTrackRow(
                track = track,
                onClick = { onPlay(daily, index) },
            )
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
    vm: AudioViewModel,
    onPlay: (List<MusicTrack>, Int) -> Unit,
) {
    val state by vm.explore.collectAsStateWithLifecycle()
    val home by vm.home.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    AudioScrollColumn(barLink) {
        // 搜索框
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

        if (state.query.isBlank()) {
            val tracks = remember(home) { home.playlists.flatMap { it.tracks }.distinctBy { it.id } }
            val artists = remember(tracks) { tracks.map { it.artist }.filter { it.isNotBlank() }.distinct().take(12) }
            if (artists.isNotEmpty()) {
                Column(Modifier.padding(horizontal = 20.dp)) { AudioSectionHeader(title = "艺人") }
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(artists) { _, artist ->
                        io.github.neoruaa.glasmio.ui.GlasmioButton(onClick = { onOpenCollection("artist", artist) }) {
                            Text(artist, color = LabelPrimary, fontSize = 15.sp)
                        }
                    }
                }
            }
            if (home.playlists.isEmpty()) {
                Text("在左上角选择音源或添加本地音乐", Modifier.padding(20.dp), color = LabelSecondary, fontSize = 15.sp)
            } else {
                Column(Modifier.padding(horizontal = 20.dp)) { AudioSectionHeader(title = "浏览专辑与歌单") }
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(home.playlists, key = { _, album -> album.id }) { _, album ->
                        AudioPlaylistCard(album, { onOpenCollection("playlist", album.id) }, Modifier.width(170.dp))
                    }
                }
                Column(Modifier.padding(horizontal = 20.dp)) { AudioSectionHeader(title = "随心听") }
                tracks.take(10).forEachIndexed { i, song -> AudioTrackRow(song, onClick = { onPlay(tracks, i) }) }
            }
        } else {
            // 搜索结果
            Column(Modifier.padding(horizontal = 20.dp)) {
                AudioSectionHeader(
                    title = "搜索结果",
                    subtitle = when {
                        state.searching -> "搜索中…"
                        state.error != null -> state.error
                        state.results != null -> "${state.results!!.size} 首歌曲"
                        else -> null
                    },
                )
            }
            val results = state.results
            when {
                state.searching && results == null -> Box(
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator(Modifier.size(26.dp), color = SystemBlue, strokeWidth = 2.5.dp) }
                results != null && results.isEmpty() -> Box(
                    Modifier.fillMaxWidth().padding(top = 48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = state.error ?: "没有找到相关内容",
                        color = LabelSecondary,
                        fontSize = 14.sp,
                    )
                }
                results != null -> results.forEachIndexed { index, track ->
                    AudioTrackRow(track = track, onClick = { onPlay(results, index) })
                }
            }
        }
    }
}

/* ------------------------------ 音乐库页 ------------------------------ */

@Composable
fun LibraryPage(
    barLink: OrbisBarScrollLink,
    vm: AudioViewModel,
    onOpenSources: () -> Unit,
    onOpenCollection: (String, String) -> Unit,
    onOpenList: (String) -> Unit,
    onPlay: (List<MusicTrack>, Int) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val sources by vm.sources.collectAsStateWithLifecycle()
    val playlists by vm.libraryPlaylists.collectAsStateWithLifecycle()
    val recents by app.container.musicLibraryStore.recentTracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val likedIds by app.container.musicLibraryStore.likedIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val enabledCount = sources.count { it.enabled }

    AudioScrollColumn(barLink) {
        // 音源管理入口（音乐库页）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceElevated)
                .clickable(onClick = onOpenSources)
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SfIcon(systemName = "music.note", contentDescription = null, tint = SystemBlue, size = 19.dp)
            Spacer(Modifier.width(10.dp))
            Text("音源管理", color = LabelPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(
                text = "已导入 ${sources.size} 个 · 启用 $enabledCount 个",
                color = LabelSecondary,
                fontSize = 12.sp,
            )
            Spacer(Modifier.width(4.dp))
            SfIcon(systemName = "chevron.right", contentDescription = null, tint = LabelSecondary, size = 11.dp)
        }

        // 最近 / 下载 / 收藏
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(SurfaceElevated),
        ) {
            LibraryQuickRow(
                symbolName = "clock",
                title = "最近播放",
                count = recents.size,
                onClick = { onOpenList("recent") },
            )
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Separator).padding(horizontal = 14.dp))
            LibraryQuickRow(
                symbolName = "arrow.down.circle",
                title = "下载",
                count = 0,
                onClick = { onOpenList("downloads") },
            )
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Separator))
            LibraryQuickRow(
                symbolName = "heart",
                title = "收藏",
                count = likedIds.size,
                onClick = { onOpenList("favorites") },
            )
        }

        if (playlists.isEmpty()) return@AudioScrollColumn
        // 歌单两列网格
        Column(Modifier.padding(horizontal = 20.dp)) {
            AudioSectionHeader(
                title = "我的专辑与歌单",
            )
        }
        playlists.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { playlist ->
                    AudioPlaylistCard(
                        playlist = playlist,
                        onClick = { onOpenCollection("playlist", playlist.id) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

}

@Composable
private fun LibraryQuickRow(
    symbolName: String,
    title: String,
    count: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(systemName = symbolName, contentDescription = null, tint = LabelSecondary, size = 18.dp)
        Spacer(Modifier.width(11.dp))
        Text(title, color = LabelPrimary, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text("$count", color = LabelSecondary, fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        SfIcon(systemName = "chevron.right", contentDescription = null, tint = LabelSecondary, size = 11.dp)
    }
}
