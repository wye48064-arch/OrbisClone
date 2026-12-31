package com.wye.orbis.data.audio

import android.content.Context
import com.wye.netease.NetEase
import com.wye.netease.NetEaseActivity
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID

/**
 * 音源描述文件解析与校验：
 * 导入内容必须是 JSON 对象，包含 name / version / baseUrl / endpoints。
 * endpoints 需要声明 search(搜索) / playlists(歌单) / playUrl(播放地址) / lyrics(歌词) 四个接口。
 */
object MusicSourceParser {
    fun parse(json: String): Result<MusicSourceConfig> = runCatching {
        val trimmed = json.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) throw IllegalArgumentException("音源文件内容为空")
        if (trimmed.length > 256 * 1024) throw IllegalArgumentException("音源文件过大（上限 256KB）")
        val root = runCatching { JsonParser.parseString(trimmed) }
            .getOrElse { throw IllegalArgumentException("不是合法的 JSON：${it.message ?: "解析失败"}") }
        if (!root.isJsonObject) throw IllegalArgumentException("音源 JSON 顶层必须是对象")
        val obj = root.asJsonObject
        val name = obj.reqString("name", "名称")
        val version = obj.reqString("version", "版本号")
        val baseUrl = obj.reqString("baseUrl", "基础地址").trimEnd('/')
        if (!baseUrl.startsWith("http://") && !baseUrl.startsWith("https://")) {
            throw IllegalArgumentException("baseUrl 必须以 http:// 或 https:// 开头")
        }
        if (baseUrl.toHttpUrlOrNull() == null) throw IllegalArgumentException("baseUrl 不是有效的 URL")
        val endpointsEl = obj.get("endpoints")
        if (endpointsEl == null || !endpointsEl.isJsonObject) {
            throw IllegalArgumentException("缺少 endpoints 对象")
        }
        val ep = endpointsEl.asJsonObject
        val search = ep.optEndpoint("search")
            ?: throw IllegalArgumentException("endpoints.search（搜索接口）不能为空")
        val playlists = ep.optEndpoint("playlists")
            ?: throw IllegalArgumentException("endpoints.playlists（歌单接口）不能为空")
        val playUrl = ep.optEndpoint("playUrl")
            ?: throw IllegalArgumentException("endpoints.playUrl（播放地址接口）不能为空")
        val lyrics = ep.optEndpoint("lyrics")
            ?: throw IllegalArgumentException("endpoints.lyrics（歌词接口）不能为空")
        val id = UUID.nameUUIDFromBytes("$name|$baseUrl".toByteArray()).toString()
        MusicSourceConfig(
            id = id,
            name = name,
            qrLogin = SourceQrEndpoints.parse(ep, baseUrl),
            oauth = obj.getAsJsonObject("oauth")?.let {
                MusicOAuth(it.reqString("clientId", "客户端 ID"), it.reqString("authorize", "授权地址"),
                    it.reqString("token", "令牌地址")).also { auth -> auth.validate(baseUrl) }
            },
            version = version,
            baseUrl = baseUrl,
            endpoints = SourceEndpoints(search = search, playlists = playlists, playUrl = playUrl, lyrics = lyrics),
            enabled = true,
            importedAt = System.currentTimeMillis(),
        )
    }

    private fun JsonObject.reqString(key: String, label: String): String {
        val el = get(key)
        if (el == null || !el.isJsonPrimitive) {
            throw IllegalArgumentException("缺少 $key（$label）")
        }
        val v = el.asString.trim()
        if (v.isEmpty()) throw IllegalArgumentException("$key（$label）不能为空")
        return v
    }

    private fun JsonObject.optEndpoint(key: String): String? {
        val el = get(key) ?: return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isString) return null
        return el.asString.trim().ifEmpty { null }
    }
}

internal fun installedSources(saved: List<MusicSourceConfig>, removed: Boolean): List<MusicSourceConfig> {
    val imported = saved.filterNot { it.id == NetEase.ID }
    if (removed) return imported
    val builtin = MusicSourceConfig(NetEase.ID, "网易云音乐", "1.0", NetEase.SITE, SourceEndpoints(),
        enabled = saved.find { it.id == NetEase.ID }?.enabled ?: true)
    return listOf(builtin) + imported
}

internal fun NetEase.Track.asTrack() = MusicTrack("${NetEase.ID}:$id", title, artist, album, image,
    duration, NetEase.ID, quality = "标准")
