package com.wye.orbis.data.video

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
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

internal const val SOURCE_TIMEOUT_MS = 10_000L

data class SourceSearchProgress(val round: Int, val completed: Int, val total: Int) {
    val label: String get() = "第${round}轮 · 已搜 $completed/共 $total 个源"
}

private val subtitleSeparator = Regex("[:：—–|｜（(【\\[]|\\s+-\\s+|(?<=[一-龥])-(?=[一-龥])")
private val punctuation = Regex("[\\s\\p{Z}\\p{P}\\p{S}]+")

private val qualitySuffix = Regex(
    """(?i)[\s\p{P}]*(?:4k|8k|720p|1080p|2160p|uhd|高清|蓝光|超清)[\s\p{P}]*$""",
)

internal fun coreVideoTitle(title: String): String {
    val main = title.split(subtitleSeparator, limit = 2).first().replace(punctuation, "")
    return main.ifBlank { title.replace(punctuation, "").ifBlank { title.trim() } }
}

// 允许少量错字、译名差异和站点附加字。限制长度，避免异常长的源站标题拖慢匹配。
private fun titleSimilarity(a: String, b: String): Int {
    val length = maxOf(a.length, b.length)
    if (length > 128 || minOf(a.length, b.length) < 3) return 0
    val distance = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        var diagonal = distance[0]
        distance[0] = i + 1
        for (j in b.indices) {
            val above = distance[j + 1]
            distance[j + 1] = if (a[i] == b[j]) diagonal else 1 + minOf(diagonal, above, distance[j])
            diagonal = above
        }
    }
    return 100 - 100 * distance.last() / length
}

/** 两轮都拿完整片名打分，避免简化查询把同系列的其他影片排到最前。 */
fun videoSourceMatchScore(queryTitle: String, queryYear: String, brief: VideoBrief): Int {
    val q = normalizeVideoTitle(queryTitle)
    val rawTitle = normalizeVideoTitle(brief.title)
    val cleaned = normalizeVideoTitle(brief.title.replace(qualitySuffix, ""))
    val t = if (rawTitle == q || cleaned.isBlank()) rawTitle else cleaned
    if (q.isEmpty() || t.isEmpty()) return -1
    val qy = queryYear.trim().take(4).toIntOrNull()
    val by = brief.year.trim().take(4).toIntOrNull()
    val sameYear = qy != null && qy == by
    val differentYear = qy != null && by != null && qy != by
    val core = normalizeVideoTitle(coreVideoTitle(queryTitle))
    val score = when {
        q == t -> 100
        t == core && core.length >= 2 && !differentYear -> 65
        minOf(t.length, q.length) < 2 -> return -1
        // 同系列不同部数不能靠相似度命中。
        q.filter(Char::isDigit) != t.filter(Char::isDigit) &&
            t.removeSuffix(by?.toString().orEmpty()) != q &&
            (q.any(Char::isDigit) || t.startsWith(q)) -> return -1
        t.contains(q) && (!differentYear || t.length - q.length <= 2) ->
            90 - (t.length - q.length).coerceAtMost(25)
        q.contains(t) && t.length * 2 >= q.length && !differentYear -> 75
        else -> titleSimilarity(q, t).takeIf { it >= 70 } ?: return -1
    }
    return score + when {
        sameYear -> 15
        differentYear -> -20
        else -> 0
    }
}

/** 清晰度优先级：0 = HD/正片/高清优先，1 = 普通，2 = TC/抢先/枪版靠后 */
fun videoSourceClarityRank(remarks: String): Int {
    val r = remarks.trim().lowercase(Locale.ROOT)
    if (r.isEmpty()) return 1
    if (Regex("(^|[^a-z])(tc|ts|cam|hdcam|抢先|枪版|枪清晰|预告|花絮)([^a-z]|$)").containsMatchIn(r)) return 2
    if (Regex("(hd|bd|正片|高清|超清|蓝光|原画|1080|720|4k)").containsMatchIn(r)) return 0
    return 1
}

