package com.wye.orbis.data.audio

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class MusicRepositoryTest {
    private val sources = (1..4).map {
        MusicSourceConfig("s$it", "Source $it", "1", "", SourceEndpoints(), enabled = it != 4)
    }

    @Test fun aggregatesConcurrentlyDespiteErrorOrEmptyReply() = runBlocking {
        val barrier = CountDownLatch(3)
        val result = aggregateMusicSources(sources) { config ->
            barrier.countDown()
            assertTrue(barrier.await(3, TimeUnit.SECONDS))
            when (config.id) {
                "s1" -> Result.success(emptyList())
                "s2" -> Result.failure(IllegalStateException())
                else -> Result.success(listOf(config.id))
            }
        }
        assertEquals(listOf("s3"), result.getOrThrow())
    }

    @Test fun localAlbumsKeepStableKeysAndAudioOrder() {
        val tracks = listOf("a", "b", "c").map { MusicTrack(it, it, "歌手", if (it == "c") "" else "专辑") }
        val albums = localAlbums(tracks)
        assertEquals(2, albums.size)
        assertEquals(tracks.take(2), albums.first().tracks)
        assertEquals(albums.first().id, localAlbums(tracks.reversed()).last().id)
        assertEquals("本地音乐", albums.last().title)
    }

    @Test fun oauthOnlyAcceptsTheSameSecureOrigin() {
        val source = """{
            "name":"测试","version":"1","baseUrl":"https://audio.example",
            "endpoints":{"search":"/search","playlists":"/list","playUrl":"/play","lyrics":"/lyrics"},
            "oauth":{"clientId":"public","authorize":"https://audio.example/login","token":"https://audio.example/token"}
        }"""
        assertNotNull(MusicSourceParser.parse(source).getOrThrow().oauth)
        for (invalid in listOf("http://audio.example/token", "https://other.example/token", "https://audio.example:8443/token")) {
            assertTrue(MusicSourceParser.parse(source.replace("https://audio.example/token", invalid)).isFailure)
        }
    }

    @Test fun qrRequiresSameOriginAndAllThreeEndpoints() {
        val source = """{
            "name":"测试","version":"1","baseUrl":"https://audio.example",
            "endpoints":{"search":"/search","playlists":"/list","playUrl":"/play","lyrics":"/lyrics",
                "startQrLogin":"/start","pollQrLogin":"/poll","cancelQrLogin":"/cancel"}
        }"""
        assertEquals("https://audio.example/start", MusicSourceParser.parse(source).getOrThrow().qrLogin!!.start)
        assertTrue(MusicSourceParser.parse(source.replace("cancelQrLogin", "unknown")).isFailure)
        for (invalid in listOf("//host.invalid/start", "http://audio.example/start", "https://audio.example:8443/start")) {
            assertTrue(MusicSourceParser.parse(source.replace("/start", invalid)).isFailure)
        }
    }

    @Test fun qrPendingAndExpiredCannotIssueSession() {
        fun status(input: String) = qrStatus(com.google.gson.JsonParser.parseString(input).asJsonObject)
        for (state in listOf("pending", "scanned", "expired")) {
            assertNull(status("""{"state":"$state","authenticated":false,"access_token":"unused"}""").bearer)
            assertTrue(runCatching { status("""{"state":"$state","authenticated":true}""") }.isFailure)
        }
        assertTrue(runCatching { status("""{"state":"authenticated","authenticated":true}""") }.isFailure)
        val success = status("""{"state":"authenticated","authenticated":true,"token_type":"Bearer",
            "access_token":"test","expires_in":90,"displayName":"听众"}""")
        assertEquals(90000L, success.ttl)
        assertEquals("听众", success.name)
    }

    @Test fun allFailuresAreNotEmptySuccess() = runBlocking {
        val result = aggregateMusicSources<String>(sources) { Result.failure(IllegalStateException("offline")) }
        assertTrue(result.isFailure)
    }
}