internal fun NetEase.Playlist.asPlaylist() = MusicPlaylist("${NetEase.ID}:$id", title, "$count 首",
    image, tracks.map { it.asTrack() }, totalTracks = count)

private val Context.musicSourceDataStore by preferencesDataStore(name = "orbis_music_sources")

/** 保存导入源和用户对预装插件的选择。显式移除后只有手动安装才恢复。 */
class MusicSourceStore(private val context: Context) {
    private val gson = Gson()
    private val dataStore = context.applicationContext.musicSourceDataStore
    internal val cloud = CloudSession(context.applicationContext)
    private val listType = TypeToken.getParameterized(List::class.java, MusicSourceConfig::class.java).type
    private val key = stringPreferencesKey("sources_json")

    private val choice = stringPreferencesKey("selected_source")
    val selected = dataStore.data.map { it[choice] ?: "" }
    suspend fun select(id: String) { dataStore.edit { it[choice] = id } }

    private val removed = booleanPreferencesKey("netease_removed")
    private val revision = stringPreferencesKey("library_revision")
    private fun installed(prefs: Preferences): List<MusicSourceConfig> {
        val saved = prefs[key]?.let { raw ->
            runCatching { gson.fromJson<List<MusicSourceConfig>>(raw, listType) }.getOrNull()
        }.orEmpty()
        return installedSources(saved, prefs[removed] == true)
    }

    val sources: Flow<List<MusicSourceConfig>> = dataStore.data.map(::installed).distinctUntilChanged()
    val personal = dataStore.data.map { prefs ->
        if (installed(prefs).none { it.id == NetEase.ID && it.enabled }) null else prefs[revision] ?: ""
    }.distinctUntilChanged().map { if (it == null) null else NetEaseActivity.read(context) }
        .flowOn(kotlinx.coroutines.Dispatchers.IO)

    suspend fun refreshPersonal() { dataStore.edit { it[revision] = UUID.randomUUID().toString() } }
    suspend fun installNetEase() {
        dataStore.edit { prefs ->
            prefs.remove(removed)
            prefs[choice] = NetEase.ID
        }
    }

    suspend fun snapshot(): List<MusicSourceConfig> = sources.first()

    /** @return true 表示覆盖更新了同 id 的已存在音源 */
    suspend fun upsert(config: MusicSourceConfig): Boolean {
        var replaced = false
        dataStore.edit { prefs ->
            val current = installed(prefs)
            val exists = current.any { it.id == config.id }
            replaced = exists
            val updated = (current.filterNot { it.id == config.id } + config)
            prefs[key] = gson.toJson(updated)
        }
        return replaced
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        dataStore.edit { prefs ->
            if (!enabled && prefs[choice] == id) prefs.remove(choice)
            val current = installed(prefs)
            val updated = current.map { if (it.id == id) it.copy(enabled = enabled) else it }
            prefs[key] = gson.toJson(updated)
        }
    }

    suspend fun delete(id: String) {
        dataStore.edit { prefs ->
            if (prefs[choice] == id) prefs.remove(choice)
            if (id == NetEase.ID) prefs[removed] = true
            val current = installed(prefs)
            prefs[key] = gson.toJson(current.filterNot { it.id == id })
        }
    }
}

/**
 * 通用 HTTP 音源接口实现：按用户导入的 endpoints 发请求并做宽松字段解析。
 * 仅使用接口返回的数据，不硬编码任何平台内容、cookie 或请求头。
 */
