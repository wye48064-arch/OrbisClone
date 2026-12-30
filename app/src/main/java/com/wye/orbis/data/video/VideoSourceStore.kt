package com.wye.orbis.data.video

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.videoSourceDataStore by preferencesDataStore(name = "orbis_video_sources")

/**
 * 用户导入的影视片源（苹果 CMS VOD JSON 清单）及当前选中源。
 * 默认只有 TMDB 一项，不预置任何第三方片源；导入入口在片源管理页。
 */
class VideoSourceStore(private val context: Context) {
    private val gson = Gson()

    private object Keys {
        val SOURCES = stringPreferencesKey("sources_json")
        val SELECTED = stringPreferencesKey("selected_source_id")
    }

    // 用运行时参数化 TypeToken，避免 R8 裁掉匿名子类泛型签名
    private val listType = TypeToken.getParameterized(List::class.java, VideoSource::class.java).type

    val state: Flow<VideoSourceState> = context.videoSourceDataStore.data.map { prefs ->
        val imported = prefs[Keys.SOURCES]?.let { raw ->
            runCatching { gson.fromJson<List<VideoSource>>(raw, listType) }.getOrNull()
        }.orEmpty().filter { it.id.isNotBlank() && it.api.isNotBlank() }
        val selected = prefs[Keys.SELECTED] ?: VideoSourceIds.TMDB
        val validSelected = if (selected == VideoSourceIds.TMDB || imported.any { it.id == selected }) {
            selected
        } else {
            VideoSourceIds.TMDB
        }
        VideoSourceState(imported = imported, selectedId = validSelected)
    }

    suspend fun snapshot(): VideoSourceState = state.first()

    suspend fun selectSource(id: String) {
        context.videoSourceDataStore.edit { prefs ->
            prefs[Keys.SELECTED] = id
        }
    }

    /** 写入前按 api 去重；返回实际新增数量 */
    suspend fun addImported(candidates: List<VideoSource>): Int {
        if (candidates.isEmpty()) return 0
        var added = 0
        context.videoSourceDataStore.edit { prefs ->
            val current = prefs[Keys.SOURCES]?.let { raw ->
                runCatching { gson.fromJson<List<VideoSource>>(raw, listType) }.getOrNull()
            }.orEmpty().toMutableList()
            val seenApi = current.map { it.api.trim().trimEnd('/') }.toMutableSet()
            val seenName = current.map { it.name.trim() }.toMutableSet()
            candidates.forEach { raw ->
                val api = raw.api.trim()
                if (!api.startsWith("http://", true) && !api.startsWith("https://", true)) return@forEach
                val apiKey = api.trimEnd('/')
                if (!seenApi.add(apiKey)) return@forEach
                val name = raw.name.trim().ifBlank {
                    runCatching { java.net.URI(api).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: "影视源"
                }
                var uniqueName = name
                var suffix = 2
                while (!seenName.add(uniqueName)) {
                    uniqueName = "$name $suffix"
                    suffix++
                }
                current.add(
                    VideoSource(
                        id = raw.id.ifBlank { UUID.randomUUID().toString() },
                        name = uniqueName,
                        api = api,
                        group = raw.group.ifBlank { "导入" },
                    ),
                )
                added++
            }
            if (added > 0) {
                prefs[Keys.SOURCES] = gson.toJson(current)
            }
        }
        return added
    }

    suspend fun removeSource(id: String) {
        context.videoSourceDataStore.edit { prefs ->
            val current = prefs[Keys.SOURCES]?.let { raw ->
                runCatching { gson.fromJson<List<VideoSource>>(raw, listType) }.getOrNull()
            }.orEmpty()
            val updated = current.filterNot { it.id == id }
            prefs[Keys.SOURCES] = gson.toJson(updated)
            if (prefs[Keys.SELECTED] == id) {
                prefs[Keys.SELECTED] = VideoSourceIds.TMDB
            }
        }
    }
}