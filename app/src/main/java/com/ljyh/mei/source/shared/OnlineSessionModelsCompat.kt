package com.ljyh.mei.source.shared

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.ljyh.mei.source.api.SourceMembership

/*
 * Portions adapted from MeiloX (https://github.com/MeiloX/MeiloX), GPL-3.0-only.
 * Copyright (C) MeiloX contributors.
 * Adapted for Orbis (package/di/resource/bridge adjustments); distributed under GPL-3.0 terms.
 * See LICENSE-MEILOX-GPL3.txt and NOTICE-MEILOX.md in the repository root.
 */

enum class OnlineSessionKind { None, Web, Mobile, Other }
data class OnlineSessionState(val providerId: String, val authenticated: Boolean, val kind: OnlineSessionKind)

internal fun JsonObject.accountMembership(): SourceMembership? {
    val badge = get("membership")?.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return null
    fun text(key: String, limit: Int) = badge.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
        ?.asString?.trim()?.takeIf { it.isNotEmpty() && it.length <= limit }
    return SourceMembership(
        label = text("label", 64) ?: return null,
        iconUrl = text("iconUrl", 8192),
        dynamicIconUrl = text("dynamicIconUrl", 8192),
    )
}

internal fun JsonObject.accountNickname(key: String, maximum: Int): String {
    val name = featureText(key, optional = true, maximum = maximum) ?: invalidFeature()
    if (name.all { it in '\u0009'..'\u000D' || it == ' ' }) invalidFeature()
    return name
}
