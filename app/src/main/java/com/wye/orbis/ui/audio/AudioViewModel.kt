package com.wye.orbis.ui.audio

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wye.orbis.OrbisApplication
import com.wye.orbis.data.audio.MusicHome
import com.wye.orbis.data.audio.MusicPlaylist
import com.wye.orbis.data.audio.MusicSourceConfig
import com.wye.orbis.data.audio.MusicTrack
import com.wye.orbis.data.audio.PlaceholderMusic
import kotlinx.coroutines.Job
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

    val sources: StateFlow<List<MusicSourceConfig>> = container.musicSourceStore.sources
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _home = MutableStateFlow(PlaceholderMusic.home)
    val home: StateFlow<MusicHome> = _home.asStateFlow()

    private val _libraryPlaylists = MutableStateFlow(PlaceholderMusic.playlists)
    val libraryPlaylists: StateFlow<List<MusicPlaylist>> = _libraryPlaylists.asStateFlow()

    private val _homeLoading = MutableStateFlow(false)
    val homeLoading: StateFlow<Boolean> = _homeLoading.asStateFlow()

    private val _explore = MutableStateFlow(ExploreUiState())
    val explore: StateFlow<ExploreUiState> = _explore.asStateFlow()

    private var searchJob: Job? = null

    init {
        // 音源导入 / 启用 / 删除后自动重新拉取首页与歌单
        viewModelScope.launch {
            container.musicSourceStore.sources.collectLatest {
                refreshHome()
                refreshLibraryPlaylists()
            }
        }
    }

    fun refreshHome() {
        viewModelScope.launch {
            _homeLoading.value = true
            val loaded = runCatching { repository.loadHome() }.getOrElse {
                PlaceholderMusic.home.copy(
                    usingPlaceholder = true,
                    message = "加载失败：${it.message ?: "未知错误"}，已用占位版式展示",
                )
            }
            _home.value = loaded
            _homeLoading.value = false
        }
    }

    private fun refreshLibraryPlaylists() {
        viewModelScope.launch {
            _libraryPlaylists.value = runCatching { repository.loadSourcePlaylists() }
                .getOrDefault(PlaceholderMusic.playlists)
        }
    }

    fun refreshAll() {
        refreshHome()
        refreshLibraryPlaylists()
    }

    fun onQueryChange(query: String) {
        _explore.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _explore.update { it.copy(searching = false, results = null, error = null) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(320)
            _explore.update { it.copy(searching = true, error = null) }
            val result = runCatching { repository.search(query).getOrThrow() }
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