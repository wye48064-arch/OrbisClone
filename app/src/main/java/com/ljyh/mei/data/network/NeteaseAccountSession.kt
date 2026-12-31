/*
 * Portions adapted from MeiloX (https://github.com/MeiloX/MeiloX), GPL-3.0-only.
 * Copyright (C) MeiloX contributors.
 * Adapted for Orbis (package/di/resource/bridge adjustments); distributed under GPL-3.0 terms.
 * See LICENSE-MEILOX-GPL3.txt and NOTICE-MEILOX.md in the repository root.
 */
package com.ljyh.mei.data.network

import androidx.datastore.preferences.core.Preferences
import com.ljyh.mei.constants.CookieKey
import com.ljyh.mei.constants.NeteaseSessionTypeKey
import com.ljyh.mei.constants.NeteaseUrsAppIdKey
import com.ljyh.mei.constants.NeteaseWebSessionNoticeDismissedKey

enum class NeteaseSessionType { None, Web, Mobile }

/** Older mobile builds stored URS_APPID before an explicit session type existed. */
fun Preferences.neteaseSessionType(): NeteaseSessionType = when {
    this[CookieKey].isNullOrBlank() -> NeteaseSessionType.None
    this[NeteaseSessionTypeKey] == NeteaseSessionType.Web.name -> NeteaseSessionType.Web
    this[NeteaseSessionTypeKey] == NeteaseSessionType.Mobile.name -> NeteaseSessionType.Mobile
    this[NeteaseSessionTypeKey] == null && !this[NeteaseUrsAppIdKey].isNullOrBlank() -> NeteaseSessionType.Mobile
    else -> NeteaseSessionType.Web
}

fun Preferences.shouldExplainLegacyWebSession(): Boolean =
    neteaseSessionType() == NeteaseSessionType.Web &&
        this[NeteaseSessionTypeKey] == null &&
        this[NeteaseWebSessionNoticeDismissedKey] != true
