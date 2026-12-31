package com.wye.orbis.data.audio

import com.google.gson.JsonParser
import com.wye.netease.NetEase
import org.junit.Assert.*
import org.junit.Test

class NetEaseTest {
    @Test fun preinstalledOnceAndHonorsRemoval() {
        val custom = MusicSourceConfig("mine", "Local", "1", "https://example.com", SourceEndpoints())
        val fresh = installedSources(listOf(custom), false)
        assertEquals(listOf(NetEase.ID, "mine"), fresh.map { it.id })
        assertEquals(fresh, installedSources(fresh, false))
        assertEquals(listOf(custom), installedSources(fresh, true))
        assertTrue(installedSources(emptyList(), true).isEmpty())
        assertFalse(installedSources(listOf(fresh.first().copy(enabled = false)), false).first().enabled)
    }

    @Test fun parseBothSearchAndPlaylistMetadata() {
        val result = JsonParser.parseString("""{"songs":[
            {"id":1,"name":"A","ar":[{"name":"one"},{"name":"two"}],"al":{"name":"B"},"dt":3000},
            {"id":2,"name":"B","artists":[{"name":"two"}],"album":{"name":"C"},"duration":4000},
            {"id":1,"name":"A"},{"name":"missing"}
        ]}""").asJsonObject
        val tracks = NetEase.tracks(result, "songs").map { it.asTrack() }
        assertEquals(2, tracks.size)
        assertEquals("one / two", tracks[0].artist)
        assertEquals(4000L, tracks[1].durationMs)
        assertEquals("C", tracks[1].album)
        assertEquals(NetEase.ID + ":2", tracks[1].id)
    }

    @Test fun personalMetadataIsDistinctAndRestricted() {
        val profile = NetEase.library("""{"nickname":"A","playlists":[
            {"id":9,"name":"Mix","trackCount":3,"coverImgUrl":"https://untrusted.example/file"},
            {"id":9,"name":"Duplicate"},{"id":0,"name":"Invalid"}
        ]}""")
        val snapshot = NetEase.snapshot(profile).decodeToString()
        assertFalse(snapshot.contains("untrusted"))
        assertEquals(profile, NetEase.library(snapshot))
        val list = profile.playlists.single().asPlaylist()
        assertEquals(3, list.trackCount)
        assertNull(list.coverUrl)
        assertTrue(runCatching { NetEase.library("""{"code":200,"profile":null}""") }.isFailure)
    }
    @Test fun accountPlaylistKeepsOrderAndRejectsWrongIdentity() {
        val json = """{"id":20,"name":"My music","trackCount":2,
           "tracks":[{"name":"B","id":99},{"name":"A","id":5}]}"""
        assertEquals(listOf(99L,5L), NetEase.sessionPlaylist(json, 20).tracks.map { it.id })
        assertTrue(runCatching { NetEase.sessionPlaylist(json, 21) }.isFailure)
        assertTrue(runCatching { NetEase.sessionPlaylist("""{"error":"denied"}""", 20) }.isFailure)
    }

    @Test fun playbackChecksGrantAndCdnBeforeHandingUrlToPlayer() {
        fun reply(id: Int = 1, code: Int = 200, trial: Boolean = false, host: String = "cdn.music.126.net") =
            """{"id":$id,"code":$code,"trial":$trial,"url":"http://$host/example?test=1"}"""
        assertEquals("https://cdn.music.126.net/example?test=1", NetEase.sessionPlayback(reply(), 1))
        listOf(reply(2), reply(code = 403), reply(trial = true), reply(host = "cdn.music.126.net.example.org"),
            """{"id":1,"code":200,"url":null}""").forEach {
            assertTrue(runCatching { NetEase.sessionPlayback(it, 1) }.isFailure)
        }
    }
}
