package com.wye.orbis.ui.audio

import com.wye.orbis.ui.components.scrollEdge

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.OrbisApplication
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisIconButton
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.launch

/** 音乐库二级列表页：最近播放 / 下载（暂未开放，不伪造记录）/ 收藏 */
@Composable
fun AudioListScreen(
    kind: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val playback = remember { app.container.musicPlayback }
    val libraryStore = remember { app.container.musicLibraryStore }
    val scope = rememberCoroutineScope()

    val recents by libraryStore.recentTracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val liked by libraryStore.likedTracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val currentTrack by playback.queueManager.currentTrack.collectAsStateWithLifecycle()

    val title = when (kind) {
        "favorites" -> "收藏"
        "downloads" -> "下载"
        else -> "最近播放"
    }
    val tracks = when (kind) {
        "favorites" -> liked
        "downloads" -> emptyList()
        else -> recents
    }
    val likedIds = liked.map { it.id }.toSet()

    OrbisGlassPage {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PureBlack)
                .navigationBarsPadding(),
        ) {
            OrbisTopBar(
                title = title,
                onBack = onBack,
                actions = {
                    if (kind == "recent" && tracks.isNotEmpty()) {
                        TextButton(onClick = { scope.launch { libraryStore.clearRecent() } }) {
                            Text("清空", color = SystemBlue, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
                },
            )

            if (tracks.isEmpty()) {
                Column(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier.size(64.dp).clip(CircleShape).background(SurfaceElevated),
                        contentAlignment = Alignment.Center,
                    ) {
                        SfIcon(
                            systemName = when (kind) {
                                "favorites" -> "heart"
                                "downloads" -> "arrow.down.circle"
                                else -> "clock"
                            },
                            contentDescription = null,
                            tint = LabelSecondary,
                            size = 25.dp,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = when (kind) {
                            "favorites" -> "还没有收藏歌曲"
                            "downloads" -> "下载功能暂未开放"
                            else -> "还没有播放记录"
                        },
                        color = LabelPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = when (kind) {
                            "favorites" -> "在播放页或歌单详情点爱心即可收藏到本地"
                            "downloads" -> "当前版本不提供离线下载，也不会展示伪造的下载记录"
                            else -> "播放任意歌曲后会出现在这里"
                        },
                        color = LabelSecondary,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                val edgeState = androidx.compose.foundation.lazy.rememberLazyListState()
                LazyColumn(
                    state = edgeState,
                    modifier = Modifier.weight(1f).fillMaxWidth().scrollEdge {
                        if (edgeState.firstVisibleItemIndex == 0) edgeState.firstVisibleItemScrollOffset else Int.MAX_VALUE
                    },
                    contentPadding = PaddingValues(top = 6.dp, bottom = 130.dp),
                ) {
                    item(key = "summary") {
                        Text(
                            text = "共 ${tracks.size} 首",
                            color = LabelSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 20.dp).padding(bottom = 6.dp),
                        )
                    }
                    itemsIndexed(tracks, key = { index, item -> "${item.id}-$index" }) { index, track ->
                        val isLiked = likedIds.contains(track.id)
                        AudioTrackRow(
                            track = track,
                            showCover = true,
                            showDuration = false,
                            isCurrent = currentTrack?.id == track.id,
                            onClick = {
                                playback.playQueue(tracks, index)
                                onOpenPlayer()
                            },
                            trailing = {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable { scope.launch { libraryStore.toggleLike(track) } },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SfIcon(
                                        systemName = if (isLiked) "heart.fill" else "heart",
                                        contentDescription = if (isLiked) "取消收藏" else "收藏",
                                        tint = if (isLiked) SystemBlue else LabelSecondary,
                                        size = 17.dp,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
