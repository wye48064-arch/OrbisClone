package com.wye.orbis.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.books.Book
import com.wye.orbis.data.books.BookLibrary
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.ui.components.OrbisGlassPage
import com.wye.orbis.ui.components.OrbisIconButton
import com.wye.orbis.ui.components.OrbisLargeTitleBar
import com.wye.orbis.ui.components.OrbisMetaTag
import com.wye.orbis.ui.components.OrbisSignalDot
import com.wye.orbis.ui.components.liquid.OrbisBarScrollLink
import com.wye.orbis.ui.components.liquid.orbisBarScroll
import com.wye.orbis.ui.components.liquid.rememberOrbisPageScrollState
import com.wye.orbis.ui.navigation.OrbisTab
import com.wye.orbis.ui.theme.HomeGlassBlue
import com.wye.orbis.ui.theme.HomeGlassFill
import com.wye.orbis.ui.theme.HomeGlassRim
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.LabelTertiary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SignalVermilion
import com.wye.orbis.ui.video.watchProgressPlaybackRequest
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol

/**
 * 首页：仅此页采用 Apple 原生黑白蓝（[HomeGlassBlue]）+ 液态玻璃质感。
 * 通过共用深黑底色 [PureBlack]（#080809）、等宽编号标签（01/02/03）以及微弱的朱红状态圆点
 * 与书库 / 音库 / 影库的 Orbis 档案馆视觉自然衔接，切换不割裂。
 */
