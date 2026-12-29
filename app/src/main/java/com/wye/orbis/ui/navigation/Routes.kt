package com.wye.orbis.ui.navigation

import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.VideoCategory

/** 非一级 Tab 的路由 */
object Routes {
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val ARG_GROUP_ID = "groupId"
    const val SETTINGS_GROUP = "settings/group/{$ARG_GROUP_ID}"

    fun settingsGroup(groupId: String): String = "settings/group/$groupId"

    /* ------------------------------ 影库子页面 ------------------------------ */

    const val ARG_MEDIA_TYPE = "mediaType"
    const val ARG_TMDB_ID = "tmdbId"
    const val ARG_CATEGORY_KEY = "categoryKey"

    const val VIDEO_DETAIL = "video/detail/{$ARG_MEDIA_TYPE}/{$ARG_TMDB_ID}"
    const val VIDEO_CATEGORY = "video/category/{$ARG_CATEGORY_KEY}"
    const val VIDEO_SEARCH = "video/search"
    const val VIDEO_FAVORITES = "video/favorites"
    const val VIDEO_SETTINGS = "video/settings"
    const val VIDEO_PLAYER = "video/player"

    fun videoDetail(mediaType: MediaType, tmdbId: Int): String = "video/detail/${mediaType.key}/$tmdbId"

    fun videoCategory(category: VideoCategory): String = "video/category/${category.key}"

    /* ------------------------------ 音库子页面 ------------------------------ */

    const val ARG_AUDIO_KIND = "kind"
    const val ARG_AUDIO_ID = "id"
    const val AUDIO_PLAYER = "audio/player"
    const val AUDIO_SOURCES = "audio/sources"
    const val AUDIO_COLLECTION = "audio/collection/{$ARG_AUDIO_KIND}/{$ARG_AUDIO_ID}"
    const val AUDIO_LIST = "audio/list/{$ARG_AUDIO_KIND}"

    fun audioCollection(kind: String, id: String): String =
        "audio/collection/$kind/${android.net.Uri.encode(id)}"

    fun audioList(kind: String): String = "audio/list/$kind"
}