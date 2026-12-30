package com.wye.orbis.data.video

import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue

class VideoSourceSearchTest {
    private val title = "饥饿游戏：收获日出"
    private val sources = (1..3).map { VideoSource("s$it", "源$it", "https://s$it.invalid/") }
    private val calls = ConcurrentLinkedQueue<String>()

    @After
    fun clearCache() = VideoSourceSearchCache.clear()

    // 拦截真实 CMS 请求，仅用本地 JSON 验证关键词、并发、排序和缓存。
    private fun repository(reply: (String, String) -> List<String>): VideoCmsRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url
            val keyword = requireNotNull(url.queryParameter("wd"))
            calls.add(keyword)
            val items = reply(url.host, keyword).mapIndexed { i, name ->
                """{"vod_id":"$i","vod_name":"$name","vod_year":"2026"}"""
            }
            val json = """{"list":[${items.joinToString()}]}"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(json.toResponseBody("application/json".toMediaType())).build()
        }.build()
        return VideoCmsRepository(client)
    }

    @Test
    fun waitsForSlowHitAfterFastMisses() = runBlocking {
        val repo = repository { host, _ ->
            if (host == "s3.invalid") {
                Thread.sleep(5_500)
                listOf(title)
            } else emptyList()
        }
        val progress = mutableListOf<SourceSearchProgress>()
        val streamed = mutableListOf<VideoSourceSearchRow>()
        val rows = searchAllVideoSources(repo, sources, title, "2026", progress::add, streamed::add)
        assertEquals("s3", rows.single().sourceId)
        assertEquals(rows, streamed)
        assertEquals((0..3).map { SourceSearchProgress(1, it, 3) }, progress)
        assertEquals(3, calls.size)
    }

    @Test
    fun retriesAllWithCoreAndRanksByOriginalTitle() = runBlocking {
        val repo = repository { host, keyword ->
            when {
                keyword == title -> emptyList()
                host == "s1.invalid" -> listOf("饥饿游戏：星火燎原", "饥饿游戏 收获日昇")
                host == "s2.invalid" -> listOf("饥饿游戏·收获日出")
                else -> listOf("饥饿游戏：星火燎原")
            }
        }
        val progress = mutableListOf<SourceSearchProgress>()
        val rows = searchAllVideoSources(repo, sources, title, "2026", progress::add)
        assertEquals(listOf("s2", "s1"), rows.map { it.sourceId })
        assertEquals(List(3) { title } + List(3) { "饥饿游戏" }, calls.toList())
        assertEquals((1..2).flatMap { r -> (0..3).map { SourceSearchProgress(r, it, 3) } }, progress)
        assertEquals("饥饿游戏", coreVideoTitle(" 饥 饿·游戏：收获日出 "))
    }

    @Test
    fun retriesEvenWithoutSubtitleAndNeverCachesEmptyResults() = runBlocking {
        var available = false
        val repo = repository { _, _ -> if (available) listOf("主角") else emptyList() }
        val one = sources.take(1)
        assertTrue(searchAllVideoSources(repo, one, "主角", "").isEmpty())
        assertEquals(2, calls.size)
        available = true
        repeat(2) {
            assertEquals("主角", searchAllVideoSources(repo, one, "主角", "").single().brief.title)
        }
        assertEquals(3, calls.size)
    }

    @Test
    fun differentSequelDoesNotMatch() = runBlocking {
        val repo = repository { _, _ -> listOf("复仇者联盟4") }
        assertTrue(searchAllVideoSources(repo, sources.take(1), "复仇者联盟5", "").isEmpty())
        assertEquals(2, calls.size)
    }

    @Test
    fun qualityLabelsAreNotSequelNumbers() = runBlocking {
        val repo = repository { _, _ -> listOf("复仇者联盟4", "复仇者联盟5【4K】") }
        val row = searchAllVideoSources(repo, sources.take(1), "复仇者联盟5", "2026").single()
        assertEquals("复仇者联盟5【4K】", row.brief.title)
        assertEquals(1, calls.size)
    }

    @Test
    fun timedOutFirstRoundRetriesWithFreshBudget() = runBlocking {
        val repo = repository { _, keyword ->
            if (keyword == title) Thread.sleep(SOURCE_TIMEOUT_MS + 200)
            listOf(title)
        }
        val rows = searchAllVideoSources(repo, sources.take(1), title, "2026")
        assertEquals(title, rows.single().brief.title)
        assertEquals(listOf(title, "饥饿游戏"), calls.toList())
    }
}
