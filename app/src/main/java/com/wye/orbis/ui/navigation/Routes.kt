package com.wye.orbis.ui.navigation

/** 非一级 Tab 的路由 */
object Routes {
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val ARG_GROUP_ID = "groupId"
    const val SETTINGS_GROUP = "settings/group/{$ARG_GROUP_ID}"

    fun settingsGroup(groupId: String): String = "settings/group/$groupId"
}