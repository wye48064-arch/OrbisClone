package com.wye.orbis.ui.video

import com.wye.orbis.ui.components.scrollEdge

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.video.GenreOption
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.VideoCategory
import com.wye.orbis.data.video.VideoSort
import com.wye.orbis.data.video.VideoSourceConfig
import com.wye.orbis.data.video.defaultSortFor
import com.wye.orbis.data.video.genreNameOf
import com.wye.orbis.data.video.genreOptionsFor
import com.wye.orbis.ui.components.GlassMenuEntry
import com.wye.orbis.ui.components.GlassPopupMenu
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import com.wye.orbis.ui.components.PageGlassHost
import com.wye.orbis.ui.components.OrbisIconButton
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar

data class VideoCategoryUiState(
    val category: VideoCategory = VideoCategory.Trending,
    val loading: Boolean = true,
    val items: List<VideoBrief> = emptyList(),
    val page: Int = 0,
    val totalPages: Int = 1,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val imageBase: String = VideoSourceConfig.DEFAULT_IMAGE_BASE,
    val fromSeed: Boolean = false,
    val genreId: Int? = null,
    val year: Int? = null,
    val sort: VideoSort? = null,
    val query: String = "",
    val searching: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val columns: Int = 3,
)

class VideoCategoryViewModel(app: Application, savedStateHandle: SavedStateHandle) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.videoRepository
    private val libraryStore = container.videoLibraryStore
    private val initialCategory =
        VideoCategory.from(savedStateHandle.get<String>("categoryKey")) ?: VideoCategory.Trending

    private val _uiState = MutableStateFlow(VideoCategoryUiState(category = initialCategory))
    val uiState: StateFlow<VideoCategoryUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var searchJob: Job? = null
    private var generation = 0

    init {
        viewModelScope.launch {
            container.videoSettingsStore.settings.collect { cfg ->
                _uiState.update { it.copy(imageBase = cfg.imageBase) }
            }
        }
        viewModelScope.launch {
            libraryStore.recentSearches.collect { list ->
                _uiState.update { it.copy(recentSearches = list) }
            }
        }
        loadFirst()
    }

    /** 网格切换钮：三列 <-> 两列 */
    fun toggleColumns() {
        _uiState.update { it.copy(columns = if (it.columns == 3) 2 else 3) }
    }

    fun setCategory(category: VideoCategory) {
        if (category == _uiState.value.category) return
        _uiState.update { it.copy(category = category, genreId = null, sort = null) }
        reload()
    }

    fun setGenre(genreId: Int?) {
        if (_uiState.value.genreId == genreId) return
        _uiState.update { it.copy(genreId = genreId) }
        reload()
    }

    fun setYear(year: Int?) {
        if (_uiState.value.year == year) return
        _uiState.update { it.copy(year = year) }
        reload()
    }

    fun setSort(sort: VideoSort?) {
        if (_uiState.value.sort == sort) return
        _uiState.update { it.copy(sort = sort) }
        reload()
    }

    fun onQueryChange(q: String) {
        _uiState.update { it.copy(query = q) }
        searchJob?.cancel()
        generation++
        if (q.isBlank()) {
            loadFirst()
        } else {
            loadJob?.cancel()
            searchJob = viewModelScope.launch {
                delay(350)
                runSearch(q)
            }
        }
    }

    fun submitSearch() {
        val q = _uiState.value.query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch { libraryStore.addRecentSearch(q) }
        searchJob?.cancel()
        loadJob?.cancel()
        generation++
        searchJob = viewModelScope.launch { runSearch(q) }
    }

    fun tapRecentSearch(term: String) {
        _uiState.update { it.copy(query = term) }
        searchJob?.cancel()
        loadJob?.cancel()
        generation++
        searchJob = viewModelScope.launch { runSearch(term) }
    }

    fun clearQuery() {
        _uiState.update { it.copy(query = "") }
        searchJob?.cancel()
        loadFirst()
    }

    fun retry() {
        if (_uiState.value.query.isBlank()) {
            loadFirst()
        } else {
            searchJob?.cancel()
            loadJob?.cancel()
            generation++
            val q = _uiState.value.query
            searchJob = viewModelScope.launch { runSearch(q) }
        }
    }

    private fun reload() {
        if (_uiState.value.query.isBlank()) {
            loadFirst()
        } else {
            searchJob?.cancel()
            loadJob?.cancel()
            generation++
            val q = _uiState.value.query
            searchJob = viewModelScope.launch { runSearch(q) }
        }
    }

    fun loadFirst() {
        loadJob?.cancel()
        generation++
        val gen = generation
        loadJob = viewModelScope.launch {
            val s = _uiState.value
            _uiState.update {
                it.copy(loading = true, searching = false, loadingMore = false, items = emptyList(), error = null, page = 0)
            }
            val page = runCatching {
                repository.fetchCategoryPage(s.category, 1, s.genreId, s.year, s.sort)
            }.getOrNull()
            if (gen != generation) return@launch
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
        if (s.query.isNotBlank() || s.loading || s.searching || s.loadingMore || s.fromSeed) return
        if (s.page <= 0 || s.page >= s.totalPages) return
        val next = s.page + 1
        val gen = generation
        viewModelScope.launch {
            _uiState.update { it.copy(loadingMore = true) }
            val page = runCatching {
                repository.fetchCategoryPage(s.category, next, s.genreId, s.year, s.sort)
            }.getOrNull()
            if (gen != generation) return@launch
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

    private suspend fun runSearch(rawQuery: String) {
        val s = _uiState.value
        val q = rawQuery.trim()
        if (q.isEmpty()) return
        val gen = generation
        _uiState.update {
            it.copy(searching = true, loading = false, loadingMore = false, error = null, items = emptyList())
        }
        val results = runCatching { repository.search(q) }.getOrNull().orEmpty()
        // 当前分类对搜索结果的媒体类型约束
        val filteredByType = when (s.category) {
            VideoCategory.TvPopular -> results.filter { it.mediaType == MediaType.Tv }
            VideoCategory.MoviePopular, VideoCategory.MovieTopRated, VideoCategory.ChineseMovie ->
                results.filter { it.mediaType == MediaType.Movie }
            VideoCategory.Trending -> results
        }
        var list = filteredByType
        s.genreId?.let { id -> list = list.filter { it.genreIds.contains(id) } }
        s.year?.let { y -> list = list.filter { it.year == y.toString() } }
        list = when (s.sort ?: defaultSortFor(s.category)) {
            VideoSort.Rating -> list.sortedByDescending { it.score ?: 0.0 }
            VideoSort.Newest -> list.sortedByDescending { it.year }
            VideoSort.Popular -> list
        }
        val finalList = list.distinctBy { it.mediaType to it.tmdbId }
        _uiState.update { current ->
            // 请求期间 query 或分类 / 筛选项又变了就丢弃旧结果
            if (current.query.trim() != q || gen != generation) {
                current
            } else {
                current.copy(
                    searching = false,
                    loading = false,
                    items = finalList,
                    page = 1,
                    totalPages = 1,
                    fromSeed = false,
                )
            }
        }
    }
}

/**
 * 分类整页：顶部搜索框 + 分类胶囊 + 类型/年份/排序筛选 + 三列海报网格（上滑加载更多）
 * 照 iOS 版截图排版；玻璃返回圆钮浮在采样层上方
 */
@Composable
fun VideoCategoryScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDetail: (VideoBrief) -> Unit,
) {
    val vm: VideoCategoryViewModel = viewModel()
    val state by vm.uiState.collectAsStateWithLifecycle()
    val gridState = rememberLazyGridState()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val focusManager = LocalFocusManager.current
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
    LaunchedEffect(state.category, state.genreId, state.year, state.sort, state.query.isNotBlank()) {
        gridState.scrollToItem(0)
    }

    PageGlassHost(
        modifier = Modifier.fillMaxSize().background(PureBlack),
        sampledContent = {
            Box(Modifier.fillMaxSize().background(PureBlack)) {
                Column(Modifier.fillMaxSize().padding(top = statusTop + 56.dp)) {
                    CategorySearchField(
                        query = state.query,
                        onQueryChange = vm::onQueryChange,
                        onSubmit = {
                            focusManager.clearFocus()
                            vm.submitSearch()
                        },
                        onClear = vm::clearQuery,
                        modifier = Modifier.padding(horizontal = 14.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        items(VideoCategory.entries, key = { it.key }) { category ->
                            VideoCategoryPill(
                                text = category.title,
                                selected = category == state.category,
                                onClick = { vm.setCategory(category) },
                            )
                        }
                    }
                    CategoryFilterRow(
                        category = state.category,
                        genreId = state.genreId,
                        year = state.year,
                        sort = state.sort,
                        columns = state.columns,
                        onGenre = vm::setGenre,
                        onYear = vm::setYear,
                        onSort = vm::setSort,
                        onToggleColumns = vm::toggleColumns,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    val countLine = when {
                        state.searching -> "搜索中…"
                        state.loading -> "加载中…"
                        state.query.isNotBlank() -> "找到 ${state.items.size} 部"
                        state.items.isNotEmpty() -> buildString {
                            append("${state.items.size} 部")
                            if (!state.fromSeed && state.page < state.totalPages) append(" · 上滑加载更多")
                        }
                        else -> ""
                    }
                    if (countLine.isNotBlank()) {
                        Text(
                            text = countLine,
                            color = LabelSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        )
                    }
                    if (state.query.isBlank() && state.recentSearches.isNotEmpty()) {
                        RecentSearchRow(
                            terms = state.recentSearches,
                            onTap = vm::tapRecentSearch,
                            modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp)) {
                        when {
                            (state.loading || state.searching) && state.items.isEmpty() -> LoadingCenter()
                            state.items.isEmpty() -> ErrorCenter(
                                message = state.error
                                    ?: if (state.query.isNotBlank()) "没有找到相关内容" else "暂无内容",
                                onRetry = vm::retry,
                            )
                            else -> LazyVerticalGrid(
                                columns = GridCells.Fixed(state.columns),
                                state = gridState,
                                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 40.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.fillMaxSize().scrollEdge {
                                    if (gridState.firstVisibleItemIndex == 0) gridState.firstVisibleItemScrollOffset else Int.MAX_VALUE
                                },
                            ) {
                                itemsIndexed(
                                    items = state.items,
                                    key = { _, brief -> brief.sourceKey },
                                ) { _, brief ->
                                    PosterCard(
                                        brief = brief,
                                        imageBase = state.imageBase,
                                        onClick = { onOpenDetail(brief) },
                                        modifier = Modifier.fillMaxWidth(),
                                        titleMaxLines = 1,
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
                }
            }
        },
        overlayContent = {
            Box(Modifier.fillMaxSize()) {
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
                        text = state.category.title,
                        color = LabelPrimary,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    OrbisIconButton(SfSymbol.Settings, "设置", onOpenSettings)
                }
            }
        },
    )
}

/* ------------------------------ 搜索框 ------------------------------ */

@Composable
private fun CategorySearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(23.dp))
            .background(SurfaceElevated)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(23.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SfIcon(
            systemName = "magnifyingglass",
            contentDescription = null,
            tint = LabelSecondary,
            size = 17.dp,
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "电影或剧集名称",
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = LabelPrimary, fontSize = 15.sp),
                cursorBrush = SolidColor(SystemBlue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.scaleClickable(onClick = onClear).padding(2.dp)) {
                SfIcon(
                    systemName = "xmark.circle.fill",
                    contentDescription = "清空",
                    tint = LabelSecondary,
                    size = 18.dp,
                )
            }
        }
    }
}

/* ------------------------------ 筛选行 ------------------------------ */

@Composable
private fun CategoryFilterRow(
    category: VideoCategory,
    genreId: Int?,
    year: Int?,
    sort: VideoSort?,
    columns: Int,
    onGenre: (Int?) -> Unit,
    onYear: (Int?) -> Unit,
    onSort: (VideoSort?) -> Unit,
    onToggleColumns: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 14.dp, end = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            item(key = "genre") {
                GenreFilterPill(category = category, selectedId = genreId, onSelect = onGenre)
            }
            item(key = "year") {
                YearFilterPill(selectedYear = year, onSelect = onYear)
            }
            item(key = "sort") {
                SortFilterPill(category = category, selectedSort = sort, onSelect = onSort)
            }
        }
        Box(
            modifier = Modifier
                .padding(end = 14.dp)
                .size(34.dp)
                .scaleClickable(onClick = onToggleColumns)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            SfIcon(
                systemName = if (columns == 3) "square.grid.2x2" else "square.grid.3x3.fill",
                contentDescription = if (columns == 3) "切换为两列" else "切换为三列",
                tint = LabelPrimary,
                size = 16.dp,
            )
        }
    }
}

@Composable
private fun FilterPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(34.dp)
            .scaleClickable(onClick = onClick)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.06f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = LabelPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        SfIcon(systemName = "chevron.down", contentDescription = null, tint = LabelSecondary, size = 9.dp)
    }
}

