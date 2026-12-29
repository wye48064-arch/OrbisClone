package com.wye.orbis.data.audio

import java.util.concurrent.ConcurrentHashMap

/**
 * 歌词数据层，参考 MeiloX/MeiloX 的 source/lyrics 分层（Repository 缓存 + 拉取 + 解析）：
 * - 去掉了具体平台的客户端、请求头与账号 cookie，只通过「当前已导入音源」的 lyrics 接口获取；
 * - 支持普通 LRC、带翻译的 LRC 以及增强 LRC（[mm:ss.xx] + <mm:ss.xx> 逐字时间戳）；
 * - 解析失败不崩溃，返回空歌词由 UI 兜底提示。
 */
object LyricParser {
    private val lineTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val wordTag = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val metaTag = Regex("""^\[(ti|ar|al|by|offset|re|ve):.*]$""", RegexOption.IGNORE_CASE)

    private fun toMs(min: String, sec: String, frac: String?): Long {
        val f = when {
            frac.isNullOrEmpty() -> 0L
            frac.length == 1 -> frac.toLong() * 100L
            frac.length == 2 -> frac.toLong() * 10L
            else -> frac.take(3).toLong()
        }
        return min.toLong() * 60_000L + sec.toLong() * 1000L + f
    }

    fun parse(source: String): ParsedLyrics {
        val entries = mutableListOf<Pair<Long, String>>()
        source.removePrefix("\uFEFF").lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || metaTag.matches(line)) return@forEach
            val tags = lineTag.findAll(line).toList()
            if (tags.isEmpty()) return@forEach
            val content = line.substring(tags.last().range.last + 1).trim()
            if (content.isEmpty()) return@forEach
            tags.forEach { tag ->
                val groups = tag.groupValues
                val ms = toMs(groups[1], groups[2], groups.getOrNull(3))
                entries.add(ms to content)
            }
        }
        if (entries.isEmpty()) return ParsedLyrics(emptyList())

        // 同一时间戳可能有两行：主歌词 + 译文；逐字行优先作为主歌词
        val grouped = LinkedHashMap<Long, MutableList<String>>()
        entries.sortedBy { it.first }.forEach { (ms, text) ->
            grouped.getOrPut(ms) { mutableListOf() }.add(text)
        }
        val starts = grouped.keys.sorted()
        val lines = mutableListOf<LyricLine>()
        var anyWordTimed = false
        starts.forEachIndexed { index, start ->
            val texts = grouped[start].orEmpty()
            if (texts.isEmpty()) return@forEachIndexed
            val main = texts.firstOrNull { wordTag.containsMatchIn(it) } ?: texts.first()
            val translation = texts.firstOrNull { it !== main && !wordTag.containsMatchIn(it) && it != main }
            val nextStart = starts.getOrNull(index + 1)
            val gapEnd = nextStart ?: (start + maxOf(4_500L, main.length * 220L))

            val syllables = parseSyllables(main, start, gapEnd)
            val lineText = if (syllables.isNotEmpty()) syllables.joinToString("") { it.text }.trim() else main
            if (syllables.isNotEmpty()) {
                anyWordTimed = true
                val end = nextStart ?: (syllables.last().endMs.coerceAtLeast(start + 2_000L))
                val fixed = syllables.mapIndexed { i, s ->
                    val sEnd = if (i == syllables.lastIndex) end else syllables.getOrNull(i + 1)?.startMs ?: end
                    s.copy(endMs = sEnd.coerceAtLeast(s.startMs + 80L))
                }
                lines.add(LyricLine(start, end, lineText, translation, fixed))
            } else {
                lines.add(LyricLine(start, gapEnd, lineText, translation, emptyList()))
            }
        }
        return ParsedLyrics(lines, anyWordTimed)
    }

    private fun parseSyllables(text: String, lineStart: Long, lineEnd: Long): List<LyricSyllable> {
        val matches = wordTag.findAll(text).toList()
        if (matches.isEmpty()) return emptyList()
        val result = mutableListOf<LyricSyllable>()
        val prefix = text.substring(0, matches.first().range.first)
        if (prefix.isNotBlank()) {
            val firstStart = matches.first().let { m ->
                toMs(m.groupValues[1], m.groupValues[2], m.groupValues.getOrNull(3))
            }
            result.add(LyricSyllable(prefix, lineStart, firstStart.coerceAtLeast(lineStart)))
        }
        matches.forEachIndexed { i, match ->
            val start = toMs(match.groupValues[1], match.groupValues[2], match.groupValues.getOrNull(3))
            val contentStart = match.range.last + 1
            val contentEnd = matches.getOrNull(i + 1)?.range?.first ?: text.length
            val piece = text.substring(contentStart, contentEnd)
            if (piece.isNotEmpty()) {
                val nextStart = matches.getOrNull(i + 1)?.let {
                    toMs(it.groupValues[1], it.groupValues[2], it.groupValues.getOrNull(3))
                } ?: lineEnd
                result.add(LyricSyllable(piece, start, nextStart.coerceAtLeast(start + 80L)))
            }
        }
        return result
    }
}

class LyricRepository(
    /** 由 MusicRepository 注入：只向用户导入的当前音源请求歌词，不内置平台客户端 */
    private val fetchRaw: suspend (MusicTrack) -> String?,
) {
    private val cache = ConcurrentHashMap<String, ParsedLyrics>()

    suspend fun load(track: MusicTrack): ParsedLyrics {
        cache[track.id]?.let { return it }
        val raw = runCatching {
            if (track.isPlaceholder) PlaceholderMusic.demoLyrics else fetchRaw(track)
        }.getOrNull()
        val parsed = if (raw.isNullOrBlank()) ParsedLyrics(emptyList()) else LyricParser.parse(raw)
        if (!parsed.isEmpty) cache[track.id] = parsed
        return parsed
    }

    fun invalidate(trackId: String? = null) {
        if (trackId == null) cache.clear() else cache.remove(trackId)
    }
}