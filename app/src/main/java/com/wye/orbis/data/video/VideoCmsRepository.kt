package com.wye.orbis.data.video

import android.text.Html
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class CmsCategory(val id: String, val name: String)
data class CmsPage(val items: List<VideoBrief>, val page: Int, val totalPages: Int)
data class CmsHomeData(val heroes: List<HeroItem>, val sections: List<VideoSection>)

/**
 * 苹果 CMS VOD 片源实现（参考 wye48064-arch/orb 的 VideoService）：
 * - ac=list 取分类；ac=detail&pg= 取列表；ac=detail&ids= 取详情与播放线路
 * - 播放地址按 vod_play_from / vod_play_url 的 $$$ / # / $ 拆分，m3u8 线路优先
 */
class VideoCmsRepository(okHttpClient: OkHttpClient) {
    private val client: OkHttpClient = okHttpClient.newBuilder().build()
    /** 详情页「资源来源」并发搜索专用：每轮单源最多等 10 秒，超时直接跳过不拖累其他源 */
    private val searchClient: OkHttpClient = okHttpClient.newBuilder()
        .callTimeout(SOURCE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .connectTimeout(SOURCE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(SOURCE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .build()

    suspend fun downloadSourceList(url: String): String? = VideoSourceImporter.download(client, url)

    private fun buildUrl(api: String, extra: Map<String, String>): String? {
        val trimmed = api.trim()
        val base = trimmed.toHttpUrlOrNull() ?: return null
        val builder = base.newBuilder()
        listOf("ac", "pg", "wd", "t", "ids", "pagesize", "p").forEach { builder.removeAllQueryParameters(it) }
        extra.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    private suspend fun get(url: String?, httpClient: OkHttpClient = client): String? = withContext(Dispatchers.IO) {
        if (url.isNullOrBlank()) return@withContext null
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) OrbisClone")
                .header("Accept", "application/json, text/plain, */*")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        }.getOrNull()
    }

    private fun parseObject(text: String?): JsonObject? {
        if (text.isNullOrBlank()) return null
        return runCatching { JsonParser.parseString(text) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
    }

    private fun JsonObject.str(vararg keys: String): String {
        keys.forEach { key ->
            val el = get(key) ?: return@forEach
            if (el.isJsonNull || !el.isJsonPrimitive) return@forEach
            val value = runCatching { el.asString.trim() }.getOrNull().orEmpty()
            if (value.isNotEmpty()) return value
        }
        return ""
    }

    private fun JsonObject.intOrNull(key: String): Int? {
        val el = get(key) ?: return null
        if (el.isJsonNull || !el.isJsonPrimitive) return null
        return runCatching { el.asString.trim().toIntOrNull() }.getOrNull()
    }

    private fun JsonObject.array(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun stripTags(raw: String): String {
        if (raw.isBlank()) return ""
        val noTags = raw.replace(Regex("<[^>]*>"), " ")
        val decoded = runCatching { Html.fromHtml(noTags, Html.FROM_HTML_MODE_LEGACY).toString() }.getOrDefault(noTags)
        return decoded.replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()
    }

    private fun normalizeImage(raw: String): String? {
        var url = raw.trim()
        if (url.isEmpty()) return null
        if (url.startsWith("//")) url = "https:$url"
        return url.ifBlank { null }
    }

    suspend fun fetchCategories(source: VideoSource): List<CmsCategory> {
        val url = buildUrl(source.api, mapOf("ac" to "list")) ?: return emptyList()
        val root = parseObject(get(url)) ?: return emptyList()
        val arr = root.array("class") ?: return emptyList()
        val out = mutableListOf<CmsCategory>()
        val seen = mutableSetOf<String>()
        arr.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val obj = el.asJsonObject
            val id = obj.str("type_id", "id")
            val name = obj.str("type_name", "name")
            if (id.isNotEmpty() && name.isNotEmpty() && seen.add(id)) {
                out.add(CmsCategory(id, name))
            }
        }
        return out
    }

    suspend fun fetchList(
        source: VideoSource,
        categoryId: String = "",
        page: Int = 1,
        keyword: String = "",
    ): CmsPage = fetchListInternal(source, categoryId, page, keyword, client)

    /** 片名搜索（详情页资源来源用）：独立 10 秒超时客户端，不影响首页/列表请求 */
    suspend fun search(source: VideoSource, keyword: String, page: Int = 1): CmsPage =
        fetchListInternal(source, "", page, keyword, searchClient)

    private suspend fun fetchListInternal(
        source: VideoSource,
        categoryId: String,
        page: Int,
        keyword: String,
        httpClient: OkHttpClient,
    ): CmsPage {
        val params = buildMap {
            put("ac", "detail")
            put("pg", page.coerceAtLeast(1).toString())
            if (keyword.isNotBlank()) put("wd", keyword.trim())
            if (categoryId.isNotBlank()) put("t", categoryId)
        }
        val url = buildUrl(source.api, params) ?: return CmsPage(emptyList(), page, page)
        val root = parseObject(get(url, httpClient)) ?: return CmsPage(emptyList(), page, page)
        val list = root.array("list") ?: JsonArray()
        val items = list.mapNotNull { el ->
            if (!el.isJsonObject) null else parseBrief(el.asJsonObject, source)
        }
        val total = root.intOrNull("pagecount")?.takeIf { it > 0 }
            ?: if (items.size >= 10) page + 1 else page
        return CmsPage(items = items, page = page, totalPages = total.coerceAtLeast(page))
    }

    private fun parseBrief(d: JsonObject, source: VideoSource): VideoBrief? {
        val vodId = d.str("vod_id")
        val title = d.str("vod_name")
        if (vodId.isEmpty() || title.isEmpty()) return null
        val poster = normalizeImage(d.str("vod_pic"))
        val blurb = d.str("vod_blurb")
        val overview = blurb.ifBlank { stripTags(d.str("vod_content")) }
        val year = d.str("vod_year").take(4)
        return VideoBrief(
            mediaType = MediaType.Tv,
            tmdbId = cmsSyntheticId(source.id, vodId),
            title = title,
            posterPath = poster,
            backdropPath = poster,
            year = year,
            score = d.str("vod_score").toDoubleOrNull()?.takeIf { it > 0.0 },
            overview = overview,
            genreIds = emptyList(),
            sourceId = source.id,
            sourceName = source.name,
            vodId = vodId,
            remarks = d.str("vod_remarks", "vod_note", "vod_version"),
        )
    }

    suspend fun fetchDetail(source: VideoSource, vodId: String): VideoDetail? {
        val url = buildUrl(source.api, mapOf("ac" to "detail", "ids" to vodId)) ?: return null
        val root = parseObject(get(url)) ?: return null
        val list = root.array("list") ?: return null
        val d = list.firstOrNull { it.isJsonObject }?.asJsonObject ?: return null
        val title = d.str("vod_name")
        if (title.isEmpty()) return null
        val lines = parseLines(d.str("vod_play_from"), d.str("vod_play_url"))
        val poster = normalizeImage(d.str("vod_pic"))
        val year = d.str("vod_year").take(4)
        val typeName = d.str("type_name")
        val actorNames = d.str("vod_actor")
            .split(',', '，', '/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)
        val cast = buildList {
            actorNames.forEach { add(VideoCast(name = it, character = "演员")) }
        }
        return VideoDetail(
            mediaType = MediaType.Tv,
            tmdbId = cmsSyntheticId(source.id, vodId),
            title = title,
            overview = stripTags(d.str("vod_content")).ifBlank { d.str("vod_blurb") },
            posterPath = poster,
            backdropPath = poster,
            logoPath = null,
            score = d.str("vod_score").toDoubleOrNull()?.takeIf { it > 0.0 },
            releaseDate = year.takeIf { it.isNotBlank() },
            year = year,
            runtimeMinutes = null,
            certification = null,
            genres = listOfNotNull(typeName.takeIf { it.isNotBlank() }),
            seasons = lines.mapIndexed { index, line ->
                TvSeasonSummary(
                    seasonNumber = index + 1,
                    name = line.name,
                    episodeCount = line.episodes.size,
                    airDate = null,
                )
            },
            numberOfEpisodes = lines.sumOf { it.episodes.size },
            fromSeed = false,
            imdbId = null,
            cast = cast,
            similar = emptyList(),
            sourceId = source.id,
            sourceName = source.name,
            vodId = vodId,
            playLines = lines,
        )
    }

    private fun parseLines(playFrom: String, playUrl: String): List<VideoPlayLine> {
        if (playUrl.isBlank()) return emptyList()
        val froms = playFrom.split("$$$")
        val groups = playUrl.split("$$$")
        val rawLines = mutableListOf<VideoPlayLine>()
        groups.forEachIndexed { index, group ->
            val episodes = parseEpisodes(group)
            if (episodes.isEmpty()) return@forEachIndexed
            val rawName = froms.getOrNull(index)?.trim().orEmpty()
            val name = rawName.ifBlank { "线路 ${rawLines.size + 1}" }
            rawLines.add(VideoPlayLine(name = name, episodes = episodes))
        }
        return rawLines.sortedWith(
            compareBy<VideoPlayLine> { lineWeight(it) }.thenBy { rawLines.indexOf(it) },
        )
    }

    private fun lineWeight(line: VideoPlayLine): Int {
        val first = line.episodes.firstOrNull()?.url?.lowercase().orEmpty()
        if (first.contains("m3u8")) return 0
        if (line.name.lowercase().contains("m3u8")) return 1
        return 2
    }

    private fun parseEpisodes(group: String): List<VideoPlayEpisode> {
        val out = mutableListOf<VideoPlayEpisode>()
        group.split("#").forEach { raw ->
            val item = raw.trim()
            if (item.isEmpty()) return@forEach
            val parts = item.split("$", limit = 2)
            if (parts.size >= 2) {
                val title = parts[0].trim()
                val url = parts[1].trim()
                if (url.isNotEmpty()) {
                    out.add(VideoPlayEpisode(title = title.ifBlank { "第${out.size + 1}集" }, url = url))
                }
            } else if (item.contains("http", ignoreCase = true)) {
                out.add(VideoPlayEpisode(title = "第${out.size + 1}集", url = item))
            }
        }
        return out
    }

    /** 首页：优先取片源前 5 个分类，每个分类第一页；分类为空时取最新列表 */
    suspend fun fetchHome(source: VideoSource): CmsHomeData = coroutineScope {
        val categories = runCatching { fetchCategories(source) }.getOrDefault(emptyList()).take(5)
        val results: List<Pair<CmsCategory?, CmsPage>> = if (categories.isNotEmpty()) {
            categories.map { category ->
                async { category to runCatching { fetchList(source, categoryId = category.id, page = 1) }.getOrDefault(CmsPage(emptyList(), 1, 1)) }
            }.awaitAll()
        } else {
            listOf(null to runCatching { fetchList(source, page = 1) }.getOrDefault(CmsPage(emptyList(), 1, 1)))
        }
        val sections = mutableListOf<VideoSection>()
        results.forEachIndexed { index, (category, page) ->
            if (page.items.isNotEmpty()) {
                sections.add(
                    VideoSection(
                        category = VideoCategory.entries[index % VideoCategory.entries.size],
                        items = page.items,
                        displayTitle = category?.name ?: "最新影视",
                        sourceId = source.id,
                        categoryId = category?.id.orEmpty(),
                    ),
                )
            }
        }
        val heroes = sections.asSequence()
            .flatMap { it.items.asSequence() }
            .distinctBy { it.tmdbId }
            .filter { !it.posterPath.isNullOrBlank() }
            .take(5)
            .map { HeroItem(brief = it) }
            .toList()
        CmsHomeData(heroes = heroes, sections = sections)
    }
}
