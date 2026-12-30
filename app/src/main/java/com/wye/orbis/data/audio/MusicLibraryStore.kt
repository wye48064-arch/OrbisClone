package com.wye.orbis.data.audio

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.musicLibraryDataStore by preferencesDataStore(name = "orbis_music_library")

/** 音库本地记录（DataStore）：最近播放 / 收藏。下载暂未开放，不伪造下载列表 */
class MusicLibraryStore(private val context: Context) {
    private val gson = Gson()
    private val dataStore = context.applicationContext.musicLibraryDataStore
    private val trackListType = TypeToken.getParameterized(List::class.java, MusicTrack::class.java).type

    private object Keys {
        val RECENT = stringPreferencesKey("recent_tracks_json")
        val LIKED = stringPreferencesKey("liked_tracks_json")
    }

    private fun parse(prefs: androidx.datastore.preferences.core.Preferences, key: androidx.datastore.preferences.core.Preferences.Key<String>): List<MusicTrack> {
        val raw = prefs[key] ?: return emptyList()
        return runCatching { gson.fromJson<List<MusicTrack>>(raw, trackListType) }.getOrNull().orEmpty().map {
            if (it.sourceId == null || it.id.startsWith("${it.sourceId}:")) it
            else it.copy(id = "${it.sourceId}:${it.id}")
        }
    }

    val recentTracks: Flow<List<MusicTrack>> = dataStore.data.map { parse(it, Keys.RECENT) }
    val likedTracks: Flow<List<MusicTrack>> = dataStore.data.map { parse(it, Keys.LIKED) }
    val likedIds: Flow<Set<String>> = likedTracks.map { list -> list.map { it.id }.toSet() }

    suspend fun recordRecent(track: MusicTrack) {
        dataStore.edit { prefs ->
            val current = parse(prefs, Keys.RECENT)
            val updated = (listOf(track) + current.filterNot { it.id == track.id }).take(50)
            prefs[Keys.RECENT] = gson.toJson(updated)
        }
    }

    suspend fun toggleLike(track: MusicTrack): Boolean {
        var nowLiked = false
        dataStore.edit { prefs ->
            val current = parse(prefs, Keys.LIKED)
            val exists = current.any { it.id == track.id }
            nowLiked = !exists
            val updated = if (exists) current.filterNot { it.id == track.id } else listOf(track) + current
            prefs[Keys.LIKED] = gson.toJson(updated)
        }
        return nowLiked
    }

    suspend fun clearRecent() {
        dataStore.edit { it[Keys.RECENT] = "[]" }
    }
}
