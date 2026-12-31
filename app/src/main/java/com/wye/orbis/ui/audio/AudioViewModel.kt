package com.wye.orbis.ui.audio

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wye.orbis.OrbisApplication
import com.wye.netease.NetEase
import com.wye.orbis.data.audio.MusicHome
import com.wye.orbis.data.audio.MusicPlaylist
import com.wye.orbis.data.audio.MusicSourceConfig
import com.wye.orbis.data.audio.MusicTrack
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExploreUiState(
    val query: String = "",
    val searching: Boolean = false,
    val results: List<MusicTrack>? = null,
    val error: String? = null,
)

class AudioViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as OrbisApplication).container
    private val repository = container.musicRepository

    val sources: StateFlow<List<MusicSourceConfig>> = kotlinx.coroutines.flow.combine(
        container.musicSourceStore.sources,
        container.pluginBridge.sourceConfigs,
    ) { base, plugins ->
        val hideBuiltin = plugins.any { it.enabled && it.id == container.pluginBridge.netEaseSourceId }
        (plugins + base.filterNot { it.id == NetEase.ID && hideBuiltin }).distinctBy { it.id }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val account = repository.account
    val personal = container.musicSourceStore.personal.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val selected = container.musicSourceStore.selected.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    fun select(id: String) { viewModelScope.launch { container.musicSourceStore.select(id) } }

    private val emptyHome = MusicHome(emptyList(), emptyList(), emptyList(), emptyList(), true)
    private val _home = MutableStateFlow(emptyHome)
    val home: StateFlow<MusicHome> = _home.asStateFlow()

    private val _libraryPlaylists = MutableStateFlow(emptyList<MusicPlaylist>())
    val libraryPlaylists: StateFlow<List<MusicPlaylist>> = _libraryPlaylists.asStateFlow()

    private val _homeLoading = MutableStateFlow(false)
    val homeLoading: StateFlow<Boolean> = _homeLoading.asStateFlow()

    private val _explore = MutableStateFlow(ExploreUiState())
    val explore: StateFlow<ExploreUiState> = _explore.asStateFlow()

    private var homeJob: Job? = null
    private var searchJob: Job? = null

    init {
        container.pluginHost.ensureStartedAsync()
        // 音源导入 / 启用 / 删除后自动重新拉取首页与歌单（同时合并插件来源变化）
        viewModelScope.launch {
            combine(sources, container.musicSourceStore.selected,
                container.musicLibraryStore.localTracks, account.signedIn,
                container.pluginBridge.accountEpoch) { configs, id, local, login, _ ->
                account.check(configs.filterNot { it.baseUrl.startsWith("meisource://") })
                Triple(configs.filter { it.enabled && (id.isEmpty() || it.id == id) }, id to local, login)
            }.distinctUntilChanged().collectLatest {
                _home.value = emptyHome
                _libraryPlaylists.value = emptyList()
                refreshHome()
                if (_explore.value.query.isNotBlank()) onQueryChange(_explore.value.query)
            }
        }
    }

    fun refreshHome() {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            _homeLoading.value = true
            val loaded = runCatching { withContext(Dispatchers.IO) { repository.loadHome() } }
                .getOrElse { emptyHome.copy(message = "无法加载音源") }
            ensureActive()
            _home.value = loaded
            _libraryPlaylists.value = loaded.playlists.filterNot { it.id.startsWith(NetEase.ID + ":") }
            _homeLoading.value = false
            // Show covers immediately. Enrich recommendations without delaying the first frame.
            val first = loaded.playlists.firstOrNull { it.id.startsWith(NetEase.ID + ":") }
            if (first != null) {
                val picks = repository.publicPicks(first.id)
                ensureActive()
                if (picks.isNotEmpty()) {
                    val songs = (loaded.dailyTracks + picks + loaded.newTracks).distinctBy { it.id }
                    _home.value = loaded.copy(dailyTracks = songs.take(6), newTracks = songs.drop(6).take(10))
                }
            }
        }
    }

    fun refreshAll() = refreshHome()

    fun onQueryChange(query: String) {
        _explore.update { ExploreUiState(query = query, searching = query.isNotBlank()) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _explore.update { it.copy(searching = false, results = null, error = null) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(320)
            _explore.update { it.copy(searching = true, error = null) }
            val result = runCatching { withContext(Dispatchers.IO) { repository.search(query).getOrThrow() } }
            ensureActive()
            if (_explore.value.query == query) {
                result.onSuccess { list ->
                    _explore.update { it.copy(searching = false, results = list, error = null) }
                }.onFailure { err ->
                    _explore.update {
                        it.copy(searching = false, results = emptyList(), error = "搜索失败：${err.message ?: "未知错误"}")
                    }
                }
            }
        }
    }

    fun clearQuery() {
        onQueryChange("")
    }
}