class MusicSourceApi(
    val config: MusicSourceConfig,
    private val client: OkHttpClient,
    private val gson: Gson = Gson(),
    private val account: MusicAccount? = null,
) {
    private fun fill(template: String, vars: Map<String, String>): String {
        var out = template
        vars.forEach { (k, v) -> out = out.replace("{$k}", enc(v)) }
        return out
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private fun absolute(url: String): String {
        return if (url.startsWith("http://") || url.startsWith("https://")) url
        else config.baseUrl.trimEnd('/') + "/" + url.trimStart('/')
    }

    private fun appendQuery(url: String, key: String, value: String): String {
        val sep = if (url.contains('?')) "&" else "?"
        return url + sep + key + "=" + enc(value)
    }

    private fun get(url: String): String {
        val request = Request.Builder().url(url).get().build()
        (account?.authorizedCall(config, request) ?: client.newCall(request)).execute().use { resp ->
            if (resp.code == 401) account?.unauthorized(resp.request)
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} ${resp.message}")
            return resp.body?.string().orEmpty()
        }
    }

    private fun fixUrl(raw: String?): String? {
        val v = raw?.trim().orEmpty()
        if (v.isEmpty()) return null
        return when {
            v.startsWith("http://") || v.startsWith("https://") -> v
            v.startsWith("//") -> "https:$v"
            v.startsWith("/") -> config.baseUrl.trimEnd('/') + v
            else -> config.baseUrl.trimEnd('/') + "/" + v
        }
    }

    fun search(keyword: String): Result<List<MusicTrack>> = runCatching {
        if (config.id == NetEase.ID) return@runCatching NetEase.search(keyword).map { it.asTrack() }
        var url = fill(config.endpoints.search, mapOf("query" to keyword, "keyword" to keyword, "q" to keyword))
        val hasPlaceholder = listOf("{query}", "{keyword}", "{q}").any { config.endpoints.search.contains(it) }
        if (!hasPlaceholder) url = appendQuery(url, "q", keyword)
        val text = get(absolute(url))
        val root = JsonParser.parseString(text)
        val arr = extractArray(root, "songs", "data", "list", "results", "items", "tracks") ?: JsonArray()
        arr.mapNotNull { el -> el.takeIf { it.isJsonObject }?.asJsonObject?.let { parseTrack(it) } }
    }

    fun playlists(): Result<List<MusicPlaylist>> = runCatching {
        if (config.id == NetEase.ID) return@runCatching NetEase.recommendations().map { it.asPlaylist() }
        val url = absolute(fill(config.endpoints.playlists, emptyMap()))
        val text = get(url)
        val root = JsonParser.parseString(text)
        val arr = extractArray(root, "playlists", "data", "list", "results", "items") ?: JsonArray()
        arr.mapIndexedNotNull { index, el ->
            val obj = el.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapIndexedNotNull null
            val title = obj.str("title", "name") ?: return@mapIndexedNotNull null
            val id = obj.str("id", "playlistId") ?: "${config.id}-pl-$index"
            val nested = extractArray(obj, "tracks", "songs", "items") ?: JsonArray()
            val tracks = nested.mapNotNull { t -> t.takeIf { it.isJsonObject }?.asJsonObject?.let { parseTrack(it) } }
            MusicPlaylist(
                id = "${config.id}:$id",
                title = title,
                subtitle = obj.str("subtitle", "description", "creator", "author").orEmpty(),
                coverUrl = fixUrl(obj.str("cover", "coverUrl", "picUrl", "pic", "artwork")),
                tracks = tracks,
                isPlaceholder = false,
                rating = obj.str("rating", "score")?.toFloatOrNull() ?: 0f,
                description = obj.str("description", "desc").orEmpty(),
            )
        }
    }

    fun playUrl(track: MusicTrack, quality: String = track.quality): Result<String> = runCatching {
        require(config.id != NetEase.ID) { "网易云播放需要会话" }
        var url = fill(
            config.endpoints.playUrl,
            mapOf("id" to track.id.removePrefix("${config.id}:"), "quality" to quality, "q" to quality),
        )
        if (!config.endpoints.playUrl.contains("{id}")) url = appendQuery(url, "id", track.id.removePrefix("${config.id}:"))
        if (!config.endpoints.playUrl.contains("{quality}")) url = appendQuery(url, "quality", quality)
        val text = get(absolute(url))
        val trimmed = text.trim()
        val resolved = if (trimmed.startsWith("{")) {
            val obj = JsonParser.parseString(trimmed).asJsonObject
            obj.str("url", "playUrl", "src") ?: obj.get("data")?.let { data ->
                when {
                    data.isJsonPrimitive -> data.asString
                    data.isJsonObject -> data.asJsonObject.str("url", "playUrl", "src")
                    else -> null
                }
            }
        } else if (trimmed.startsWith("\"")) {
            runCatching { JsonParser.parseString(trimmed).asString }.getOrNull()
        } else trimmed
        if (resolved.isNullOrBlank()) throw IOException("音源未返回有效播放地址")
        fixUrl(resolved) ?: throw IOException("播放地址格式无效")
    }

    fun lyrics(track: MusicTrack): Result<String> = runCatching {
        if (config.id == NetEase.ID) return@runCatching NetEase.lyrics(track.id.substringAfter(':').toLong())
        var url = fill(config.endpoints.lyrics, mapOf("id" to track.id.removePrefix("${config.id}:"), "duration" to (track.durationMs / 1000).toString()))
        if (!config.endpoints.lyrics.contains("{id}")) url = appendQuery(url, "id", track.id.removePrefix("${config.id}:"))
        val text = get(absolute(url)).trim()
        if (text.isEmpty()) throw IOException("音源未返回歌词")
        val out = if (text.startsWith("{") || text.startsWith("\"")) {
            runCatching {
                val el = JsonParser.parseString(text)
                if (el.isJsonPrimitive) el.asString
                else {
                    val obj = el.asJsonObject
                    obj.str("lyrics", "lyric", "lrc", "ttml", "text") ?: obj.get("data")?.let { data ->
                        when {
                            data.isJsonPrimitive -> data.asString
                            data.isJsonObject -> data.asJsonObject.str("lyrics", "lyric", "lrc", "ttml")
                            else -> null
                        }
                    }
                }
            }.getOrNull() ?: text
        } else text
        if (out.isBlank()) throw IOException("音源返回的歌词为空")
        out
    }

    private fun extractArray(root: JsonElement, vararg keys: String): JsonArray? {
        if (root.isJsonArray) return root.asJsonArray
        if (!root.isJsonObject) return null
        val obj = root.asJsonObject
        keys.forEach { key ->
            val el = obj.get(key) ?: return@forEach
            if (el.isJsonArray) return el.asJsonArray
            if (el.isJsonObject) {
                keys.forEach inner@{ inner ->
                    val nested = el.asJsonObject.get(inner) ?: return@inner
                    if (nested.isJsonArray) return nested.asJsonArray
                }
            }
        }
        return null
    }

    private fun parseTrack(obj: JsonObject): MusicTrack? {
        val title = obj.str("title", "name", "songName", "trackName") ?: return null
        val rawId = obj.str("id", "mid", "rid", "songId", "url") ?: "$title-${obj.str("artist", "singer") ?: ""}"
        val artist = extractName(obj.get("artist") ?: obj.get("singer") ?: obj.get("author") ?: obj.get("artists"))
            ?: obj.str("artistName", "singerName").orEmpty()
        val album = extractName(obj.get("album")) ?: obj.str("albumName").orEmpty()
        val durationRaw = obj.get("durationMs")?.takeIf { it.isJsonPrimitive }?.asString
            ?: obj.get("duration")?.takeIf { it.isJsonPrimitive }?.asString
            ?: obj.get("dt")?.takeIf { it.isJsonPrimitive }?.asString
            ?: "0"
        val durationNum = durationRaw.toDoubleOrNull() ?: 0.0
        val durationMs = when {
            obj.has("durationMs") -> durationNum.toLong()
            durationNum > 10_000 -> durationNum.toLong()
            else -> (durationNum * 1000).toLong()
        }
        return MusicTrack(
            id = "${config.id}:$rawId",
            title = title,
            artist = artist.ifBlank { "未知歌手" },
            album = album,
            coverUrl = fixUrl(obj.str("cover", "coverUrl", "picUrl", "pic", "artwork", "albumPic")),
            durationMs = durationMs.coerceAtLeast(0L),
            sourceId = config.id,
            quality = obj.str("quality", "br")?.let { q -> if (q.lowercase().contains("sq") || q == "999") "SQ" else if (q.lowercase().contains("hq") || q == "320") "HQ" else q.uppercase().take(4) } ?: "",
            rating = obj.str("rating", "score")?.toFloatOrNull() ?: 0f,
            isPlaceholder = false,
        )
    }

    private fun extractName(el: JsonElement?): String? {
        if (el == null || el.isJsonNull) return null
        return when {
            el.isJsonPrimitive -> el.asString
            el.isJsonObject -> el.asJsonObject.str("name", "title", "artistName")
            el.isJsonArray -> el.asJsonArray.mapNotNull { item ->
                when {
                    item.isJsonPrimitive -> item.asString
                    item.isJsonObject -> item.asJsonObject.str("name", "title")
                    else -> null
                }
            }.joinToString(" / ").ifBlank { null }
            else -> null
        }
    }

    private fun JsonObject.str(vararg keys: String): String? {
        keys.forEach { k ->
            val el = get(k) ?: return@forEach
            if (el.isJsonPrimitive) {
                val s = el.asString.trim()
                if (s.isNotEmpty()) return s
            }
        }
        return null
    }
}
