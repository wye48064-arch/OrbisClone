package com.wye.orbis.data.audio

import okhttp3.OkHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

internal suspend fun <T> aggregateMusicSources(
    sources: List<MusicSourceConfig>,
    request: (MusicSourceConfig) -> Result<List<T>>,
): Result<List<T>> = coroutineScope {
    val replies = sources.filter { it.enabled }.map { source ->
        async(Dispatchers.IO) { request(source) }
    }.awaitAll()
    val successful = replies.mapNotNull { it.getOrNull() }
    if (successful.isEmpty()) Result.failure(replies.firstNotNullOfOrNull { it.exceptionOrNull() }
        ?: IllegalStateException("没有可用音源"))
    else Result.success(successful.flatten())
}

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
        val sources = enabledSources()
        if (sources.isEmpty()) return PlaceholderMusic.home
        val result = aggregateMusicSources(sources) { apiFor(it).playlists() }
        val playlists = result.getOrNull().orEmpty().distinctBy { it.id }
        if (playlists.isEmpty()) return PlaceholderMusic.home.copy(
            message = result.exceptionOrNull()?.message ?: "已启用的音源暂未返回歌单",
        )
        val tracks = playlists.flatMap { it.tracks }.distinctBy { it.id }
        val daily = tracks.take(6)
        val fresh = tracks.drop(2).take(5).ifEmpty { tracks.takeLast(5) }
        val charts = if (tracks.isEmpty()) emptyList() else listOf(
            MusicChart(
                id = "source-hot",
                title = "热门榜",
                subtitle = "已启用音源 · 歌单曲目热度",
                entries = tracks.take(8).mapIndexed { i, t -> MusicChartEntry(i + 1, t, 0) },
            ),
            MusicChart(
                id = "source-new",
                title = "新歌榜",
                subtitle = "已启用音源 · 歌单曲目",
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
        return aggregateMusicSources(enabled) { apiFor(it).search(q) }
            .map { tracks -> tracks.distinctBy { it.id } }
    }

    suspend fun loadCollection(kind: String, id: String): MusicPlaylist? {
        if (kind == "artist" || kind == "album") {
            val hits = search(id).getOrNull().orEmpty().filter {
                (if (kind == "artist") it.artist else it.album).equals(id, ignoreCase = true)
            }
            if (hits.isNotEmpty()) return MusicPlaylist(id, id,
                subtitle = if (kind == "artist") "艺人" else hits.first().artist,
                coverUrl = hits.first().coverUrl, tracks = hits)
            if (kind == "artist") return null
        }
        val placeholder = if (kind == "album") PlaceholderMusic.album(id) else PlaceholderMusic.playlist(id)
        if (placeholder != null) return placeholder
        val sourceId = id.substringBefore(':', missingDelimiterValue = "")
        val cfg = configFor(sourceId) ?: return null
        return withContext(Dispatchers.IO) { apiFor(cfg).playlists().getOrNull()?.firstOrNull { it.id == id } }
    }

    suspend fun resolvePlayUrl(track: MusicTrack, quality: String = track.quality): Result<String> {
        if (track.isPlaceholder) {
            return Result.failure(IllegalStateException("当前为占位示例歌曲，尚未导入可用音源，无法获取播放地址"))
        }
        val cfg = configFor(track.sourceId)
            ?: return Result.failure(IllegalStateException("该歌曲所属音源未导入或已停用"))
        return withContext(Dispatchers.IO) {
            apiFor(cfg).playUrl(track, quality.ifBlank { "SQ" })
        }.recoverCatching { err ->
            throw IllegalStateException("播放地址获取失败：${err.message ?: "未知错误"}")
        }
    }

    suspend fun lyricsFrom(track: MusicTrack, sourceId: String?): ParsedLyrics {
        if (sourceId == null || sourceId == track.sourceId || track.isPlaceholder) return lyrics.load(track)
        val cfg = configFor(sourceId) ?: return ParsedLyrics(emptyList())
        // 各音源歌曲 ID 不互通，先在指定源按歌名和艺人重新匹配。
        val match = withContext(Dispatchers.IO) {
            apiFor(cfg).search(track.title).getOrNull()?.firstOrNull {
                it.title.equals(track.title, true) && it.artist.equals(track.artist, true)
            }
        }
        return if (match == null) ParsedLyrics(emptyList()) else lyrics.load(match)
    }

    private suspend fun fetchLyricsRaw(track: MusicTrack): String? {
        if (track.isPlaceholder) return null
        val cfg = configFor(track.sourceId) ?: return null
        return withContext(Dispatchers.IO) { apiFor(cfg).lyrics(track).getOrNull() }
    }
}
