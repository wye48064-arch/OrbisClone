package com.wye.orbis.data.video

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** TMDB 详情页「资源来源」里的一行：一个已导入源搜到的最佳匹配 */
data class VideoSourceSearchRow(
    val sourceId: String,
    val sourceName: String,
    val brief: VideoBrief,
    val matchScore: Int,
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

/**
 * TMDB 详情页「资源来源」的内存缓存：同一部片重复进入详情时不再重复请求全部源；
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