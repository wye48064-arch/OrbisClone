package com.wye.orbis.data.video

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * 第三方片源条目补全后的元数据（可落盘缓存）。
 * 只承载 TMDB / Bangumi / TVmaze 能补到的事实字段，不包含片源线路、集数、播放地址。
 */
data class VideoMetadata(
    val tmdbId: Int? = null,
    val tmdbMediaType: String? = null,
    val title: String? = null,
    val backdropPath: String? = null,
    val posterPath: String? = null,
    val logoPath: String? = null,
    val overview: String? = null,
    val year: String? = null,
    val score: Double? = null,
    val cast: List<VideoCast> = emptyList(),
    val similar: List<VideoBrief> = emptyList(),
    val tmdbSeasonNumbers: List<Int> = emptyList(),
    val stills: Map<Int, Map<Int, String>> = emptyMap(),
)

/**
 * 影库元数据补全层：
 * - TMDB：横版背景、clearlogo、类型/简介/年份、演职人员与头像、对应季/集剧照、相似作品；
 * - Bangumi / TVmaze：只做竖版海报兜底（源站有海报就绝不被覆盖）；
 * - 结果按「清洗后的片名 + 年份」同时做内存缓存与磁盘缓存（filesDir/video_meta_cache）；
 * - 只填缺失字段，不覆盖片源自己的线路、集数、播放地址、已有简介/海报。
 */
