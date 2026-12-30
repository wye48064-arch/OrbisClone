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

    @Test fun allFailuresAreNotEmptySuccess() = runBlocking {
        val result = aggregateMusicSources<String>(sources) { Result.failure(IllegalStateException("offline")) }
        assertTrue(result.isFailure)
    }
}