/** 先选最像目标影片的候选，同分再优先高清、低延迟。 */
fun sortVideoSourceRows(rows: List<VideoSourceSearchRow>): List<VideoSourceSearchRow> =
    rows.sortedWith(
        compareByDescending<VideoSourceSearchRow> { it.matchScore }
            .thenBy { videoSourceClarityRank(it.brief.remarks) }
            .thenBy { it.latencyMs },
    )

private suspend fun searchVideoSourceRow(
    repository: VideoCmsRepository,
    source: VideoSource,
    title: String,
    year: String,
    keyword: String,
): VideoSourceSearchRow? {
    val key = VideoSourceSearchCache.key(title, year, source)
    val cached = VideoSourceSearchCache.get(key)
    val start = System.nanoTime()
    val best = cached ?: try {
        withTimeoutOrNull(SOURCE_TIMEOUT_MS) {
            repository.search(source, keyword).items
                .map { it to videoSourceMatchScore(title, year, it) }
                .filter { it.second >= 0 }
                .maxWithOrNull(compareBy<Pair<VideoBrief, Int>> { it.second }
                    .thenByDescending { videoSourceClarityRank(it.first.remarks) })?.first
        }
    } catch (c: CancellationException) {
        throw c
    } catch (_: Exception) {
        null
    } ?: return null
    if (cached == null) VideoSourceSearchCache.put(key, best)
    return VideoSourceSearchRow(
        source.id, source.name, best, videoSourceMatchScore(title, year, best),
        latencyMs = if (cached != null) 0L else ((System.nanoTime() - start) / 1_000_000).coerceAtLeast(1L),
    )
}

/** 每轮收齐所有源的响应（包括空结果和超时），回调在调用方协程中串行执行。 */
suspend fun searchAllVideoSources(
    repository: VideoCmsRepository,
    imported: List<VideoSource>,
    title: String,
    year: String,
    onProgress: (SourceSearchProgress) -> Unit = {},
    onRow: (VideoSourceSearchRow) -> Unit = {},
): List<VideoSourceSearchRow> {
    if (imported.isEmpty() || title.isBlank()) return emptyList()
    // 即使没有更短的关键词也重试一次，覆盖瞬时网络错误。
    for ((index, keyword) in listOf(title.trim(), coreVideoTitle(title)).withIndex()) {
        val rows = coroutineScope {
            val results = Channel<VideoSourceSearchRow?>(imported.size)
            onProgress(SourceSearchProgress(index + 1, 0, imported.size))
            imported.forEach { source ->
                launch(Dispatchers.Default) { results.send(searchVideoSourceRow(repository, source, title, year, keyword)) }
            }
            val found = mutableListOf<VideoSourceSearchRow>()
            repeat(imported.size) { i ->
                results.receive()?.let { row ->
                    found.add(row)
                    onRow(row)
                }
                onProgress(SourceSearchProgress(index + 1, i + 1, imported.size))
            }
            found
        }
        if (rows.isNotEmpty()) return sortVideoSourceRows(rows)
    }
    return emptyList()
}

/** 仅缓存命中。旧版空记录只存在于内存，升级重启后自然失效。 */
object VideoSourceSearchCache {
    private data class Entry(val result: VideoBrief, val at: Long)

    private val cache = ConcurrentHashMap<String, Entry>()
    private const val TTL_MS = 10 * 60 * 1000L

    fun key(title: String, year: String, source: VideoSource): String =
        "${normalizeVideoTitle(title)}|${year.trim().take(4)}|${source.id}|${source.api}"

    fun get(key: String): VideoBrief? {
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() - entry.at > TTL_MS) {
            cache.remove(key, entry)
            return null
        }
        return entry.result
    }

    fun put(key: String, result: VideoBrief) {
        cache[key] = Entry(result = result, at = System.currentTimeMillis())
    }

    fun clear() {
        cache.clear()
    }
}
