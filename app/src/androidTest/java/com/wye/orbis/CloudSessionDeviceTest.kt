package com.wye.orbis

import androidx.test.platform.app.InstrumentationRegistry
import com.wye.netease.NetEase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Explicitly opted-in device test. Never prepare a player or download audio. */
class CloudSessionDeviceTest {
    @Test fun syncedPlaylistAndPlaybackGrant() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("cloudMetadata") == "yes")
        val application = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as OrbisApplication
        val store = application.container.musicSourceStore
        val repo = application.container.musicRepository
        runBlocking {
            val header = requireNotNull(store.personal.first()?.playlists?.firstOrNull { it.count > 0 })
            val list = requireNotNull(repo.loadCollection("playlist", NetEase.ID + ":" + header.id))
            assertTrue("Empty synced playlist", list.tracks.isNotEmpty())
            assertEquals(header.count, list.tracks.size)
            val sample = list.tracks.first()
            val fixtures = InstrumentationRegistry.getArguments().getString("trackIds").orEmpty()
                .split(',').mapNotNull { it.toLongOrNull() }
            val failures = (listOf(sample) + fixtures.map { sample.copy(id = NetEase.ID + ":" + it) })
                .mapIndexedNotNull { index, song ->
                    val result = repo.resolvePlayUrl(song)
                    if (result.getOrNull()?.startsWith("https://") == true) null
                    else "case $index " + (result.exceptionOrNull() as? NetEase.SourceError)?.message
                }
            assertTrue("No HTTPS playback grant: " + failures.joinToString(), failures.isEmpty())
        }
    }
}
