package com.wye.orbis.ui.audio

import com.wye.orbis.ui.components.scrollEdge

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.audio.MusicPlaylist
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.components.PageGlassHost
import com.wye.orbis.ui.components.OrbisIconButton
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.launch

/**
 * 专辑 / 歌单详情页（视觉参考 Coda 的 Detail 页）：
 * 封面取色氛围底（连续渐变到纯黑，无断层） + 大封面 + 星标 + 播放胶囊 + 曲目列表。
 */
@Composable
fun AudioCollectionScreen(
    kind: String,
    id: String,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPlayer: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as OrbisApplication
    val repository = remember { app.container.musicRepository }
    val playback = remember { app.container.musicPlayback }
    val libraryStore = remember { app.container.musicLibraryStore }
    val scope = rememberCoroutineScope()

    var collection by remember(kind, id) { mutableStateOf<MusicPlaylist?>(null) }
    var loaded by remember(kind, id) { mutableStateOf(false) }
    var attempt by remember(kind, id) { mutableStateOf(0) }
    var issue by remember(kind, id) { mutableStateOf<String?>(null) }
    LaunchedEffect(kind, id, attempt) {
        issue = null
        loaded = false
        collection = try { repository.loadCollection(kind, id) }
        catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (error: Exception) {
            issue = (error as? com.wye.netease.NetEase.SourceError)?.message ?: "请检查网络连接后重试"
            null
        }
        loaded = true
    }

    val likedIds by libraryStore.likedIds.collectAsStateWithLifecycle(initialValue = emptySet())
    val currentTrack by playback.queueManager.currentTrack.collectAsStateWithLifecycle()
    val accent = rememberAccentColor(collection?.coverUrl, seedFor(collection?.id ?: id))
    val label = when (kind) { "artist" -> "艺人"; "album" -> "专辑"; else -> "歌单" }

    PageGlassHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            // 封面取色氛围：从顶部主色连续渐变到纯黑，中间不切层，避免出现横线断层
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to accent.copy(alpha = 0.66f),
                            0.32f to accent.copy(alpha = 0.34f),
                            0.62f to accent.copy(alpha = 0.10f),
                            0.86f to PureBlack,
                            1.0f to PureBlack,
                        ),
                    ),
            )
        },
        overlayContent = {
        if (!loaded) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = LabelPrimary, strokeWidth = 2.5.dp)
            }
        } else if (collection == null) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("暂时无法加载$label", color = LabelPrimary, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(issue ?: "请检查音源是否启用", color = LabelSecondary, fontSize = 13.sp, textAlign = TextAlign.Center)
                androidx.compose.material3.TextButton({ attempt++ }) { Text("重新加载") }
            }
        } else {
            val data = collection!!
            val tracks = data.tracks
            val edgeState = androidx.compose.foundation.lazy.rememberLazyListState()
            LazyColumn(
                state = edgeState,
                modifier = Modifier.fillMaxSize().scrollEdge {
                    if (edgeState.firstVisibleItemIndex == 0) edgeState.firstVisibleItemScrollOffset else Int.MAX_VALUE
                },
                contentPadding = PaddingValues(bottom = 140.dp),
            ) {
                item(key = "hero") {
                    CollectionHero(
                        data = data,
                        kindLabel = label,
                        onPlay = {
                            if (tracks.isNotEmpty()) {
                                playback.playQueue(tracks, 0)
                                onOpenPlayer()
                            }
                        },
                    )
                }
                item(key = "tracks-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("曲目", color = LabelPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("${tracks.size} 首", color = LabelSecondary, fontSize = 12.sp)
                    }
                }
                if (tracks.isEmpty()) {
                    item(key = "empty-tracks") {
                        Text(
                            text = "该$label 暂无可播放曲目",
                            color = LabelSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                        )
                    }
                } else {
                    itemsIndexed(tracks, key = { index, track -> "${track.id}-$index" }) { index, track ->
                        val liked = likedIds.contains(track.id)
                        AudioTrackRow(
                            track = track,
                            index = index + 1,
                            isCurrent = currentTrack?.id == track.id,
                            showCover = true,
                            showDuration = false,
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
                                        systemName = if (liked) "heart.fill" else "heart",
                                        contentDescription = if (liked) "取消收藏" else "收藏",
                                        tint = if (liked) SystemBlue else LabelSecondary,
                                        size = 17.dp,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }

        // 顶部固定玻璃返回按钮
        AudioGlassIconButton(
            systemName = "chevron.backward",
            contentDescription = "返回",
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 12.dp, top = 8.dp),
        )
        OrbisIconButton(
            SfSymbol.Settings,
            "设置",
            onOpenSettings,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 12.dp, top = 8.dp),
        )
        }
    )
}

@Composable
private fun CollectionHero(
    data: MusicPlaylist,
    kindLabel: String,
    onPlay: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 26.dp).padding(top = 82.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AudioCover(
            coverUrl = data.coverUrl,
            seed = seedFor(data.id),
            modifier = Modifier.size(226.dp),
            cornerRadius = 16.dp,
        )
        Spacer(Modifier.height(18.dp))
        Text(
            text = data.title,
            color = LabelPrimary,
            fontSize = 25.sp,
            lineHeight = 31.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (data.subtitle.isNotBlank() && data.subtitle != "${data.trackCount} 首") {
            Text(
                text = data.subtitle,
                color = LabelSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        Text(
            text = if (data.id.startsWith(com.wye.netease.NetEase.ID + ":")) "网易云音乐 · ${data.tracks.size} 首"
                else "$kindLabel · ${data.trackCount} 首",
            color = LabelSecondary.copy(alpha = 0.86f),
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (data.description.isNotBlank()) {
            Text(
                text = data.description,
                color = LabelSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        if (data.rating > 0) {
            Spacer(Modifier.height(12.dp))
            AudioStarRating(rating = data.rating, starSize = 14.dp, showValue = true)
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(SystemBlue)
                .audioScaleClickable(onClick = onPlay)
                .padding(horizontal = 28.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SfIcon(systemName = "play.fill", contentDescription = null, tint = androidx.compose.ui.graphics.Color.White, size = 15.dp)
            Spacer(Modifier.width(8.dp))
            Text("播放", color = androidx.compose.ui.graphics.Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
