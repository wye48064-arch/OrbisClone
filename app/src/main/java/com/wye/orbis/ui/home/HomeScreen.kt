package com.wye.orbis.ui.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.books.Book
import com.wye.orbis.data.books.BookLibrary
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.ui.components.*
import com.wye.orbis.ui.components.liquid.*
import com.wye.orbis.ui.navigation.OrbisTab
import com.wye.orbis.ui.theme.*
import com.wye.orbis.ui.video.watchProgressPlaybackRequest
import io.github.neoruaa.glasmio.icons.*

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
    OrbisGlassPage {
        Column(Modifier.fillMaxSize().background(PureBlack)
            .orbisBarScroll(barLink, rememberOrbisPageScrollState(barLink)).padding(bottom = 180.dp)) {
            OrbisLargeTitleBar("私人藏馆") {
                OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
            }
            Text("最近使用", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = LabelPrimary,
                modifier = Modifier.padding(start = 20.dp, top = 28.dp, bottom = 8.dp))
            HomeRow("book", book?.title ?: "书库", if (book == null) "导入本地电子书" else "继续阅读") {
                if (book == null) onTab(OrbisTab.Books) else onRead(book.id)
            }
            HomeRow("music.note", song?.title ?: "音库", song?.artist ?: "浏览推荐与音乐库") {
                if (song == null) onTab(OrbisTab.Audio)
                else { app.musicPlayback.playQueue(songs, 0); onMusic() }
            }
            HomeRow("play.rectangle", movie?.title ?: "影库", if (movie == null) "浏览电影与剧集" else "继续观看") {
                if (movie == null) onTab(OrbisTab.Video) else onPlay(watchProgressPlaybackRequest(movie))
            }
        }
    }
}

@Composable
private fun HomeRow(icon: String, label: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 17.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SfIcon(icon, null, tint = SystemBlue, size = 24.dp)
        Column(Modifier.padding(horizontal = 16.dp).weight(1f)) {
            Text(label, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = LabelPrimary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 13.sp, color = LabelSecondary, maxLines = 1)
        }
        SfIcon("chevron.right", null, tint = LabelSecondary, size = 14.dp)
    }
    HorizontalDivider(Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = Separator)
}
