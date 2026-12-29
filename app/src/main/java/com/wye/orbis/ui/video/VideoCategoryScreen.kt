package com.wye.orbis.ui.video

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.VideoCategory
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.PureBlack
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VideoCategoryUiState(
    val loading: Boolean = true,
    val items: List<VideoBrief> = emptyList(),
    val page: Int = 0,
    val totalPages: Int = 1,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
    val fromSeed: Boolean = false,
)

class VideoCategoryViewModel(app: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.videoRepository
    val category: VideoCategory = VideoCategory.from(savedStateHandle.get<String>("categoryKey")) ?: VideoCategory.Trending

    private val _uiState = MutableStateFlow(VideoCategoryUiState())
    val uiState: StateFlow<VideoCategoryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.videoSettingsStore.settings.collect { cfg ->
                _uiState.update { it.copy(imageBase = cfg.imageBase) }
            }
        }
        loadFirst()
    }

    fun loadFirst() {
        viewModelScope.launch {
            _uiState.update { it.copy(loading = true, error = null) }
            val page = runCatching { repository.fetchCategoryPage(category, 1) }.getOrNull()
            if (page == null) {
                _uiState.update { it.copy(loading = false, error = "加载失败，请检查网络后重试") }
            } else {
                _uiState.update {
                    it.copy(
                        loading = false,
                        items = page.items,
                        page = page.page,
                        totalPages = page.totalPages,
                        fromSeed = page.fromSeed,
                        error = null,
                    )
                }
            }
        }
    }

    fun loadMore() {
        val s = _uiState.value
        if (s.loading || s.loadingMore || s.fromSeed || s.page <= 0 || s.page >= s.totalPages) return
        val next = s.page + 1
        viewModelScope.launch {
            _uiState.update { it.copy(loadingMore = true) }
            val page = runCatching { repository.fetchCategoryPage(category, next) }.getOrNull()
            _uiState.update { current ->
                if (page == null) {
                    current.copy(loadingMore = false)
                } else {
                    current.copy(
                        items = (current.items + page.items).distinctBy { it.mediaType to it.tmdbId },
                        page = page.page,
                        totalPages = page.totalPages,
                        loadingMore = false,
                    )
                }
            }
        }
    }
}

/** 分类 / 分区「更多」整页三列网格（分页加载，滚到底部自动加载下一页） */
@Composable
fun VideoCategoryScreen(
    onBack: () -> Unit,
    onOpenDetail: (MediaType, Int) -> Unit,
) {
    val vm: VideoCategoryViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val shouldLoadMore by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.items.isNotEmpty() && last >= state.items.size - 8
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) vm.loadMore()
    }

    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack)) {
                when {
                    state.loading && state.items.isEmpty() -> LoadingCenter()
                    state.items.isEmpty() -> ErrorCenter(
                        message = state.error ?: "暂无内容",
                        onRetry = vm::loadFirst,
                    )
                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        state = gridState,
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = 14.dp,
                            top = statusTop + 56.dp,
                            bottom = 40.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        itemsIndexed(
                            items = state.items,
                            key = { _, brief -> "${brief.mediaType.key}-${brief.tmdbId}" },
                        ) { _, brief ->
                            PosterCard(
                                brief = brief,
                                imageBase = state.imageBase,
                                onClick = { onOpenDetail(brief.mediaType, brief.tmdbId) },
                                modifier = Modifier.fillMaxWidth(),
                                titleMaxLines = 2,
                            )
                        }
                        if (state.loadingMore) {
                            item(span = { GridItemSpan(3) }) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        color = Color.White,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        overlayContent = {
            Box(Modifier.fillMaxSize()) {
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
                    Text(vm.category.title, color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.width(44.dp))
                }
            }
        },
    )
}