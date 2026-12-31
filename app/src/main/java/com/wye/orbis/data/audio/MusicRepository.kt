package com.wye.orbis.data.audio

import okhttp3.OkHttpClient
import com.wye.netease.NetEase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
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

class MusicRepository(
    private val library: MusicLibraryStore,
    private val sourceStore: MusicSourceStore,
    private val client: OkHttpClient,
) {
    var pluginBridge: com.wye.orbis.plugin.PluginMusicBridge? = null
    val lyrics = LyricRepository { track -> fetchLyricsRaw(track) }

    private suspend fun enabledSources(): List<MusicSourceConfig> {
        val bridge = pluginBridge
        val plugins = bridge?.ensureReadyForRepository().orEmpty()
        val neteasePluginActive = bridge != null && plugins.any { it.enabled && it.id == bridge.netEaseSourceId }
        val base = sourceStore.snapshot().filterNot { it.id == NetEase.ID && neteasePluginActive }
        return sourceStore.selected.first().let { choice ->
            (plugins + base).filter { it.enabled && (choice.isEmpty() || it.id == choice) }
        }
    }

    private suspend fun configFor(sourceId: String?): MusicSourceConfig? {
        if (sourceId == null) return null
        return sourceStore.snapshot().firstOrNull { it.id == sourceId && it.enabled }
    }

    val account = MusicAccount()
    private fun apiFor(config: MusicSourceConfig) = MusicSourceApi(config, client, account = account)

    suspend fun loadHome(): MusicHome {
        val choice = sourceStore.selected.first()
        val local = if (choice.isEmpty() || choice == LOCAL_MUSIC) localAlbums(library.localTracks.first()) else emptyList()
        val allSources = enabledSources()
        val bridge = pluginBridge
        val pluginSources = allSources.filter { bridge?.isPluginSourceId(it.id) == true }
        val jsonSources = allSources.filterNot { bridge?.isPluginSourceId(it.id) == true }
        val remote = if (jsonSources.isEmpty()) emptyList() else
            aggregateMusicSources(jsonSources) { apiFor(it).playlists() }.getOrNull().orEmpty()
        val pluginData = if (bridge != null && pluginSources.isNotEmpty()) {
            try { bridge.loadHomeData(pluginSources) }
            catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { Pair(emptyList(), emptyList()) }
            catch (c: kotlinx.coroutines.CancellationException) { throw c }
            catch (error: Throwable) { Pair(emptyList(), emptyList()) }
        } else Pair(emptyList(), emptyList())
        val playlists = (pluginData.first + remote + local).distinctBy { it.id }
        val tracks = (pluginData.second + pluginData.first.flatMap { it.tracks } + remote.flatMap { it.tracks }).distinctBy { it.id }
        return MusicHome(playlists, tracks.take(6), tracks.drop(6).take(10), emptyList(), playlists.isEmpty())
    }

    suspend fun search(keyword: String): Result<List<MusicTrack>> {
        val q = keyword.trim()
        if (q.isEmpty()) return Result.success(emptyList())
        val choice = sourceStore.selected.first()
        val local = if (choice.isEmpty() || choice == LOCAL_MUSIC) library.localTracks.first().filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        } else emptyList()
        val enabled = enabledSources()
        if (enabled.isEmpty()) return Result.success(local)
        val bridge = pluginBridge
        val pluginSources = enabled.filter { bridge?.isPluginSourceId(it.id) == true }
        val jsonSources = enabled.filterNot { bridge?.isPluginSourceId(it.id) == true }
        val remote = if (jsonSources.isEmpty()) Result.success(emptyList()) else aggregateMusicSources(jsonSources) { apiFor(it).search(q) }
        val pluginList = if (bridge != null && pluginSources.isNotEmpty()) bridge.search(pluginSources, q).getOrNull().orEmpty() else emptyList()
        if (remote.isFailure && local.isEmpty() && pluginList.isEmpty()) return remote
        return Result.success((local + pluginList + remote.getOrNull().orEmpty()).distinctBy { it.id })
    }

    suspend fun publicPicks(id: String) = withContext(Dispatchers.IO) {
        if (configFor(NetEase.ID) == null) emptyList()
        else runCatching { NetEase.detail(id.substringAfter(':').toLong()).tracks.take(16).map { it.asTrack() } }
            .getOrDefault(emptyList())
    }

    suspend fun loadCollection(kind: String, id: String): MusicPlaylist? {
        val bridge = pluginBridge
        if (bridge != null && bridge.isPluginPlaylistId(id)) {
            return try { bridge.loadPlaylistByEncodedId(id) }
            catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { null }
            catch (c: kotlinx.coroutines.CancellationException) { throw c }
            catch (error: Throwable) { null }
        }
        if (kind == "artist" || kind == "album") {
            val hits = search(id).getOrNull().orEmpty().filter {
                (if (kind == "artist") it.artist else it.album).equals(id, ignoreCase = true)
            }
            if (hits.isNotEmpty()) return MusicPlaylist(id, id,
                subtitle = if (kind == "artist") "艺人" else hits.first().artist,
                coverUrl = hits.first().coverUrl, tracks = hits)
            if (kind == "artist") return null
        }
        if (id.startsWith("local:")) return localAlbums(library.localTracks.first()).find { it.id == id }
        val sourceId = id.substringBefore(':', missingDelimiterValue = "")
        val cfg = configFor(sourceId) ?: return null
        if (sourceId == NetEase.ID) return withContext(Dispatchers.IO) {
            sourceStore.cloud.playlist(id.substringAfter(':').toLong())
        }
        return withContext(Dispatchers.IO) { apiFor(cfg).playlists().getOrNull()?.firstOrNull { it.id == id } }
    }

    suspend fun resolvePlayUrl(track: MusicTrack, quality: String = track.quality): Result<String> {
        if (track.sourceId == LOCAL_MUSIC) {
            val saved = library.localTracks.first().firstOrNull { it.id == track.id }
                ?: return Result.failure(IllegalArgumentException("本地文件未导入"))
            return Result.success(saved.id.removePrefix("local:"))
        }
        if (track.isPlaceholder) {
            return Result.failure(IllegalStateException("当前为占位示例歌曲，尚未导入可用音源，无法获取播放地址"))
        }
        val bridge = pluginBridge
        if (bridge != null && bridge.isPluginTrack(track)) {
            return try { bridge.resolvePlayUrl(track, quality) }
            catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { Result.failure(IllegalStateException("获取播放地址超时，请重试")) }
            catch (c: kotlinx.coroutines.CancellationException) { throw c }
            catch (error: Throwable) { Result.failure(error) }
        }
        val cfg = configFor(track.sourceId)
            ?: return Result.failure(IllegalStateException("该歌曲所属音源未导入或已停用"))
        if (cfg.id == NetEase.ID) {
            return try {
                Result.success(sourceStore.cloud.playback(track.id.substringAfter(':').toLong()))
            } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (error: Exception) { Result.failure(error) }
        }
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
        val bridge = pluginBridge
        if (bridge != null && bridge.isPluginTrack(track)) {
            return try { bridge.rawLyrics(track) }
            catch (timeout: kotlinx.coroutines.TimeoutCancellationException) { null }
            catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
            catch (error: Throwable) { null }
        }
        val cfg = configFor(track.sourceId) ?: return null
        return withContext(Dispatchers.IO) { apiFor(cfg).lyrics(track).getOrNull() }
    }
}
