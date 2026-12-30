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

    @Test fun allFailuresAreNotEmptySuccess() = runBlocking {
        val result = aggregateMusicSources<String>(sources) { Result.failure(IllegalStateException("offline")) }
        assertTrue(result.isFailure)
    }
}
