package com.wye.orbis.plugin

import android.net.Uri
import com.ljyh.mei.source.api.*
import com.ljyh.mei.source.script.ScriptMusicProvider
import com.wye.orbis.data.audio.MusicHome
import com.wye.orbis.data.audio.MusicPlaylist
import com.wye.orbis.data.audio.MusicSourceConfig
import com.wye.orbis.data.audio.SourceEndpoints
import com.wye.orbis.data.audio.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.util.Locale

/**
 * 把 MeiloX 插件 MusicProvider 桥进 Orbis 既有的 MusicTrack / MusicPlaylist / 搜索 / 首页 / 播放 / 歌词。
 * - 插件来源以 "meisource:<instanceId>" 作为 MusicSourceConfig.id，不写入原 JSON 音源 DataStore；
 * - 歌曲 id 内嵌 instanceId 与 TrackRefCodec 编码，进程重启恢复播放队列后仍能无损还原播放与歌词；
 * - 当插件版网易云（org.meilox.source.netease）就绪时，对上层隐藏 Codex 内置 NetEase.ID 入口以避免双网易云，
 *   不删除 :source-netease 文件也不改 MusicSourceStore 数据。
 */
class PluginMusicBridge(private val host: OrbisPluginHost) {
    companion object {
        const val SOURCE_PREFIX = "meisource:"
        private const val TRACK_PREFIX = "meitrack|"
        private const val PLAYLIST_PREFIX = "meipl|"
        private const val NETEASE_BUNDLED_PLUGIN_ID = "org.meilox.source.netease"
        private const val NETEASE_INSTANCE_ID = "script:$NETEASE_BUNDLED_PLUGIN_ID:default"
    }

    private val _accountEpoch = kotlinx.coroutines.flow.MutableStateFlow(0L)
    val accountEpoch: Flow<Long> = _accountEpoch
    fun notifySessionChanged() { _accountEpoch.value = _accountEpoch.value + 1L }

    val netEaseSourceId: String get() = sourceIdOf(NETEASE_INSTANCE_ID)

    fun sourceIdOf(instanceIdValue: String): String = SOURCE_PREFIX + instanceIdValue
    fun isPluginSourceId(id: String?): Boolean = id?.startsWith(SOURCE_PREFIX) == true
    fun isPluginTrack(track: MusicTrack): Boolean = track.id.startsWith(TRACK_PREFIX)
    fun isPluginPlaylistId(id: String?): Boolean = id?.startsWith(PLAYLIST_PREFIX) == true

    private fun providerInstanceId(sourceId: String): String? =
        if (isPluginSourceId(sourceId)) sourceId.removePrefix(SOURCE_PREFIX) else null

    private fun scriptProviders(): List<ScriptMusicProvider> =
        host.registry.providers.value.filterIsInstance<ScriptMusicProvider>()

    private fun snapshotSourceConfigs(onlyReady: Boolean): List<MusicSourceConfig> =
        scriptProviders()
            .filter { !onlyReady || it.status == SourceStatus.READY }
            .sortedByDescending { it.manifest.id == NETEASE_BUNDLED_PLUGIN_ID }
            .map { p ->
                MusicSourceConfig(
                    id = sourceIdOf(p.instanceId.value),
                    name = p.displayName,
                    version = p.manifest.version,
                    baseUrl = "meisource://${p.manifest.id}",
                    endpoints = SourceEndpoints(),
                    enabled = p.status == SourceStatus.READY,
                    importedAt = 0L,
                )
            }

    /** 给 AudioViewModel / UI 来源胶囊用的响应式插件来源列表。 */
    val sourceConfigs: Flow<List<MusicSourceConfig>> =
        combine(host.installed, host.registry.providers, host.registry.revision) { _, _, _ ->
            snapshotSourceConfigs(onlyReady = true).map { it.copy(enabled = true) }
        }.distinctUntilChanged()

    fun pluginSourceConfigsSnapshot(): List<MusicSourceConfig> = snapshotSourceConfigs(onlyReady = true)

    suspend fun ensureReadyForRepository(): List<MusicSourceConfig> {
        host.ensureStarted()
        return pluginSourceConfigsSnapshot()
    }

