package com.wye.orbis.ui.video

import com.wye.orbis.ui.components.headerEdge

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.VideoFavorite
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.data.video.VideoSourceIds
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.components.PageGlassHost
import com.wye.orbis.ui.components.OrbisIconButton
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideoFavoritesUiState(
    val favorites: List<VideoFavorite> = emptyList(),
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
)

class VideoFavoritesViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val _uiState = MutableStateFlow(VideoFavoritesUiState())
    val uiState: StateFlow<VideoFavoritesUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.videoSettingsStore.settings.collect { cfg ->
                _uiState.update { it.copy(imageBase = cfg.imageBase) }
            }
        }
        viewModelScope.launch {
            container.videoLibraryStore.favorites.collect { list ->
                _uiState.update { it.copy(favorites = list.sortedByDescending { f -> f.addedAt }) }
            }
        }
    }
}

/** 影库收藏整页：三列海报网格，点击进详情 */
@Composable
fun VideoFavoritesScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDetail: (VideoBrief) -> Unit,
) {
    val vm: VideoFavoritesViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    PageGlassHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack)) {
                if (state.favorites.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        SfIcon(
                            systemName = "heart",
                            contentDescription = null,
                            tint = LabelSecondary,
                            size = 34.dp,
                        )
                        Spacer(Modifier.padding(top = 12.dp))
                        Text("还没有收藏", color = LabelSecondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.padding(top = 6.dp))
                        Text("在影视详情页点爱心即可收藏", color = LabelSecondary.copy(alpha = 0.75f), fontSize = 13.sp)
                    }
                } else {
                    val edgeState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                    LazyVerticalGrid(
                        state = edgeState,
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = statusTop + 64.dp,
                            bottom = 32.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize().headerEdge {
                            if (edgeState.firstVisibleItemIndex == 0) edgeState.firstVisibleItemScrollOffset else Int.MAX_VALUE
                        },
                    ) {
                        items(
                            items = state.favorites,
                            key = { it.key },
                        ) { fav ->
                            val brief = fav.toBrief()
                            PosterCard(
                                brief = brief,
                                imageBase = state.imageBase,
                                onClick = { onOpenDetail(brief) },
                                modifier = Modifier.fillMaxWidth(),
                                titleMaxLines = 2,
                            )
                        }
                    }
                }
            }
        },
        overlayContent = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VideoGlassIconButton(
                    systemName = "chevron.backward",
                    contentDescription = "返回",
                    onClick = onBack,
                )
                Spacer(Modifier.weight(1f))
                Text("我的收藏", color = androidx.compose.ui.graphics.Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
            }
        },
    )
}

internal fun VideoFavorite.toBrief() = VideoBrief(
    mediaType = MediaType.from(this.mediaType) ?: MediaType.Movie,
    tmdbId = this.tmdbId,
    title = this.title,
    posterPath = this.posterPath,
    backdropPath = this.backdropPath,
    year = this.year,
    score = this.score,
    overview = "",
    sourceId = this.sourceId.orEmpty().ifBlank { VideoSourceIds.TMDB },
    vodId = this.vodId.orEmpty(),
)
