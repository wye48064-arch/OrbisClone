package com.wye.orbis.data.video

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.videoLibraryDataStore by preferencesDataStore(name = "orbis_video_library")

/**
 * 影库本地数据（DataStore JSON 持久化）：
 * - 继续观看进度 progressList（按更新时间倒序）
 * - 收藏 favorites
 * - 已看集合 watchedKeys（电影整片 / 剧集整季标记 / 单集）
 */
class VideoLibraryStore(private val context: Context) {
    private val gson = Gson()

    private object Keys {
        val PROGRESS = stringPreferencesKey("progress_json")
        val FAVORITES = stringPreferencesKey("favorites_json")
        val WATCHED = stringSetPreferencesKey("watched_keys")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches_json")
    }

    // 不用匿名 TypeToken<List<...>>() {}：R8 会裁掉匿名子类的泛型签名，改用运行时参数化构造
    private val listType = TypeToken.getParameterized(List::class.java, WatchProgress::class.java).type
    private val favoriteType = TypeToken.getParameterized(List::class.java, VideoFavorite::class.java).type
    private val stringListType = TypeToken.getParameterized(List::class.java, String::class.java).type

    val progressList: Flow<List<WatchProgress>> = context.videoLibraryDataStore.data.map { prefs ->
        val raw = prefs[Keys.PROGRESS] ?: return@map emptyList()
        runCatching { gson.fromJson<List<WatchProgress>>(raw, listType) }.getOrNull().orEmpty()
    }.map { list -> list.sortedByDescending { it.updatedAt } }

    val favorites: Flow<List<VideoFavorite>> = context.videoLibraryDataStore.data.map { prefs ->
        val raw = prefs[Keys.FAVORITES] ?: return@map emptyList()
        runCatching { gson.fromJson<List<VideoFavorite>>(raw, favoriteType) }.getOrNull().orEmpty()
    }.map { list -> list.sortedByDescending { it.addedAt } }

    val watchedKeys: Flow<Set<String>> = context.videoLibraryDataStore.data.map { prefs ->
        prefs[Keys.WATCHED].orEmpty()
    }

    /** 分类页最近搜索历史（最新在前，最多 10 条） */
    val recentSearches: Flow<List<String>> = context.videoLibraryDataStore.data.map { prefs ->
        val raw = prefs[Keys.RECENT_SEARCHES] ?: return@map emptyList()
        runCatching { gson.fromJson<List<String>>(raw, stringListType) }.getOrNull().orEmpty()
    }

    suspend fun addRecentSearch(term: String) {
        val q = term.trim()
        if (q.isEmpty()) return
        context.videoLibraryDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_SEARCHES]?.let { raw ->
                runCatching { gson.fromJson<List<String>>(raw, stringListType) }.getOrNull()
            }.orEmpty()
            val updated = (listOf(q) + current.filterNot { it == q }).take(10)
            prefs[Keys.RECENT_SEARCHES] = gson.toJson(updated)
        }
    }

    suspend fun saveProgress(progress: WatchProgress) {
        context.videoLibraryDataStore.edit { prefs ->
            val current = prefs[Keys.PROGRESS]?.let { raw ->
                runCatching { gson.fromJson<List<WatchProgress>>(raw, listType) }.getOrNull()
            }.orEmpty()
            val updated = (current.filterNot { it.key == progress.key } + progress)
                .sortedByDescending { it.updatedAt }
                .take(30)
            prefs[Keys.PROGRESS] = gson.toJson(updated)
        }
    }

    suspend fun toggleFavorite(favorite: VideoFavorite) {
        context.videoLibraryDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITES]?.let { raw ->
                runCatching { gson.fromJson<List<VideoFavorite>>(raw, favoriteType) }.getOrNull()
            }.orEmpty()
            val exists = current.any { it.key == favorite.key }
            val updated = if (exists) current.filterNot { it.key == favorite.key } else current + favorite
            prefs[Keys.FAVORITES] = gson.toJson(updated)
        }
    }

    suspend fun setWatched(key: String, watched: Boolean) {
        context.videoLibraryDataStore.edit { prefs ->
            val current = prefs[Keys.WATCHED].orEmpty().toMutableSet()
            if (watched) current.add(key) else current.remove(key)
            prefs[Keys.WATCHED] = current
        }
    }
}