@Composable
fun HomeScreen(
    barLink: OrbisBarScrollLink,
    onOpenSettings: () -> Unit,
    onTab: (OrbisTab) -> Unit,
    onRead: (String) -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
    onMusic: () -> Unit,
) {
    val context = LocalContext.current
    val app = (context.applicationContext as OrbisApplication).container
    val library = remember { BookLibrary(context) }
    var recent by remember { mutableStateOf<Book?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { revision++; onPauseOrDispose {} }
    LaunchedEffect(revision) { recent = library.shelf().firstOrNull { library.prefs.contains("read:" + it.id) } }
    val songs by app.musicLibraryStore.recentTracks.collectAsStateWithLifecycle(initialValue = emptyList())
    val videos by app.videoLibraryStore.progressList.collectAsStateWithLifecycle(initialValue = emptyList())
    val movie = videos.maxByOrNull { it.updatedAt }
    val song = songs.firstOrNull()
    val book = recent

    // 最近活跃内容（影 > 音 > 书，按存在状态优先展示在顶部液态玻璃卡片）
    val heroTitle: String
    val heroSubtitle: String
    val heroAction: String
    val heroTag: String
    val heroIcon: String
    val onHeroClick: () -> Unit
    when {
        movie != null -> {
            heroTag = "03 / 继续观看 · CINEMA"
            heroTitle = movie.title
            heroSubtitle = "上次观看到这里，轻点立即续播"
            heroAction = "继续观看"
            heroIcon = "play.rectangle"
            onHeroClick = { onPlay(watchProgressPlaybackRequest(movie)) }
        }
        song != null -> {
            heroTag = "02 / 最近播放 · AUDIO"
            heroTitle = song.title
            heroSubtitle = song.artist.ifBlank { "轻点打开播放器" }
            heroAction = "继续播放"
            heroIcon = "music.note"
            onHeroClick = {
                app.musicPlayback.playQueue(songs, 0)
                onMusic()
            }
        }
        book != null -> {
            heroTag = "01 / 正在阅读 · BOOKS"
            heroTitle = book.title
            heroSubtitle = "回到上次阅读章节"
            heroAction = "继续阅读"
            heroIcon = "book"
            onHeroClick = { onRead(book.id) }
        }
        else -> {
            heroTag = "ORBIS · LOCAL ARCHIVE"
            heroTitle = "静默的私人藏馆"
            heroSubtitle = "书籍、音乐与影像均留存在设备本地"
            heroAction = "进入书库"
            heroIcon = "book"
            onHeroClick = { onTab(OrbisTab.Books) }
        }
    }

    OrbisGlassPage {
        Box(
            Modifier
                .fillMaxSize()
                .background(PureBlack)
                .background(
                    Brush.verticalGradient(
                        0f to HomeGlassBlue.copy(alpha = 0.16f),
                        0.32f to HomeGlassBlue.copy(alpha = 0.04f),
                        0.62f to Color.Transparent,
                    ),
                ),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .orbisBarScroll(barLink, rememberOrbisPageScrollState(barLink))
                    .padding(bottom = 180.dp),
            ) {
                OrbisLargeTitleBar(
                    title = "私人藏馆",
                    eyebrow = "ORBIS · 首页 · GLASS",
                    eyebrowDotColor = HomeGlassBlue,
                    showRule = false,
                ) {
                    OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
                }

                // 顶部 Apple 液态玻璃主卡
                val heroShape = RoundedCornerShape(24.dp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp)
                        .clip(heroShape)
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0x22FFFFFF),
                                    HomeGlassBlue.copy(alpha = 0.12f),
                                    Color(0x0DFFFFFF),
                                ),
                            ),
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    Color(0x45FFFFFF),
                                    HomeGlassBlue.copy(alpha = 0.28f),
                                    Color(0x18FFFFFF),
                                ),
                            ),
                            shape = heroShape,
                        )
                        .clickable(onClick = onHeroClick)
                        .padding(20.dp),
                ) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            OrbisMetaTag(
                                text = heroTag,
                                showDot = true,
                                dotColor = HomeGlassBlue,
                                textColor = LabelPrimary.copy(alpha = 0.85f),
                            )
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(HomeGlassBlue.copy(alpha = 0.18f))
                                    .border(1.dp, HomeGlassBlue.copy(alpha = 0.35f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon(heroIcon, null, tint = HomeGlassBlue, size = 18.dp)
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = heroTitle,
                            color = LabelPrimary,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = heroSubtitle,
                            color = LabelSecondary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 5.dp),
                        )
                        Spacer(Modifier.height(18.dp))
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(HomeGlassBlue)
                                .padding(horizontal = 18.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = heroAction,
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.width(6.dp))
                            SfIcon("chevron.right", null, tint = Color.White, size = 12.dp)
                        }
                    }
                }

                // 三大藏馆玻璃入口（编号 01/02/03 桥接到各自 Orbis 档案馆页）
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "藏馆入口",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = LabelPrimary,
                        letterSpacing = (-0.2).sp,
                    )
                    OrbisMetaTag(
                        text = "03 LIBRARIES",
                        textColor = LabelTertiary,
                    )
                }

                Column(
                    Modifier.padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HomeGlassRow(
                        index = "01",
                        icon = "book",
                        label = book?.title ?: "书库",
                        subtitle = if (book == null) "导入本地 TXT / EPUB 电子书" else "继续阅读",
                        hasActive = book != null,
                    ) {
                        if (book == null) onTab(OrbisTab.Books) else onRead(book.id)
                    }
                    HomeGlassRow(
                        index = "02",
                        icon = "music.note",
                        label = song?.title ?: "音库",
                        subtitle = song?.artist ?: "浏览推荐、榜单与音乐库",
                        hasActive = song != null,
                    ) {
                        if (song == null) onTab(OrbisTab.Audio)
                        else {
                            app.musicPlayback.playQueue(songs, 0)
                            onMusic()
                        }
                    }
                    HomeGlassRow(
                        index = "03",
                        icon = "play.rectangle",
                        label = movie?.title ?: "影库",
                        subtitle = if (movie == null) "浏览电影、剧集与片源" else "继续观看",
                        hasActive = movie != null,
                    ) {
                        if (movie == null) onTab(OrbisTab.Video) else onPlay(watchProgressPlaybackRequest(movie))
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeGlassRow(
    index: String,
    icon: String,
    label: String,
    subtitle: String,
    hasActive: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(HomeGlassFill)
            .border(1.dp, HomeGlassRim, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(HomeGlassBlue.copy(alpha = 0.14f))
                .border(1.dp, HomeGlassBlue.copy(alpha = 0.25f), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(icon, null, tint = HomeGlassBlue, size = 21.dp)
        }
        Column(Modifier.padding(horizontal = 14.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = LabelPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (hasActive) {
                    Spacer(Modifier.width(7.dp))
                    // 极细朱红微点：提前预告书/音/影库内的 Orbis 主强调色
                    OrbisSignalDot(color = SignalVermilion, size = 5.dp)
                }
            }
            Text(
                subtitle,
                fontSize = 12.sp,
                color = LabelSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            index,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = LabelTertiary,
            modifier = Modifier.padding(end = 8.dp),
        )
        SfIcon("chevron.right", null, tint = LabelSecondary, size = 13.dp)
    }
}
