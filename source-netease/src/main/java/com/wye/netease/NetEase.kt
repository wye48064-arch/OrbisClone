package com.wye.netease

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Public catalogue and parsers for the separate account process. */
object NetEase {
    const val ID = "builtin-netease"
    const val SITE = "https://music.163.com"
    data class Track(val id: Long, val title: String, val artist: String, val album: String,
                     val image: String?, val duration: Long)
    data class Playlist(val id: Long, val title: String, val image: String?, val count: Int,
                        val tracks: List<Track> = emptyList())
    data class Library(val name: String, val playlists: List<Playlist>)

    private val http by lazy {
        OkHttpClient.Builder().followSslRedirects(false).callTimeout(9, TimeUnit.SECONDS).build()
    }

    private fun api(path: String, vararg params: Pair<String, Any>): JsonObject {
        val url = "$SITE/api/$path".toHttpUrl().newBuilder()
        params.forEach { (key, value) -> url.addQueryParameter(key, value.toString()) }
        val request = Request.Builder().url(url.build()).header("Referer", "$SITE/").build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("网易云暂时无法访问")
            val result = JsonParser.parseReader(requireNotNull(response.body).charStream()).asJsonObject
            if (result["code"]?.asInt != 200) throw IOException("网易云暂时无法提供此内容")
            result
        }
    }

    private fun JsonObject.value(key: String) = get(key)?.takeIf { it.isJsonPrimitive }?.asString
    private fun JsonObject.number(key: String) = value(key)?.toLongOrNull()?.takeIf { it > 0 }
    private fun JsonObject.items(key: String) = get(key)?.takeIf { it.isJsonArray }?.asJsonArray
        ?.mapNotNull { it.takeIf { it.isJsonObject }?.asJsonObject }.orEmpty()
    private fun image(raw: String?) = raw?.replaceFirst("http://", "https://")
        ?.takeIf { it.matches(Regex("""https://[a-zA-Z0-9.-]+\.music\.126\.net/[^\s]+""")) }

    fun tracks(root: JsonObject, key: String) = root.items(key).mapNotNull { song ->
        val album = (song["al"] ?: song["album"])?.takeIf { it.isJsonObject }?.asJsonObject
        val artists = song.items("ar").ifEmpty { song.items("artists") }
        Track(song.number("id") ?: return@mapNotNull null, song.value("name") ?: return@mapNotNull null,
            artists.mapNotNull { it.value("name") }.joinToString(" / "), album?.value("name").orEmpty(),
            image(album?.value("picUrl")), song.number("dt") ?: song.number("duration") ?: 0)
    }.distinctBy { it.id }

    private fun playlist(row: JsonObject): Playlist? {
        val id = row.number("id") ?: return null
        return Playlist(id, row.value("name")?.take(180) ?: return null,
            image(row.value("coverImgUrl")), row.number("trackCount")?.toInt() ?: 0)
    }

    fun library(json: String): Library {
        val root = JsonParser.parseString(json).asJsonObject
        val nickname = requireNotNull(root.value("nickname")?.trim()?.takeIf { it.isNotEmpty() })
        require(root["playlists"]?.isJsonArray == true)
        return Library(nickname.take(72), root.items("playlists").mapNotNull(::playlist).distinctBy { it.id })
    }

    fun snapshot(library: Library): ByteArray = JsonObject().apply {
        addProperty("nickname", library.name)
        add("playlists", JsonArray().apply {
            library.playlists.forEach { item ->
                add(JsonObject().apply {
                    addProperty("name", item.title)
                    addProperty("id", item.id)
                    addProperty("coverImgUrl", item.image)
                    addProperty("trackCount", item.count)
                })
            }
        })
    }.toString().encodeToByteArray()

    fun search(term: String) = tracks(api("cloudsearch/pc", "s" to term, "type" to 1, "limit" to 40,
        "offset" to 0).getAsJsonObject("result"), "songs")

    fun recommendations() = api("playlist/list", "cat" to "全部", "order" to "hot", "limit" to 14,
        "offset" to 0).items("playlists").mapNotNull(::playlist)

    fun detail(id: Long): Playlist {
        val result = api("v6/playlist/detail", "id" to id, "n" to 5000, "s" to 0).getAsJsonObject("playlist")
        return requireNotNull(playlist(result)).copy(tracks = tracks(result, "tracks"))
    }

    fun lyrics(id: Long) = api("song/lyric", "id" to id, "lv" to 1, "tv" to 1)
        .getAsJsonObject("lrc")?.value("lyric").orEmpty()

    class SourceError(message: String) : IOException(message)

    private fun response(json: String, id: Long): JsonObject {
        val result = JsonParser.parseString(json).asJsonObject
        when (result.value("error")) {
            "denied" -> throw SourceError("请在媒体库重新登录网易云音乐，确认账号有访问权限")
            "unavailable" -> throw SourceError("网易云暂未提供此内容")
            null -> Unit
            else -> throw SourceError("无法连接网易云音乐，请稍后重试")
        }
        if (result.number("id") != id) throw SourceError("网易云返回的内容与请求不一致")
        return result
    }

    fun sessionPlaylist(json: String, id: Long): Playlist {
        val row = response(json, id)
        val header = playlist(row) ?: throw SourceError("歌单暂时无法访问，请在媒体库重新同步")
        val songs = tracks(row, "tracks")
        if (header.count > 0 && songs.isEmpty()) throw SourceError("账号暂时无法查看该歌单，请重新登录后同步")
        return header.copy(tracks = songs)
    }

    fun sessionPlayback(json: String, id: Long): String {
        val row = response(json, id)
        if (row.value("trial") == "true") throw SourceError("该账号仅可试听，请在网易云音乐中查看权益")
        val raw = row.value("url")
        if (row.number("code") != 200L || raw.isNullOrBlank()) {
            throw SourceError("网易云未提供播放授权，请在媒体库确认登录和歌曲权限")
        }
        val url = raw.replaceFirst("http://", "https://").toHttpUrlOrNull()
        if (url == null || !url.isHttps || url.username.isNotEmpty() || url.password.isNotEmpty() ||
            listOf(".music.126.net", ".music.163.com", ".music.127.net", ".music.126.com").none { url.host.endsWith(it) }) {
            throw SourceError("网易云返回的播放地址不可用")
        }
        return url.toString()
    }
}
