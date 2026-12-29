package com.wye.orbis.ui.video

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.data.video.WatchProgress
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideoHistoryUiState(
    val records: List<WatchProgress> = emptyList(),
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
)

class VideoHistoryViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val _uiState = MutableStateFlow(VideoHistoryUiState())
    val uiState: StateFlow<VideoHistoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.videoSettingsStore.settings.collect { cfg ->
                _uiState.update { it.copy(imageBase = cfg.imageBase) }
            }
        }
        viewModelScope.launch {
            container.videoLibraryStore.progressList.collect { list ->
                _uiState.update { it.copy(records = list.sortedByDescending { p -> p.updatedAt }) }
            }
        }
    }
}

/** 影库全部观看记录：纵向 16:9 进度卡，点卡从上次进度续播 */
@Composable
fun VideoHistoryScreen(
    onBack: () -> Unit,
    onPlay: (PlaybackRequest) -> Unit,
) {
    val vm: VideoHistoryViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack)) {
                if (state.records.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        SfIcon(
                            systemName = "arrow.counterclockwise",
                            contentDescription = null,
                            tint = LabelSecondary,
                            size = 34.dp,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("还没有观看记录", color = LabelSecondary, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Text("播放影视后会自动记录进度", color = LabelSecondary.copy(alpha = 0.75f), fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = statusTop + 64.dp,
                            bottom = 32.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(
                            items = state.records,
                            key = { it.key },
                        ) { progress ->
                            WatchProgressCard(
                                progress = progress,
                                imageBase = state.imageBase,
                                onClick = { onPlay(watchProgressPlaybackRequest(progress)) },
                                modifier = Modifier.fillMaxWidth(),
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
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VideoGlassIconButton(
                    systemName = "chevron.backward",
                    contentDescription = "返回",
                    onClick = onBack,
                )
                Spacer(Modifier.weight(1f))
                Text("全部记录", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(44.dp))
            }
        },
    )
}