package com.wye.orbis.ui.navigation

import android.net.Uri
import com.wye.orbis.data.video.MediaType
import com.wye.orbis.data.video.VideoBrief
import com.wye.orbis.data.video.VideoCategory

/** 非一级 Tab 的路由 */
object Routes {
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val CRASH_LOG = "settings/crash_log"
    const val ARG_GROUP_ID = "groupId"
    const val SETTINGS_GROUP = "settings/group/{$ARG_GROUP_ID}"

    fun settingsGroup(groupId: String): String = "settings/group/$groupId"

    /* ------------------------------ 影库子页面 ------------------------------ */

    const val ARG_MEDIA_TYPE = "mediaType"
    const val ARG_TMDB_ID = "tmdbId"
    const val ARG_SOURCE_ID = "sourceId"
    const val ARG_VOD_ID = "vodId"
    const val ARG_CATEGORY_KEY = "categoryKey"
    const val ARG_CATEGORY_ID = "categoryId"
    const val ARG_LIBRARY_TITLE = "title"

    const val VIDEO_DETAIL =
        "video/detail/{$ARG_MEDIA_TYPE}/{$ARG_TMDB_ID}?$ARG_SOURCE_ID={$ARG_SOURCE_ID}&$ARG_VOD_ID={$ARG_VOD_ID}"
    const val VIDEO_CATEGORY = "video/category/{$ARG_CATEGORY_KEY}"
    const val VIDEO_SEARCH = "video/search"
    const val VIDEO_FAVORITES = "video/favorites"
    const val VIDEO_SETTINGS = "video/settings"
    const val VIDEO_SOURCES = "video/sources"
    const val VIDEO_HISTORY = "video/history"
    const val VIDEO_LIBRARY =
        "video/library/{$ARG_SOURCE_ID}?$ARG_CATEGORY_ID={$ARG_CATEGORY_ID}&$ARG_LIBRARY_TITLE={$ARG_LIBRARY_TITLE}"
    const val VIDEO_PLAYER = "video/player"

    fun videoDetail(brief: VideoBrief): String =
        "video/detail/${brief.mediaType.key}/${brief.tmdbId}?sourceId=${Uri.encode(brief.sourceId)}&vodId=${Uri.encode(brief.vodId)}"

    fun videoDetail(mediaType: MediaType, tmdbId: Int, sourceId: String = "tmdb", vodId: String = ""): String =
        "video/detail/${mediaType.key}/$tmdbId?sourceId=${Uri.encode(sourceId)}&vodId=${Uri.encode(vodId)}"

    fun videoCategory(category: VideoCategory): String = "video/category/${category.key}"

    fun videoLibrary(sourceId: String, categoryId: String = "", title: String = ""): String =
        "video/library/${Uri.encode(sourceId)}?categoryId=${Uri.encode(categoryId)}&title=${Uri.encode(title)}"

    /* ------------------------------ 音库子页面 ------------------------------ */

    const val ARG_AUDIO_KIND = "kind"
    const val ARG_AUDIO_ID = "id"
    const val AUDIO_PLAYER = "audio/player"
    const val AUDIO_SOURCES = "audio/sources"
    const val AUDIO_COLLECTION = "audio/collection/{$ARG_AUDIO_KIND}/{$ARG_AUDIO_ID}"
    const val AUDIO_LIST = "audio/list/{$ARG_AUDIO_KIND}"

    /* ------------------------------ 书籍详情与阅读粒子路由 ------------------------------ */
    const val BOOK_DETAIL = "book/{id}"
    const val BOOK_DETAIL_AUTO = "book/{id}/auto"

    fun bookDetail(id: String, auto: Boolean = false): String =
        if (auto) "book/${Uri.encode(id)}/auto" else "book/${Uri.encode(id)}"

    fun audioCollection(kind: String, id: String): String =
        "audio/collection/$kind/${Uri.encode(id)}"

    fun audioList(kind: String): String = "audio/list/$kind"
}