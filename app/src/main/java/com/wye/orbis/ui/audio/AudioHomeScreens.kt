package com.wye.orbis.ui.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.AlertDialog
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
import com.wye.orbis.data.audio.PlaceholderMusic
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.components.liquid.orbisBarScroll
import com.wye.orbis.ui.components.liquid.rememberOrbisPageScrollState
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .orbisBarScroll(barLink, scrollState),
    ) {
        content()
        // 给迷你播放条 + 玻璃底栏留出空间
        Spacer(Modifier.height(164.dp))
    }
}

@Composable
private fun PlaceholderNotice(
    text: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceElevated)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(systemName = "music.note", contentDescription = null, tint = SystemBlue, size = 17.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            color = LabelSecondary,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f),
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = actionText,
                color = SystemBlue,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

/* ------------------------------ 推荐页 ------------------------------ */

@Composable
fun RecommendedPage(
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
            val notice = when {
                enabledCount == 0 -> "还没有导入音源，当前为占位示例版式；导入后显示你导入音源的真实内容"
                else -> home.message ?: "音源暂未返回数据，已切换为占位示例版式"
            }
            PlaceholderNotice(text = notice, actionText = "去导入", onAction = onOpenSources)
            Spacer(Modifier.height(8.dp))
        } else if (loading) {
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
                title = "热门歌单",
                subtitle = if (home.usingPlaceholder) "占位示例 · 导入音源后替换" else "来自已启用的音源",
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
                    modifier = Modifier.width(148.dp),
                )
            }
        }

        // 每日推荐（无账号：热门数据，不编造个性化）
        Column(Modifier.padding(horizontal = 20.dp)) {
            AudioSectionHeader(
                title = "每日推荐",
                subtitle = if (home.usingPlaceholder) "热门数据 · 占位示例" else "热门数据 · 未接入账号不做个性化",
            )
        }
        val daily = home.dailyTracks
        daily.forEachIndexed { index, track ->
            AudioTrackRow(
                track = track,
                onClick = { onPlay(daily, index) },
            )
        }

        // 新歌速递
        Column(Modifier.padding(horizontal = 20.dp)) {
            AudioSectionHeader(title = "新歌速递", subtitle = if (home.usingPlaceholder) "占位示例" else "音源近期曲目")
        }
        val fresh = home.newTracks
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

        // 榜单分区
        val charts = home.charts
        charts.forEach { chart ->
            Column(Modifier.padding(horizontal = 20.dp)) {
                AudioSectionHeader(
                    title = chart.title,
                    subtitle = chart.subtitle,
                    actionText = "播放全部",
                    onAction = {
                        val tracks = chart.entries.map { it.track }
                        if (tracks.isNotEmpty()) onPlay(tracks, 0)
                    },
                )
            }
            val chartTracks = chart.entries.map { it.track }
            chart.entries.forEachIndexed { index, entry ->
                ChartEntryRow(
                    entry = entry,
                    onClick = { onPlay(chartTracks, index) },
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
private fun ChartEntryRow(
    entry: MusicChartEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .audioScaleClickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.rank.toString(),
            color = if (entry.rank <= 3) LabelPrimary else LabelSecondary,
            fontSize = 17.sp,
            fontWeight = if (entry.rank <= 3) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.width(26.dp),
        )
        AudioCover(
            coverUrl = entry.track.coverUrl,
            seed = seedFor(entry.track.id),
            modifier = Modifier.size(44.dp),
            cornerRadius = 8.dp,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.track.title,
                color = LabelPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = entry.track.artist,
                color = LabelSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                entry.change > 0 -> {
                    SfIcon(systemName = "chevron.up", contentDescription = "上升", tint = SystemBlue, size = 11.dp)
                    Text("${entry.change}", color = SystemBlue, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                entry.change < 0 -> {
                    SfIcon(systemName = "chevron.down", contentDescription = "下降", tint = LabelSecondary, size = 11.dp)
                    Text("${abs(entry.change)}", color = LabelSecondary, fontSize = 12.sp)
                }
                else -> Text("—", color = LabelSecondary, fontSize = 12.sp)
            }
        }
    }
}

/* ------------------------------ 探索页 ------------------------------ */

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExplorePage(
    barLink: OrbisBarScrollLink,
    vm: AudioViewModel,
    onPlay: (List<MusicTrack>, Int) -> Unit,
) {
    val state by vm.explore.collectAsStateWithLifecycle()
    val home by vm.home.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val enabled = sources.any { it.enabled }
    var selectedChartId by remember(home.charts) { mutableStateOf(home.charts.firstOrNull()?.id) }
    val charts = if (home.usingPlaceholder) PlaceholderMusic.charts else home.charts.ifEmpty { PlaceholderMusic.charts }
    val selectedChart = charts.firstOrNull { it.id == selectedChartId } ?: charts.firstOrNull()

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
            if (!enabled) {
                PlaceholderNotice(
                    text = "未导入音源：热门词、榜单与分类为占位数据，导入音源后可搜索真实曲库",
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Column(Modifier.padding(horizontal = 20.dp)) {
                AudioSectionHeader(title = "热门搜索", subtitle = if (enabled) "热门搜索词" else "占位示例")
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PlaceholderMusic.hotKeywords.forEach { word ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { vm.onQueryChange(word) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(word, color = LabelPrimary, fontSize = 13.sp)
                    }
                }
            }

            // 排行榜：名次 + 涨幅
            Column(Modifier.padding(horizontal = 20.dp)) {
                AudioSectionHeader(title = "排行榜", subtitle = if (enabled) "名次与涨幅" else "占位示例数据")
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                charts.forEach { chart ->
                    val active = chart.id == selectedChart?.id
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (active) SystemBlue else Color.White.copy(alpha = 0.08f))
                            .clickable { selectedChartId = chart.id }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = chart.title,
                            color = if (active) Color.White else LabelSecondary,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            selectedChart?.let { chart ->
                val tracks = chart.entries.map { it.track }
                chart.entries.forEachIndexed { index, entry ->
                    ChartEntryRow(entry = entry, onClick = { onPlay(tracks, index) })
                }
            }

            // 分类
            Column(Modifier.padding(horizontal = 20.dp)) {
                AudioSectionHeader(title = "分类", subtitle = "按风格浏览")
            }
            PlaceholderMusic.categories.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowItems.forEach { cat ->
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .height(58.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(SurfaceElevated)
                                .audioScaleClickable { vm.onQueryChange(cat.name) }
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SfIcon(systemName = cat.symbolName, contentDescription = null, tint = SystemBlue, size = 19.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(cat.name, color = LabelPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        } else {
            // 搜索结果
            Column(Modifier.padding(horizontal = 20.dp)) {
                AudioSectionHeader(
                    title = "搜索结果",
                    subtitle = when {
                        state.searching -> "搜索中…"
                        state.error != null -> state.error
                        state.results != null -> "${state.results!!.size} 首歌曲" + if (!enabled) " · 占位数据" else ""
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
    var showLoginInfo by remember { mutableStateOf(false) }
    val enabledCount = sources.count { it.enabled }

    AudioScrollColumn(barLink) {
        // 登录占位（不伪造账号、不伪造头像信息）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceElevated)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(systemName = "person.fill", contentDescription = null, tint = LabelSecondary, size = 20.dp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("未登录", color = LabelPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "账号登录后续接入，当前仅使用本地记录与已导入音源",
                    color = LabelSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .clickable { showLoginInfo = true }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("登录", color = LabelPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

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
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 14.dp))
            LibraryQuickRow(
                symbolName = "arrow.down.circle",
                title = "下载",
                count = 0,
                onClick = { onOpenList("downloads") },
            )
            Box(Modifier.fillMaxWidth().height(0.5.dp).background(Color.White.copy(alpha = 0.08f)))
            LibraryQuickRow(
                symbolName = "heart",
                title = "收藏",
                count = likedIds.size,
                onClick = { onOpenList("favorites") },
            )
        }

        // 歌单两列网格
        Column(Modifier.padding(horizontal = 20.dp)) {
            AudioSectionHeader(
                title = "歌单",
                subtitle = if (enabledCount == 0) "占位示例 · 导入音源后显示真实歌单" else "来自已启用的音源",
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

    if (showLoginInfo) {
        AlertDialog(
            onDismissRequest = { showLoginInfo = false },
            containerColor = SurfaceElevated,
            title = { Text("登录暂未接入", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "当前版本不接入账号体系，也不会伪造登录状态或头像信息。账号与多音源登录后续再移植。",
                    color = LabelSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { showLoginInfo = false }) {
                    Text("知道了", color = SystemBlue, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            },
        )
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