    fun isNetEasePluginReady(): Boolean =
        pluginSourceConfigsSnapshot().any { it.id == netEaseSourceId && it.enabled }

    private fun Track.toMusicTrack(sourceId: String): MusicTrack = MusicTrack(
        id = "$TRACK_PREFIX$sourceId|${TrackRefCodec.encode(ref)}",
        title = title,
        artist = artists.joinToString(" / ") { it.name }.ifBlank { "未知艺人" },
        album = album.title,
        coverUrl = artworkUrl.takeIf { it.isNotBlank() },
        durationMs = durationMs.coerceAtLeast(0L),
        sourceId = sourceId,
        quality = "SQ",
    )


    private fun encodePlaylistId(sourceId: String, playlistId: String): String =
        "$PLAYLIST_PREFIX${Uri.encode(sourceId)}|${Uri.encode(playlistId)}"

    private fun decodePlaylistId(id: String): Pair<String, String>? {
        if (!id.startsWith(PLAYLIST_PREFIX)) return null
        val rest = id.removePrefix(PLAYLIST_PREFIX)
        val idx = rest.indexOf('|')
        if (idx <= 0) return null
        val sourceId = runCatching { Uri.decode(rest.substring(0, idx)) }.getOrNull() ?: return null
        val playlistId = runCatching { Uri.decode(rest.substring(idx + 1)) }.getOrNull() ?: return null
        return sourceId to playlistId
    }

    private fun decodeTrack(track: MusicTrack): Pair<String, TrackRef>? = runCatching {
        if (!track.id.startsWith(TRACK_PREFIX)) return null
        val parts = track.id.removePrefix(TRACK_PREFIX).split("|", limit = 2)
        if (parts.size != 2) return null
        val sourceId = parts[0]
        val ref = TrackRefCodec.decode(parts[1]) ?: return null
        sourceId to ref
    }.getOrNull()

    private fun findProviderForSource(sourceId: String?): ScriptMusicProvider? {
        val instanceValue = sourceId?.let { providerInstanceId(it) } ?: return null
        return host.findProviderByInstance(instanceValue)
    }

    private fun mapQuality(quality: String?): String = when (quality?.trim()?.lowercase(Locale.ROOT).orEmpty()) {
        "lossless", "sq", "flac", "无损" -> "lossless"
        "hires", "hi-res", "hr" -> "hires"
        "exhigh", "hq", "high", "320", "极高" -> "exhigh"
        else -> "exhigh"
    }


