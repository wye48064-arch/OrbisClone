package com.wye.orbis.ui.video

import com.wye.orbis.ui.components.headerEdge

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.LabelTertiary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.components.PageGlassHost
import com.wye.orbis.ui.components.OrbisIconButton
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideoSearchUiState(
    val query: String = "",
    val results: List<VideoBrief> = emptyList(),
    val searching: Boolean = false,
    val searched: Boolean = false,
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
)

class VideoSearchViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.videoRepository
    private val _uiState = MutableStateFlow(VideoSearchUiState())
    val uiState: StateFlow<VideoSearchUiState> = _uiState.asStateFlow()
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            container.videoSettingsStore.settings.collect { cfg ->
                _uiState.update { it.copy(imageBase = cfg.imageBase) }
            }
        }
    }

    fun onQueryChange(query: String) {
        _uiState.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(results = emptyList(), searching = false, searched = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(350)
            _uiState.update { it.copy(searching = true) }
            val result = runCatching { repository.search(query) }.getOrDefault(emptyList())
            if (_uiState.value.query == query) {
                _uiState.update { it.copy(results = result, searching = false, searched = true) }
            }
        }
    }
}

/** 影库内搜索页（详情页玻璃搜索按钮进入），结果三列网格 */
@Composable
fun VideoSearchScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDetail: (VideoBrief) -> Unit,
) {
    val vm: VideoSearchViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        delay(220)
        runCatching { focusRequester.requestFocus() }
        keyboard?.show()
    }

    PageGlassHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack).imePadding()) {
                when {
                    state.query.isBlank() -> Unit
                    state.searching && state.results.isEmpty() -> LoadingCenter()
                    state.searched && state.results.isEmpty() -> Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("没有找到相关内容", color = LabelSecondary, fontSize = 15.sp)
                    }
                    state.results.isNotEmpty() -> {
                        val edgeState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                        LazyVerticalGrid(
                            state = edgeState,
                            columns = GridCells.Fixed(3),
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                end = 14.dp,
                                top = statusTop + 62.dp,
                                bottom = 32.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.fillMaxSize().headerEdge {
                                if (edgeState.firstVisibleItemIndex == 0) edgeState.firstVisibleItemScrollOffset else Int.MAX_VALUE
                            },
                        ) {
                            items(
                                items = state.results,
                                key = { it.sourceKey },
                            ) { brief ->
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
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(RoundedCornerShape(50))
                        .background(SurfaceElevated)
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (state.query.isEmpty()) {
                        Text("搜索电影、剧集", color = LabelTertiary, fontSize = 15.sp)
                    }
                    BasicTextField(
                        value = state.query,
                        onValueChange = vm::onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(color = LabelPrimary, fontSize = 15.sp),
                        cursorBrush = SolidColor(SystemBlue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    )
                }
                Spacer(Modifier.width(8.dp))
                OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
            }
        },
    )
}