class VideoMetadataEnricher(
    context: Context,
    private val repository: VideoRepository,
    private val okHttpClient: OkHttpClient,
) {
    private val appContext = context.applicationContext
    private val gson = Gson()
    private val cacheDir = File(appContext.filesDir, "video_meta_cache").apply { runCatching { mkdirs() } }
    private val memory = ConcurrentHashMap<String, VideoMetadata>()
    private val mutex = Mutex()
    private val requests = Semaphore(3)
    private val inflight = mutableMapOf<String, CompletableDeferred<VideoMetadata>>()
    private val seasonStillCache = ConcurrentHashMap<String, Map<Int, String>>()
    private val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun enrich(
        title: String,
        year: String?,
        posterUrl: String?,
        mediaTypeHint: MediaType? = null,
    ): VideoMetadata {
        val key = cacheKey(title, year)
        if (key == "||") return VideoMetadata()
        memory[key]?.let { return it }
        var creator = false
        val deferred = mutex.withLock {
            memory[key]?.let { return@withLock CompletableDeferred(it) }
            inflight[key] ?: CompletableDeferred<VideoMetadata>().also { d ->
                inflight[key] = d
                creator = true
            }
        }
        if (creator) {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    loadFromDisk(key) ?: requests.withPermit {
                        fetchRemote(title, year, posterUrl, mediaTypeHint).also { saveToDisk(key, it) }
                    }
                }
                memory[key] = loaded
                deferred.complete(loaded)
            } catch (t: Throwable) {
                Log.w(TAG, "enrich failed for $title: ${t.message}")
                val empty = VideoMetadata()
                deferred.complete(empty)
            } finally {
                withContext(NonCancellable) { mutex.withLock { inflight.remove(key) } }
            }
        }
        return deferred.await()
    }

    /** 读取缓存过的元数据（不发起网络）；供详情页剧集/演职补全即时使用 */
    fun peek(title: String, year: String?): VideoMetadata? = memory[cacheKey(title, year)]

    /**
     * 取某季各集剧照路径（TMDB still_path），带内存缓存；没有 TMDB 匹配或没有剧集时返回空 Map。
     * 第三方源每条线路的集号从 1 开始；若 TMDB 有同季号则优先使用同季号，否则退回第 1 季。
     */
    suspend fun stillsForSeason(meta: VideoMetadata, requestedSeason: Int): Map<Int, String> {
        val tmdbId = meta.tmdbId ?: return emptyMap()
        if (meta.tmdbMediaType != MediaType.Tv.key) return emptyMap()
        val season = requestedSeason.takeIf { meta.tmdbSeasonNumbers.contains(it) }
            ?: meta.tmdbSeasonNumbers.firstOrNull()
            ?: 1
        val cacheKey = "$tmdbId:$season"
        seasonStillCache[cacheKey]?.let { return it }
        val episodes = runCatching { repository.fetchSeason(tmdbId, season) }.getOrDefault(emptyList())
        val stills = episodes.mapNotNull { ep ->
            ep.stillPath?.takeIf { it.isNotBlank() }?.let { ep.episodeNumber to it }
        }.toMap()
        seasonStillCache[cacheKey] = stills
        return stills
    }

    
    private suspend fun fetchRemote(
        title: String,
        year: String?,
        posterUrl: String?,
        mediaTypeHint: MediaType?,
    ): VideoMetadata {
        var backdrop: String? = null
        var poster: String? = null
        var logo: String? = null
        var overview: String? = null
        var matchedYear: String? = null
        var score: Double? = null
        var cast: List<VideoCast> = emptyList()
        var similar: List<VideoBrief> = emptyList()
        var seasonNumbers: List<Int> = emptyList()
        var tmdbId: Int? = null
        var tmdbType: String? = null
        var matchedTitle: String? = null

        val query = cleanTitle(title)
        val results = runCatching { repository.search(query) }.getOrDefault(emptyList())
        val best = pickBestMatch(results, title, year, mediaTypeHint)
        if (best != null) {
            tmdbId = best.tmdbId
            tmdbType = best.mediaType.key
            runCatching { repository.fetchDetail(best.mediaType, best.tmdbId) }.getOrNull()?.let { detail ->
                if (!detail.fromSeed) {
                    backdrop = detail.backdropPath?.takeIf { it.isNotBlank() }
                    poster = detail.posterPath?.takeIf { it.isNotBlank() }
                    logo = detail.logoPath?.takeIf { it.isNotBlank() }
                    overview = detail.overview.takeIf { it.isNotBlank() }
                    matchedYear = detail.year.takeIf { it.isNotBlank() } ?: best.year
                    matchedTitle = detail.title.takeIf { it.isNotBlank() } ?: best.title
                    score = detail.score
                    cast = detail.cast
                    similar = detail.similar
                    seasonNumbers = detail.seasons.map { it.seasonNumber }.filter { it >= 0 }
                }
            }
        }

        // 仅当源站没有海报时才向 Bangumi / TVmaze 找竖版海报兜底
        if (posterUrl.isNullOrBlank() && poster == null) {
            poster = fetchBangumiPoster(query) ?: fetchTvmazePoster(query)
        }

        return VideoMetadata(
            tmdbId = tmdbId,
            tmdbMediaType = tmdbType,
            title = matchedTitle,
            backdropPath = backdrop,
            posterPath = poster,
            logoPath = logo,
            overview = overview,
            year = matchedYear,
            score = score,
            cast = cast,
            similar = similar,
            tmdbSeasonNumbers = seasonNumbers,
            stills = emptyMap(),
        )
    }

    private fun pickBestMatch(
        results: List<VideoBrief>,
        rawTitle: String,
        year: String?,
        mediaTypeHint: MediaType?,
    ): VideoBrief? {
        if (results.isEmpty()) return null
        val q = normalizeTitle(cleanTitle(rawTitle))
        if (q.isBlank()) return null
        var best: VideoBrief? = null
        var bestScore = 0.0
        results.forEach { b ->
            val cand = normalizeTitle(b.title)
            val sim = similarity(q, cand)
            val related = sim >= 0.62 || (cand.length >= 2 && q.contains(cand)) || (q.length >= 2 && cand.contains(q))
            if (!related) return@forEach
            var s = sim * 6f
            val y = year?.filter { it.isDigit() }?.take(4)
            if (!y.isNullOrBlank() && b.year == y) s += 4.0
            else if (!y.isNullOrBlank() && b.year.toIntOrNull() != null && kotlin.math.abs(b.year.toInt() - y.toInt()) <= 1) s += 1.5
            if (mediaTypeHint != null && b.mediaType == mediaTypeHint) s += 0.4
            if (s > bestScore) {
                bestScore = s
                best = b
            }
        }
        return best?.takeIf { bestScore >= 3.8 }
    }

    private fun fetchBangumiPoster(title: String): String? {
        return runCatching {
            val body = JSONObject().apply {
                put("keyword", title)
                put("limit", 5)
            }.toString().toRequestBody(jsonMediaType)
            val request = Request.Builder()
                .url("https://api.bgm.tv/v0/search/subjects")
                .header("User-Agent", "OrbisClone/1.0 (https://github.com/wye48064-arch/OrbisClone)")
                .header("Accept", "application/json")
                .post(body)
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val json = JSONObject(resp.body?.string().orEmpty())
                val data = json.optJSONArray("data") ?: return@use null
                for (i in 0 until data.length()) {
                    val item = data.optJSONObject(i) ?: continue
                    val images = item.optJSONObject("images")
                    val url = images?.optString("large")?.takeIf { it.startsWith("http") }
                        ?: images?.optString("common")?.takeIf { it.startsWith("http") }
                        ?: images?.optString("medium")?.takeIf { it.startsWith("http") }
                    if (!url.isNullOrBlank()) return@use url
                }
                null
            }
        }.getOrNull()
    }

    private fun fetchTvmazePoster(title: String): String? {
        return runCatching {
            val encoded = URLEncoder.encode(title, "UTF-8")
            val request = Request.Builder()
                .url("https://api.tvmaze.com/search/shows?q=$encoded")
                .header("Accept", "application/json")
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val arr = JSONArray(resp.body?.string().orEmpty())
                for (i in 0 until arr.length()) {
                    val show = arr.optJSONObject(i)?.optJSONObject("show") ?: continue
                    val image = show.optJSONObject("image")
                    val url = image?.optString("original")?.takeIf { it.startsWith("http") }
                        ?: image?.optString("medium")?.takeIf { it.startsWith("http") }
                    if (!url.isNullOrBlank()) return@use url
                }
                null
            }
        }.getOrNull()
    }

    private fun cacheKey(title: String, year: String?): String {
        val t = normalizeTitle(cleanTitle(title))
        val y = year.orEmpty().filter { it.isDigit() }.take(4)
        return "$t|$y|"
    }

    private fun diskFile(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
        return File(cacheDir, "$hex.json")
    }

    private fun loadFromDisk(key: String): VideoMetadata? = runCatching {
        val f = diskFile(key)
        if (!f.exists()) return@runCatching null
        gson.fromJson(f.readText(Charsets.UTF_8), VideoMetadata::class.java)
    }.getOrNull()

    private fun saveToDisk(key: String, meta: VideoMetadata) {
        runCatching {
            workerScope.launch { runCatching { diskFile(key).writeText(gson.toJson(meta), Charsets.UTF_8) } }
        }
    }

    companion object {
        private const val TAG = "VideoMeta"

        fun cleanTitle(raw: String): String {
            var s = raw.trim()
            s = s.replace(Regex("(?i)\\s*[\\(\\[（【]\\s*(19|20)\\d{2}\\s*[\\)\\]）】]\\s*$"), "")
            s = s.replace(Regex("(?i)\\s*[\\(\\[（【]\\s*(全\\s*\\d+\\s*集|第\\s*\\d+\\s*季|season\\s*\\d+)\\s*[\\)\\]）】]\\s*$"), "")
            s = s.replace(Regex("(?i)\\s+(19|20)\\d{2}\\s*$"), "")
            s = s.replace(Regex("(?i)\\s*(第[一二三四五六七八九十\\d]+季|season\\s*\\d+|全\\s*\\d+\\s*集)\\s*$"), "")
            s = s.replace(Regex("(?i)[\\s·:：\\-—_]+(HD|BD|TC|TS|国语|粤语|中字|双语|高清|超清|蓝光|完结)\\s*$"), "")
            return s.trim().ifBlank { raw.trim() }
        }

        fun normalizeTitle(raw: String): String =
            raw.lowercase().replace(Regex("[\\s\\p{P}\\p{S}]+"), "").trim()

        fun similarity(a: String, b: String): Double {
            if (a.isEmpty() || b.isEmpty()) return 0.0
            if (a == b) return 1.0
            if (a.length < 2 || b.length < 2) return if (a.contains(b) || b.contains(a)) 0.8 else 0.0
            val ba = a.windowed(2).toSet()
            val bb = b.windowed(2).toSet()
            val inter = ba.intersect(bb).size
            if (inter == 0) return 0.0
            return 2.0 * inter / (ba.size + bb.size)
        }

        /** 把本地演职表和 TMDB cast 对位：按姓名匹配头像与角色；TMDB 有完整 cast 且几乎全匹配不上时直接用 TMDB cast */
        fun mergeCast(local: List<VideoCast>, remote: List<VideoCast>): List<VideoCast> {
            if (remote.isEmpty()) return local
            if (local.isEmpty()) return remote
            fun normName(s: String) = s.lowercase().replace(Regex("[\\s·・.\\p{P}]+"), "")
            val remoteByName = remote.mapNotNull { r -> normName(r.name).takeIf { it.isNotBlank() }?.let { it to r } }.toMap()
            var matched = 0
            val merged = local.map { p ->
                val hit = remoteByName[normName(p.name)]
                if (hit != null) {
                    matched++
                    p.copy(
                        character = p.character.takeIf { it.isNotBlank() && it != "演员" } ?: hit.character,
                        profilePath = p.profilePath?.takeIf { it.isNotBlank() } ?: hit.profilePath,
                    )
                } else {
                    p.copy(character = p.character.takeIf { it != "演员" }.orEmpty())
                }
            }
            if (matched == 0 || matched * 3 < local.size) {
                return remote
            }
            return merged
        }

        /** 只填缺失：不覆盖源站已有的海报、背景、简介、年份、演职和线路/集数 */
        fun applyToBrief(brief: VideoBrief, meta: VideoMetadata): VideoBrief {
            return brief.copy(
                posterPath = brief.posterPath?.takeIf { it.isNotBlank() } ?: meta.posterPath,
                backdropPath = brief.backdropPath?.takeIf { it.isNotBlank() } ?: meta.backdropPath,
                overview = brief.overview.ifBlank { meta.overview.orEmpty() },
                year = brief.year.ifBlank { meta.year.orEmpty() },
                score = brief.score ?: meta.score,
            )
        }

        fun applyToHero(hero: HeroItem, meta: VideoMetadata): HeroItem {
            return hero.copy(
                brief = applyToBrief(hero.brief, meta),
                logoPath = hero.logoPath?.takeIf { it.isNotBlank() } ?: meta.logoPath,
            )
        }

        fun applyToDetail(detail: VideoDetail, meta: VideoMetadata): VideoDetail {
            return detail.copy(
                backdropPath = detail.backdropPath?.takeIf { it.isNotBlank() } ?: meta.backdropPath,
                posterPath = detail.posterPath?.takeIf { it.isNotBlank() } ?: meta.posterPath,
                logoPath = detail.logoPath?.takeIf { it.isNotBlank() } ?: meta.logoPath,
                overview = detail.overview.ifBlank { meta.overview.orEmpty() },
                year = detail.year.ifBlank { meta.year.orEmpty() },
                score = detail.score ?: meta.score,
                cast = mergeCast(detail.cast, meta.cast),
                similar = detail.similar.ifEmpty { meta.similar },
            )
        }
    }
}
