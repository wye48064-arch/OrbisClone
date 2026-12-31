package com.wye.orbis.data.video

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.videoLibraryDataStore by preferencesDataStore(name = "orbis_video_library")

/**
 * 影库本地数据（DataStore JSON 持久化）：
 * - 继续观看进度 progressList（按更新时间倒序，按统一影片身份合并）
 * - 收藏 favorites
 * - 已看集合 watchedKeys（电影整片 / 剧集整季标记 / 单集）
 * - 每部片记住的当前播放源 sourcePrefs
 */
class VideoLibraryStore(private val context: Context) {
    private val gson = Gson()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object Keys {
        val PROGRESS = stringPreferencesKey("progress_json")
        val FAVORITES = stringPreferencesKey("favorites_json")
        val WATCHED = stringSetPreferencesKey("watched_keys")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches_json")
        val SOURCE_PREFS = stringPreferencesKey("video_source_prefs_json")
    }

    // 不用匿名 TypeToken<List<...>>() {}：R8 会裁掉匿名子类的泛型签名，改用运行时参数化构造
    private val listType = TypeToken.getParameterized(List::class.java, WatchProgress::class.java).type
    private val favoriteType = TypeToken.getParameterized(List::class.java, VideoFavorite::class.java).type
    private val stringListType = TypeToken.getParameterized(List::class.java, String::class.java).type
    private val sourcePrefsType = TypeToken.getParameterized(
        Map::class.java,
        String::class.java,
        VideoSourcePreference::class.java,
    ).type

    init {
        // 启动时做一次历史重复观看记录合并清理：同片名多条只保留最近一条（连同它的源与进度）
        scope.launch { normalizeStoredProgress() }
    }

    val progressList: Flow<List<WatchProgress>> = context.videoLibraryDataStore.data.map { prefs ->
        val raw = prefs[Keys.PROGRESS] ?: return@map emptyList()
        runCatching { gson.fromJson<List<WatchProgress>>(raw, listType) }.getOrNull().orEmpty()
    }.map { list -> mergeProgressRecords(list).sortedByDescending { it.updatedAt } }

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

    /** 每部片当前记住的播放源（key 为统一影片身份） */
    val sourcePrefs: Flow<Map<String, VideoSourcePreference>> = context.videoLibraryDataStore.data.map { prefs ->
        val raw = prefs[Keys.SOURCE_PREFS] ?: return@map emptyMap()
        runCatching { gson.fromJson<Map<String, VideoSourcePreference>>(raw, sourcePrefsType) }
            .getOrNull().orEmpty()
    }

    suspend fun clearSearches() {
        context.videoLibraryDataStore.edit { it.remove(Keys.RECENT_SEARCHES) }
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
            val updated = mergeProgressRecords(current + progress)
                .sortedByDescending { it.updatedAt }
                .take(30)
            prefs[Keys.PROGRESS] = gson.toJson(updated)
        }
    }

    /** 记住某部片当前选中的播放源：自动找源 / 手动换源后都更新这一条 */
    suspend fun savePreferredSource(identityKey: String, pref: VideoSourcePreference) {
        val key = identityKey.trim()
        if (key.isEmpty() || pref.sourceId.isBlank() || pref.vodId.isBlank()) return
        context.videoLibraryDataStore.edit { prefs ->
            val current = prefs[Keys.SOURCE_PREFS]?.let { raw ->
                runCatching { gson.fromJson<Map<String, VideoSourcePreference>>(raw, sourcePrefsType) }.getOrNull()
            }.orEmpty().toMutableMap()
            current[key] = pref
            prefs[Keys.SOURCE_PREFS] = gson.toJson(current)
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

    private suspend fun normalizeStoredProgress() {
        context.videoLibraryDataStore.edit { prefs ->
            val raw = prefs[Keys.PROGRESS] ?: return@edit
            val parsed = runCatching { gson.fromJson<List<WatchProgress>>(raw, listType) }.getOrNull()
                ?: return@edit
            val merged = mergeProgressRecords(parsed).sortedByDescending { it.updatedAt }.take(30)
            if (merged != parsed) {
                prefs[Keys.PROGRESS] = gson.toJson(merged)
            }
        }
    }

    companion object {
        /**
         * 合并同片记录：同一类型 + 归一化片名（或同一统一身份）只保留 updatedAt 最新的一条，
         * 保留它自己的片源、集数、进度与直链；不改变已有数据的语义。
         */
        fun mergeProgressRecords(list: List<WatchProgress>): List<WatchProgress> {
            if (list.size <= 1) return list
            val sorted = list.sortedByDescending { it.updatedAt }
            val seen = HashSet<String>()
            val out = ArrayList<WatchProgress>(sorted.size)
            sorted.forEach { p ->
                val norm = normalizeVideoTitle(p.title)
                val group = if (norm.isNotEmpty()) {
                    // 不把 mediaType 放进来：CMS 条目固定为 tv，与 TMDB movie 的旧记录也能按同片合并
                    norm
                } else {
                    p.key
                }
                if (seen.add(group)) out.add(p)
            }
            return out
        }
    }
}
