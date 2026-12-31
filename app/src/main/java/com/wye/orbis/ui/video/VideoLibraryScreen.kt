package com.wye.orbis.ui.video

import com.wye.orbis.ui.components.scrollEdge

import android.app.Application
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.CmsCategory
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.components.PageGlassHost
import com.wye.orbis.ui.components.OrbisIconButton
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 导入片源（苹果 CMS）的资源库页面状态 */
data class VideoLibraryUiState(
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val sourceName: String = "",
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
    val categories: List<CmsCategory> = emptyList(),
    val selectedCategoryId: String = "",
    val items: List<VideoBrief> = emptyList(),
    val page: Int = 1,
    val totalPages: Int = 1,
)

class VideoLibraryViewModel(app: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val sourceId: String = savedStateHandle.get<String>("sourceId").orEmpty()
    private val initialCategoryId: String = savedStateHandle.get<String>("categoryId").orEmpty()
    private val initialTitle: String = savedStateHandle.get<String>("title").orEmpty().ifBlank { "资源库" }

    private val _uiState = MutableStateFlow(
        VideoLibraryUiState(selectedCategoryId = initialCategoryId, sourceName = initialTitle),
    )
    val uiState: StateFlow<VideoLibraryUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            val source = container.videoSourceStore.snapshot().find(sourceId) ?: run {
                _uiState.update { it.copy(loading = false, error = "片源不存在或已被删除") }
                return@launch
            }
            _uiState.update { it.copy(sourceName = source.name) }
            val cats = runCatching { container.videoCmsRepository.fetchCategories(source) }.getOrDefault(emptyList())
            _uiState.update { state ->
                // 若初始 categoryId 不在分类列表里，回退到全部
                val validSelected = state.selectedCategoryId.takeIf { id -> cats.any { it.id == id } }.orEmpty()
                state.copy(categories = cats, selectedCategoryId = validSelected)
            }
            loadPage(reset = true)
        }
    }

    fun selectCategory(categoryId: String) {
        if (_uiState.value.selectedCategoryId == categoryId) return
        _uiState.update { it.copy(selectedCategoryId = categoryId) }
        loadPage(reset = true)
    }

    fun loadMore() {
        val state = _uiState.value
        if (state.loadingMore || state.loading || state.page >= state.totalPages) return
        loadPage(reset = false, page = state.page + 1)
    }

    private fun loadPage(reset: Boolean, page: Int = 1) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            val state = _uiState.value
            val source = container.videoSourceStore.snapshot().find(sourceId)
            if (source == null) {
                _uiState.update { it.copy(loading = false, loadingMore = false, error = "片源不存在或已被删除") }
                return@launch
            }
            _uiState.update {
                if (reset) {
                    it.copy(loading = true, loadingMore = false, error = null, items = emptyList(), page = 1, totalPages = 1)
                } else {
                    it.copy(loadingMore = true, error = null)
                }
            }
            val result = runCatching {
                container.videoCmsRepository.fetchList(
                    source = source,
                    categoryId = state.selectedCategoryId,
                    page = page,
                )
            }.getOrNull()
            if (result == null) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        loadingMore = false,
                        error = if (it.items.isEmpty()) "加载失败，请检查网络或片源是否可用" else null,
                    )
                }
                return@launch
            }
            _uiState.update { cur ->
                cur.copy(
                    loading = false,
                    loadingMore = false,
                    error = null,
                    items = if (reset) result.items else (cur.items + result.items).distinctBy { it.sourceKey },
                    page = result.page,
                    totalPages = result.totalPages,
                )
            }
        }
    }
}

/** 导入片源的资源库：分类筛选 + 三列海报网格 + 分页加载 */
@Composable
fun VideoLibraryScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDetail: (VideoBrief) -> Unit,
    viewModel: VideoLibraryViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    PageGlassHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = 54.dp),
                ) {
                    if (state.categories.isNotEmpty()) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item(key = "all") {
                                VideoCategoryPill(
                                    text = "全部",
                                    selected = state.selectedCategoryId.isEmpty(),
                                    onClick = { viewModel.selectCategory("") },
                                )
                            }
                            items(count = state.categories.size, key = { state.categories[it].id }) { index ->
                                val category = state.categories[index]
                                VideoCategoryPill(
                                    text = category.name,
                                    selected = state.selectedCategoryId == category.id,
                                    onClick = { viewModel.selectCategory(category.id) },
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    Box(Modifier.fillMaxWidth().weight(1f)) {
                        when {
                            state.loading -> {
                                LoadingBlock(Modifier.align(Alignment.Center))
                            }
                            state.items.isEmpty() -> {
                                Text(
                                    text = state.error ?: "这个分类下暂时没有内容",
                                    color = LabelSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                                )
                            }
                            else -> {
                                val edgeState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
                                LazyVerticalGrid(
                                    state = edgeState,
                                    columns = GridCells.Fixed(3),
                                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 36.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier.fillMaxSize().scrollEdge {
                                        if (edgeState.firstVisibleItemIndex == 0) edgeState.firstVisibleItemScrollOffset else Int.MAX_VALUE
                                    },
                                ) {
                                    items(
                                        items = state.items,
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
                                    if (state.page < state.totalPages) {
                                        item(key = "load-more", span = { GridItemSpan(maxLineSpan) }) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(46.dp)
                                                    .scaleClickable(enabled = !state.loadingMore) { viewModel.loadMore() },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (state.loadingMore) {
                                                    CircularProgressIndicator(Modifier.size(20.dp), color = SystemBlue, strokeWidth = 2.dp)
                                                } else {
                                                    Text(
                                                        text = "加载更多（${state.page}/${state.totalPages}）",
                                                        color = SystemBlue,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Medium,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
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
                Text(
                    text = state.sourceName.ifBlank { "资源库" },
                    color = LabelPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
            }
        },
    )
}

@Composable
private fun LoadingBlock(modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.height(24.dp).width(24.dp), color = SystemBlue, strokeWidth = 2.5.dp)
        Spacer(Modifier.height(10.dp))
        Text("加载中…", color = LabelSecondary, fontSize = 12.sp)
    }
}
