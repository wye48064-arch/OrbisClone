package com.wye.orbis.data.audio

import okhttp3.OkHttpClient

/**
 * 音库仓库：所有远端数据都来自用户导入并启用的音源；
 * 没有启用音源时回落到 [PlaceholderMusic] 占位版式，并明确标记 usingPlaceholder。
 */
class MusicRepository(
    private val sourceStore: MusicSourceStore,
    private val client: OkHttpClient,
) {
    val lyrics = LyricRepository { track -> fetchLyricsRaw(track) }

    private suspend fun enabledSources(): List<MusicSourceConfig> =
        sourceStore.snapshot().filter { it.enabled }

    private suspend fun configFor(sourceId: String?): MusicSourceConfig? {
        if (sourceId == null) return null
        return sourceStore.snapshot().firstOrNull { it.id == sourceId && it.enabled }
    }

    private fun apiFor(config: MusicSourceConfig) = MusicSourceApi(config, client)

    suspend fun loadHome(): MusicHome {
        val source = enabledSources().firstOrNull() ?: return PlaceholderMusic.home
        val api = apiFor(source)
        val result = runCatching { api.playlists().getOrThrow() }
        val playlists = result.getOrNull().orEmpty()
        if (playlists.isEmpty()) {
            val reason = result.exceptionOrNull()?.message ?: "歌单接口返回为空"
            return PlaceholderMusic.home.copy(
                usingPlaceholder = true,
                message = "音源「${source.name}」暂未返回歌单（$reason），已用占位版式展示",
            )
        }
        val tracks = playlists.flatMap { it.tracks }.distinctBy { it.id }
        val daily = tracks.take(6).ifEmpty { PlaceholderMusic.dailyTracks }
        val fresh = tracks.drop(2).take(5).ifEmpty { tracks.takeLast(5) }.ifEmpty { PlaceholderMusic.newTracks }
        val charts = if (tracks.isEmpty()) PlaceholderMusic.charts else listOf(
            MusicChart(
                id = "source-hot",
                title = "热门榜",
                subtitle = "${source.name} · 歌单曲目热度",
                entries = tracks.take(8).mapIndexed { i, t -> MusicChartEntry(i + 1, t, 0) },
            ),
            MusicChart(
                id = "source-new",
                title = "新歌榜",
                subtitle = "${source.name} · 歌单曲目",
                entries = tracks.drop(2).take(8).mapIndexed { i, t -> MusicChartEntry(i + 1, t, 0) }.ifEmpty {
                    tracks.take(6).mapIndexed { i, t -> MusicChartEntry(i + 1, t, 0) }
                },
            ),
        )
        return MusicHome(
            playlists = playlists,
            dailyTracks = daily,
            newTracks = fresh,
            charts = charts,
            usingPlaceholder = false,
        )
    }

    suspend fun loadSourcePlaylists(): List<MusicPlaylist> {
        val enabled = enabledSources()
        if (enabled.isEmpty()) return PlaceholderMusic.playlists
        return enabled.flatMap { cfg ->
            runCatching { apiFor(cfg).playlists().getOrThrow() }.getOrDefault(emptyList())
        }.ifEmpty { PlaceholderMusic.playlists }
    }

    suspend fun search(keyword: String): Result<List<MusicTrack>> {
        val q = keyword.trim()
        if (q.isEmpty()) return Result.success(emptyList())
        val enabled = enabledSources()
        if (enabled.isEmpty()) {
            val hits = PlaceholderMusic.allTracks.filter {
                it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true) || it.album.contains(q, ignoreCase = true)
            }
            // 占位版式下点分类词时，用占位曲目撑出列表，避免看起来像搜索坏了
            if (hits.isEmpty() && PlaceholderMusic.categories.any { it.name == q }) {
                return Result.success(PlaceholderMusic.allTracks.take(6))
            }
            return Result.success(hits)
        }
        var lastError: Throwable? = null
        enabled.forEach { cfg ->
            val res = runCatching { apiFor(cfg).search(q).getOrThrow() }
            if (res.isSuccess) return Result.success(res.getOrThrow())
            lastError = res.exceptionOrNull()
        }
        return Result.failure(lastError ?: IllegalStateException("搜索失败"))
    }

    suspend fun loadCollection(kind: String, id: String): MusicPlaylist? {
        val placeholder = if (kind == "album") PlaceholderMusic.album(id) else PlaceholderMusic.playlist(id)
        if (placeholder != null) return placeholder
        val sourceId = id.substringBefore(':', missingDelimiterValue = "")
        val cfg = configFor(sourceId) ?: return null
        return runCatching {
            apiFor(cfg).playlists().getOrThrow().firstOrNull { it.id == id }
        }.getOrNull()
    }

    suspend fun resolvePlayUrl(track: MusicTrack, quality: String = track.quality): Result<String> {
        if (track.isPlaceholder) {
            return Result.failure(IllegalStateException("当前为占位示例歌曲，尚未导入可用音源，无法获取播放地址"))
        }
        val cfg = configFor(track.sourceId)
            ?: return Result.failure(IllegalStateException("该歌曲所属音源未导入或已停用"))
        return runCatching {
            apiFor(cfg).playUrl(track, quality).getOrThrow()
        }.recoverCatching { err ->
            throw IllegalStateException("播放地址获取失败：${err.message ?: "未知错误"}")
        }
    }

    private suspend fun fetchLyricsRaw(track: MusicTrack): String? {
        if (track.isPlaceholder) return null
        val cfg = configFor(track.sourceId) ?: return null
        return apiFor(cfg).lyrics(track).getOrNull()
    }
}