    suspend fun search(pluginSources: List<MusicSourceConfig>, query: String): Result<List<MusicTrack>> =
        withContext(Dispatchers.IO) {
            val providers = pluginSources.mapNotNull { findProviderForSource(it.id) }
                .filter { it.status == SourceStatus.READY && it is CatalogCapability }
            if (providers.isEmpty()) return@withContext Result.success(emptyList())
            try {
                val lists = coroutineScope {
                    providers.map { p ->
                        async {
                            val cfgId = sourceIdOf(p.instanceId.value)
                            try {
                                withTimeout(18_000L) {
                                    (p as CatalogCapability).search(query, PageRequest(0, 30)).items.map { it.toMusicTrack(cfgId) }
                                }
                            } catch (t: TimeoutCancellationException) {
                                emptyList()
                            } catch (c: CancellationException) {
                                throw c
                            } catch (t: Throwable) {
                                Timber.tag("PluginMusicBridge").w("Plugin search ${p.manifest.id} failed: ${t.javaClass.simpleName}")
                                emptyList()
                            }
                        }
                    }.awaitAll()
                }
                Result.success(lists.flatten().distinctBy { it.id })
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun resolvePlayUrl(track: MusicTrack, quality: String): Result<String> = withContext(Dispatchers.IO) {
        val decoded = decodeTrack(track) ?: return@withContext Result.failure(IllegalStateException("插件歌曲标识无效"))
        val (sourceId, ref) = decoded
        try {
            var provider = findProviderForSource(sourceId)
            if (provider == null || provider.status != SourceStatus.READY) {
                host.ensureStarted()
                provider = findProviderForSource(sourceId)
            }
            val cap = provider as? PlaybackCapability ?: return@withContext Result.failure(IllegalStateException("音源插件未启用或不支持播放"))
            val uri = withTimeout(25_000L) { cap.resolve(ref, mapQuality(quality)).uri }
            if (uri.isBlank()) Result.failure(IllegalStateException("音源未返回播放地址"))
            else Result.success(uri)
        } catch (timeout: TimeoutCancellationException) {
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
            Result.failure(IllegalStateException("获取播放地址超时，请检查网络后重试"))
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Result.failure(IllegalStateException("插件播放解析失败：${humanError(t)}"))
        }
    }

    suspend fun rawLyrics(track: MusicTrack): String? = withContext(Dispatchers.IO) {
        val decoded = decodeTrack(track) ?: return@withContext null
        val (sourceId, ref) = decoded
        val provider = findProviderForSource(sourceId)
        val cap = provider as? LyricsCapability ?: return@withContext null
        try {
            val lyrics = withTimeout(15_000L) { cap.getLyrics(ref) } ?: return@withContext null
            formatLyrics(lyrics)
        } catch (timeout: TimeoutCancellationException) {
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
            null
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            null
        }
    }

    /** QRC (解密后 [start,dur](s,d,0)字) 转成 Orbis 增强 LRC (<mm:ss.xx>)，普通 LRC 与译文直接拼接（LyricParser 按同时间戳合并译文）。 */
    internal fun formatLyrics(lyrics: SourceLyrics): String {
        val word = lyrics.wordTimed?.takeIf { it.isNotBlank() }
        val base = if (word != null) qrcToEnhancedLrc(word) else lyrics.text
        val trans = lyrics.translation.orEmpty()
        return listOf(base, trans).filter { it.isNotBlank() }.joinToString("\n")
    }

    private fun qrcToEnhancedLrc(qrc: String): String {
        val lineRe = Regex("""^\[(\d+),(\d+)\](.*)$""")
        val syllRe = Regex("""\((\d+),(\d+),\d+\)""")
        val out = StringBuilder()
        qrc.lineSequence().forEach { raw ->
            val line = raw.trim()
            val lm = lineRe.find(line) ?: return@forEach
            val lineStart = lm.groupValues[1].toLongOrNull() ?: return@forEach
            val content = lm.groupValues[3]
            val tokens = syllRe.findAll(content).toList()
            if (tokens.isEmpty()) return@forEach
            val firstOffset = tokens.first().groupValues[1].toLongOrNull() ?: lineStart
            val absolute = firstOffset >= lineStart
            val sb = StringBuilder()
            sb.append('[').append(lrcTimestamp(lineStart)).append(']')
            tokens.forEachIndexed { i, m ->
                val off = m.groupValues[1].toLongOrNull() ?: lineStart
                val st = if (absolute) off else lineStart + off
                val textStart = m.range.last + 1
                val textEnd = tokens.getOrNull(i + 1)?.range?.first ?: content.length
                val piece = content.substring(textStart.coerceAtMost(content.length), textEnd.coerceAtMost(content.length))
                if (piece.isNotEmpty()) {
                    sb.append('<').append(lrcTimestamp(st)).append('>').append(piece)
                }
            }
            if (sb.length > 10) out.append(sb).append('\n')
        }
        return out.toString().ifBlank { qrc }
    }

    private fun lrcTimestamp(ms: Long): String {
        val m = (ms / 60_000L).coerceAtLeast(0L)
        val s = (ms % 60_000L) / 1000L
        val cs = (ms % 1000L) / 10L
        return String.format(Locale.ROOT, "%02d:%02d.%02d", m, s, cs)
    }

    /** 加载插件首页数据：我喜欢的歌单 + 插件 Feed 推荐歌单与推荐歌曲。 */
    suspend fun loadHomeData(pluginSources: List<MusicSourceConfig>): Pair<List<MusicPlaylist>, List<MusicTrack>> =
        withContext(Dispatchers.IO) {
            val providers = pluginSources.mapNotNull { findProviderForSource(it.id) }
                .map { it as MusicProvider }
                .filter { (it as ScriptMusicProvider).status == SourceStatus.READY }
                .take(3)
            if (providers.isEmpty()) return@withContext Pair(emptyList(), emptyList())
            val playlists = java.util.Collections.synchronizedList(mutableListOf<MusicPlaylist>())
            val tracks = java.util.Collections.synchronizedList(mutableListOf<MusicTrack>())
            coroutineScope {
                providers.flatMap { p ->
                    val cfgId = sourceIdOf(p.instanceId.value)
                    val jobs = mutableListOf<kotlinx.coroutines.Deferred<Unit>>()
                    // 1) 我喜欢的音乐歌单（已登录时）
                    if (p is LibraryCapability) {
                        jobs += async<Unit> {
                            try {
                                val liked = withTimeout(10_000L) { p.likedPlaylist() }
                                if (liked != null) {
                                    val page = withTimeout(12_000L) {
                                        (p as? PlaylistCapability)?.playlistTracks(liked.ref, PageRequest(0, 30))
                                    } ?: PageRequest(0, 1).let { SourcePage<Track>(emptyList()) }
                                    val mapped = page.items.map { it.toMusicTrack(cfgId) }
                                    if (mapped.isNotEmpty()) {
                                        playlists += MusicPlaylist(
                                            id = encodePlaylistId(cfgId, liked.ref.playlistId),
                                            title = liked.title.ifBlank { "我喜欢的音乐" },
                                            subtitle = liked.subtitle ?: liked.creatorName.ifBlank { "歌单" },
                                            coverUrl = liked.artworkUrl.takeIf { it.isNotBlank() },
                                            tracks = mapped,
                                            totalTracks = maxOf(liked.trackCount, mapped.size),
                                        )
                                        tracks += mapped
                                    }
                                }
                            } catch (error: Throwable) {
            if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error; /* 未登录或超时静默跳过 */ }
                        }
                    }
                    // 2) 插件 Feed 推荐（首页 / 发现）
                    if (p is FeedCapability && p.feedKinds.isNotEmpty()) {
                        val kind = when {
                            FeedKind.HOME in p.feedKinds -> FeedKind.HOME
                            FeedKind.DISCOVER in p.feedKinds -> FeedKind.DISCOVER
                            else -> p.feedKinds.first()
                        }
                        jobs += async<Unit> {
                            try {
                                val page = withTimeout(15_000L) { p.getFeed(kind, null, PageRequest(0, 20)) }
                                val feedPlaylists = mutableListOf<MusicPlaylist>()
                                page.sections.forEach { section ->
                                    section.items.forEach { item ->
                                        when (item) {
                                            is SourceItem.TrackItem -> tracks += item.track.toMusicTrack(cfgId)
                                            is SourceItem.PlaylistItem -> {
                                                val pl = item.playlist
                                                feedPlaylists += MusicPlaylist(
                                                    id = encodePlaylistId(cfgId, pl.ref.playlistId),
                                                    title = pl.title,
                                                    subtitle = pl.subtitle ?: pl.creatorName.ifBlank { if (pl.trackCount > 0) "${pl.trackCount} 首" else section.title },
                                                    coverUrl = pl.artworkUrl.takeIf { it.isNotBlank() },
                                                    tracks = emptyList(),
                                                    totalTracks = pl.trackCount,
                                                )
                                            }
                                            else -> Unit
                                        }
                                    }
                                }
                                playlists += feedPlaylists.take(18)
                                // 前 3 个歌单补封面与歌曲列表，首页精选歌曲区不为空
                                feedPlaylists.take(3).forEach { pl ->
                                    val decoded = decodePlaylistId(pl.id)
                                    if (decoded != null) {
                                        try {
                                            val tracksPage = withTimeout(10_000L) {
                                                (p as PlaylistCapability).playlistTracks(
                                                    PlaylistRef(p.id, decoded.second), PageRequest(0, 20)
                                                )
                                            }
                                            val mapped = tracksPage.items.map { it.toMusicTrack(cfgId) }
                                            if (mapped.isNotEmpty()) {
                                                val idx = playlists.indexOfFirst { it.id == pl.id }
                                                if (idx >= 0) playlists[idx] = pl.copy(tracks = mapped, totalTracks = maxOf(pl.totalTracks, mapped.size))
                                                tracks += mapped
                                            }
                                        } catch (error: Throwable) {
            if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error
            }
                                    }
                                }
                            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                                if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
                            } catch (c: CancellationException) {
                                throw c
                            } catch (error: Throwable) {
                                if (error is CancellationException) throw error
                            }
                        }
                    }
                    jobs
                }.awaitAll()
            }
            val distinctPlaylists = playlists.distinctBy { it.id }
            val distinctTracks = tracks.distinctBy { it.id }.ifEmpty { distinctPlaylists.flatMap { it.tracks }.distinctBy { it.id } }
            distinctPlaylists to distinctTracks
        }

    suspend fun loadPlaylistByEncodedId(encodedId: String): MusicPlaylist? = withContext(Dispatchers.IO) {
        val (sourceId, playlistId) = decodePlaylistId(encodedId) ?: return@withContext null
        val p = findProviderForSource(sourceId) ?: return@withContext null
        val cap = p as? PlaylistCapability ?: return@withContext null
        val ref = PlaylistRef(p.id, playlistId)
        val info = try { withTimeout(10_000L) { cap.playlist(ref) } } catch (error: Throwable) {
            if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error; null }
        val all = mutableListOf<Track>()
        try {
            var offset = 0
            var cursor: String? = null
            for (round in 0 until 2) {
                val page = withTimeout(15_000L) { cap.playlistTracks(ref, PageRequest(offset, 100, cursor)) }
                all += page.items
                offset += page.items.size
                cursor = page.nextCursor
                if (!page.hasMore || page.items.isEmpty()) break
            }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
        } catch (c: CancellationException) {
            throw c
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
        }
        val mapped = all.map { it.toMusicTrack(sourceId) }
        MusicPlaylist(
            id = encodedId,
            title = info?.title ?: "插件歌单",
            subtitle = info?.creatorName.orEmpty(),
            coverUrl = info?.artworkUrl?.takeIf { it.isNotBlank() } ?: mapped.firstOrNull()?.coverUrl,
            tracks = mapped,
            totalTracks = info?.trackCount ?: mapped.size,
        )
    }

    /** 用户在插件管理页查看某插件的歌单（我喜欢的 + 用户歌单）。 */
    suspend fun userPlaylists(provider: MusicProvider): List<SourcePlaylist> = withContext(Dispatchers.IO) {
        if (provider !is LibraryCapability) return@withContext emptyList()
        val out = linkedMapOf<String, SourcePlaylist>()
        try {
            withTimeout(10_000L) { provider.likedPlaylist() }?.let { out[it.ref.playlistId] = it }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
        } catch (c: CancellationException) { throw c } catch (error: Throwable) {
            if (error is CancellationException) throw error
        }
        try {
            for (coll in listOf(LibraryCollection.CREATED_PLAYLISTS, LibraryCollection.SAVED_PLAYLISTS)) {
                if (coll !in provider.collections) continue
                val page = withTimeout(12_000L) { provider.library(coll, PageRequest(0, 50)) }
                page.items.filterIsInstance<SourceItem.PlaylistItem>().forEach { out[it.playlist.ref.playlistId] = it.playlist }
            }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
        } catch (c: CancellationException) { throw c } catch (error: Throwable) {
            if (error is CancellationException) throw error
        }
        out.values.toList()
    }

    suspend fun tracksOfPlaylist(provider: MusicProvider, playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (provider !is PlaylistCapability) return@withContext emptyList()
        val sourceId = sourceIdOf(provider.instanceId.value)
        try {
            withTimeout(18_000L) { provider.playlistTracks(PlaylistRef(provider.id, playlistId), PageRequest(0, 100)).items }
                .map { it.toMusicTrack(sourceId) }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
            emptyList()
        } catch (c: CancellationException) { throw c } catch (error: Throwable) {
            if (error is CancellationException) throw error
            emptyList()
        }
    }

    private fun humanError(t: Throwable): String {
        val msg = t.message.orEmpty()
        return when {
            t is SourceException && t.code == SourceErrorCode.AUTH_REQUIRED -> "需要先在插件管理中登录账号"
            t is SourceException && t.code == SourceErrorCode.PLAYBACK_RESTRICTED -> "当前音质受版权或会员限制，可尝试切换音质"
            msg.isNotBlank() && msg.length <= 80 -> msg
            else -> "稍后重试或切换其他音源"
        }
    }
}
