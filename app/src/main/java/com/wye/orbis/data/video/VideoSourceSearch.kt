package com.wye.orbis.data.video

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** TMDB 详情页「资源来源」/播放页「换源」里的一行：一个已导入源搜到的最佳匹配 */
data class VideoSourceSearchRow(
    val sourceId: String,
    val sourceName: String,
    val brief: VideoBrief,
    val matchScore: Int,
    /** 搜索耗时（毫秒），自动找源时作为响应速度排序依据 */
    val latencyMs: Long = 0L,
)

/** 把片名归一化后比较：忽略大小写、空格、标点与符号（中英文冒号 / 括号 / 间隔号等） */
fun normalizeVideoTitle(raw: String): String {
    val lower = raw.trim().lowercase(Locale.ROOT)
    if (lower.isEmpty()) return ""
    return lower.replace(Regex("[\\s\\p{P}\\p{S}]+"), "")
}

/**
 * 片名 + 年份匹配分：完全一致 100 分；包含关系 60 分以内（长度越接近越高）；
 * 年份一致 +30 加权，年份不一致 -8（不完全排除，保留同名翻拍等结果）；
 * 片名完全对不上返回 -1 直接过滤。
 */
fun videoSourceMatchScore(queryTitle: String, queryYear: String, brief: VideoBrief): Int {
    val q = normalizeVideoTitle(queryTitle)
    val t = normalizeVideoTitle(brief.title)
    if (q.isEmpty() || t.isEmpty()) return -1
    val titleScore = when {
        t == q -> 100
        t.contains(q) || q.contains(t) -> 60 - kotlin.math.abs(t.length - q.length).coerceAtMost(25)
        else -> return -1
    }
    var score = titleScore
    val qy = queryYear.trim().take(4)
    val by = brief.year.trim().take(4)
    if (qy.isNotBlank() && by.isNotBlank()) {
        score += if (qy == by) 30 else -8
    } else if (qy.isNotBlank() && by.isBlank()) {
        // 源站没填年份，不扣分也不加权
        score += 0
    }
    return score
}

/** 清晰度优先级：0 = HD/正片/高清优先，1 = 普通，2 = TC/抢先/枪版靠后 */
fun videoSourceClarityRank(remarks: String): Int {
    val r = remarks.trim().lowercase(Locale.ROOT)
    if (r.isEmpty()) return 1
    if (Regex("(^|[^a-z])(tc|ts|cam|hdcam|抢先|枪版|枪清晰|预告|花絮)([^a-z]|$)").containsMatchIn(r)) return 2
    if (Regex("(hd|bd|正片|高清|超清|蓝光|原画|1080|720|4k)").containsMatchIn(r)) return 0
    return 1
}

/** 资源候选排序：清晰度高优先，其次响应快，再按匹配分高；满足「最清晰 + 最快」 */
fun sortVideoSourceRows(rows: List<VideoSourceSearchRow>): List<VideoSourceSearchRow> =
    rows.sortedWith(
        compareBy<VideoSourceSearchRow> { videoSourceClarityRank(it.brief.remarks) }
            .thenBy { it.latencyMs.coerceAtLeast(0L) }
            .thenByDescending { it.matchScore },
    )

/** 在单个第三方源里搜片名：先完整片名，没命中再尝试去掉副标题/标点后的简化片名 */
suspend fun searchBestInVideoSource(
    repository: VideoCmsRepository,
    source: VideoSource,
    title: String,
    year: String,
): VideoBrief? {
    val queries = LinkedHashSet<String>()
    val trimmed = title.trim()
    if (trimmed.isNotEmpty()) queries.add(trimmed)
    val simplified = title.replace(Regex("[\\s:：·\\-—–_/\\\\|（(\\[【].*$"), "").trim()
    if (simplified.isNotEmpty() && simplified != trimmed) queries.add(simplified)
    var best: VideoBrief? = null
    var bestScore = Int.MIN_VALUE
    for (query in queries) {
        val items = repository.search(source, keyword = query, page = 1).items
        var found = false
        items.forEach { brief ->
            val score = videoSourceMatchScore(title, year, brief)
            if (score >= 0 && score > bestScore) {
                bestScore = score
                best = brief
                found = true
            }
        }
        if (found) break
    }
    return best
}

/** 单个源搜索（带 10 分钟缓存 + 5.2 秒超时 + 耗时统计），找不到/超时返回 null */
suspend fun searchVideoSourceRow(
    repository: VideoCmsRepository,
    source: VideoSource,
    title: String,
    year: String,
): VideoSourceSearchRow? {
    val cacheKey = VideoSourceSearchCache.key(title, year, source)
    val cached = VideoSourceSearchCache.get(cacheKey)
    if (cached != null) {
        val brief = cached.second ?: return null
        return VideoSourceSearchRow(
            sourceId = source.id,
            sourceName = source.name,
            brief = brief,
            matchScore = videoSourceMatchScore(title, year, brief),
            latencyMs = 0L,
        )
    }
    val startedAt = System.currentTimeMillis()
    var result: VideoBrief? = null
    val completed = withTimeoutOrNull(5_200L) {
        try {
            result = searchBestInVideoSource(repository, source, title, year)
            true
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            false
        }
    }
    if (completed == true) {
        VideoSourceSearchCache.put(cacheKey, result)
    } else if (completed == null) {
        return null
    }
    val brief = result ?: return null
    return VideoSourceSearchRow(
        sourceId = source.id,
        sourceName = source.name,
        brief = brief,
        matchScore = videoSourceMatchScore(title, year, brief),
        latencyMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L),
    )
}

/**
 * 在所有已导入源中并发搜索：每搜到一个立即回调 onRow（先到先显示），
 * 全部结束后返回按清晰度 + 响应速度排序的完整列表。
 */
suspend fun searchAllVideoSources(
    repository: VideoCmsRepository,
    imported: List<VideoSource>,
    title: String,
    year: String,
    onRow: ((VideoSourceSearchRow) -> Unit)? = null,
): List<VideoSourceSearchRow> = coroutineScope {
    val found = java.util.Collections.synchronizedList(mutableListOf<VideoSourceSearchRow>())
    imported.forEach { source ->
        launch {
            val row = searchVideoSourceRow(repository, source, title, year)
            if (row != null) {
                found.add(row)
                onRow?.invoke(row)
            }
        }
    }
    found.toList()
}

/**
 * TMDB / 资源来源搜索的内存缓存：同一部片重复进入详情时不再重复请求全部源；
 * 按「归一化片名 + 年份 + 源 id + 源接口」做 key，10 分钟内有效；无结果也会缓存，避免反复空搜。
 */
object VideoSourceSearchCache {
    private data class Entry(val result: VideoBrief?, val at: Long)

    private val cache = ConcurrentHashMap<String, Entry>()
    private const val TTL_MS = 10 * 60 * 1000L

    fun key(title: String, year: String, source: VideoSource): String =
        "${normalizeVideoTitle(title)}|${year.trim().take(4)}|${source.id}|${source.api}"

    /** 返回 null 表示未命中/已过期；命中时 first 固定 true，second 为结果（可能为 null 表示搜过但无结果） */
    fun get(key: String): Pair<Boolean, VideoBrief?>? {
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() - entry.at > TTL_MS) {
            cache.remove(key, entry)
            return null
        }
        return true to entry.result
    }

    fun put(key: String, result: VideoBrief?) {
        cache[key] = Entry(result = result, at = System.currentTimeMillis())
    }

    fun clear() {
        cache.clear()
    }
}
