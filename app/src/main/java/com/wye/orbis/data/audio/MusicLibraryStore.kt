package com.wye.orbis.data.audio

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.Dispatchers

private val Context.musicLibraryDataStore by preferencesDataStore(name = "orbis_music_library")

/** 音库本地记录（DataStore）：最近播放 / 收藏。下载暂未开放，不伪造下载列表 */
class MusicLibraryStore(private val context: Context) {
    private val gson = Gson()
    private val dataStore = context.applicationContext.musicLibraryDataStore
    private val trackListType = TypeToken.getParameterized(List::class.java, MusicTrack::class.java).type

    private object Keys {
        val LOCAL = stringPreferencesKey("local_tracks")
        val RECENT = stringPreferencesKey("recent_tracks_json")
        val LIKED = stringPreferencesKey("liked_tracks_json")
    }

    private fun parse(raw: String?): List<MusicTrack> {
        if (raw == null) return emptyList()
        return runCatching { gson.fromJson<List<MusicTrack>>(raw, trackListType) }.getOrNull().orEmpty().map {
            if (it.sourceId == null || it.id.startsWith("${it.sourceId}:")) it
            else it.copy(id = "${it.sourceId}:${it.id}")
        }
    }

    private fun tracks(key: androidx.datastore.preferences.core.Preferences.Key<String>) =
        dataStore.data.map { it[key] }.distinctUntilChanged().map(::parse).flowOn(Dispatchers.IO)

    val localTracks = tracks(Keys.LOCAL)
    val recentTracks = tracks(Keys.RECENT)
    val likedTracks = tracks(Keys.LIKED)

    suspend fun addLocal(items: List<MusicTrack>) {
        if (items.isEmpty()) return
        dataStore.edit { prefs ->
            prefs[Keys.LOCAL] = gson.toJson((items + parse(prefs[Keys.LOCAL])).distinctBy { it.id })
        }
    }

    val likedIds: Flow<Set<String>> = likedTracks.map { list -> list.map { it.id }.toSet() }

    private fun positionKey(id: String) = androidx.datastore.preferences.core.longPreferencesKey("position:$id")
    val positions = dataStore.data.map { prefs ->
        prefs.asMap().entries.filter { it.key.name.startsWith("position:") }
            .associate { it.key.name.removePrefix("position:") to (it.value as Long) }
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    suspend fun savePosition(id: String, ms: Long) {
        dataStore.edit { it[positionKey(id)] = ms.coerceAtLeast(0) }
    }

    suspend fun recordRecent(track: MusicTrack) {
        dataStore.edit { prefs ->
            val current = parse(prefs[Keys.RECENT])
            val updated = (listOf(track) + current.filterNot { it.id == track.id }).take(50)
            prefs[Keys.RECENT] = gson.toJson(updated)
        }
    }

    suspend fun toggleLike(track: MusicTrack): Boolean {
        var nowLiked = false
        dataStore.edit { prefs ->
            val current = parse(prefs[Keys.LIKED])
            val exists = current.any { it.id == track.id }
            nowLiked = !exists
            val updated = if (exists) current.filterNot { it.id == track.id } else listOf(track) + current
            prefs[Keys.LIKED] = gson.toJson(updated)
        }
        return nowLiked
    }

    suspend fun clearRecent() {
        dataStore.edit { prefs ->
            parse(prefs[Keys.RECENT]).forEach { prefs.remove(positionKey(it.id)) }
            prefs[Keys.RECENT] = "[]"
        }
    }
}