@Composable
private fun FilterMenuItem(text: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                color = if (selected) SystemBlue else LabelPrimary,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun GenreFilterPill(
    category: VideoCategory,
    selectedId: Int?,
    onSelect: (Int?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val options: List<GenreOption> = remember(category) { genreOptionsFor(category) }
    Box {
        FilterPillButton(
            text = "类型 · ${genreNameOf(category, selectedId) ?: "不限"}",
            onClick = { expanded = true },
        )
        GlassPopupMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            entries = buildList {
                add(GlassMenuEntry("不限", selected = selectedId == null) {
                    expanded = false
                    onSelect(null)
                })
                options.forEach { option ->
                    add(GlassMenuEntry(option.name, selected = selectedId == option.id) {
                        expanded = false
                        onSelect(option.id)
                    })
                }
            },
        )
    }
}

@Composable
private fun YearFilterPill(
    selectedYear: Int?,
    onSelect: (Int?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val years = remember {
        val current = Calendar.getInstance().get(Calendar.YEAR)
        (current downTo current - 15).toList()
    }
    Box {
        FilterPillButton(
            text = "年份 · ${selectedYear?.toString() ?: "不限"}",
            onClick = { expanded = true },
        )
        GlassPopupMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            maxHeight = 420.dp,
            entries = buildList {
                add(GlassMenuEntry("不限", selected = selectedYear == null) {
                    expanded = false
                    onSelect(null)
                })
                years.forEach { y ->
                    add(GlassMenuEntry("$y 年", selected = selectedYear == y) {
                        expanded = false
                        onSelect(y)
                    })
                }
            },
        )
    }
}

@Composable
private fun SortFilterPill(
    category: VideoCategory,
    selectedSort: VideoSort?,
    onSelect: (VideoSort?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val defaultSort = remember(category) { defaultSortFor(category) }
    val current = selectedSort ?: defaultSort
    Box {
        FilterPillButton(
            text = "排序 · ${current.label}",
            onClick = { expanded = true },
        )
        GlassPopupMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            entries = VideoSort.entries.map { option ->
                GlassMenuEntry(option.label, selected = current == option) {
                    expanded = false
                    // 选回分类默认排序时传 null，走原接口
                    onSelect(if (option == defaultSort) null else option)
                }
            },
        )
    }
}

/* ------------------------------ 最近搜索 ------------------------------ */

@Composable
private fun RecentSearchRow(
    terms: List<String>,
    onTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(16.dp))
        SfIcon(systemName = "clock", contentDescription = null, tint = LabelSecondary, size = 14.dp)
        Spacer(Modifier.width(6.dp))
        LazyRow(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(end = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(terms, key = { it }) { term ->
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .scaleClickable(onClick = { onTap(term) })
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(50))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = term,
                        color = LabelPrimary.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
