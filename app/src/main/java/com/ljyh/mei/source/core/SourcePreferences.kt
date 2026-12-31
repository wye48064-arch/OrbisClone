/*
 * Portions adapted from MeiloX (https://github.com/MeiloX/MeiloX), GPL-3.0-only.
 * Copyright (C) MeiloX contributors.
 * Adapted for Orbis (package/di/resource/bridge adjustments); distributed under GPL-3.0 terms.
 * See LICENSE-MEILOX-GPL3.txt and NOTICE-MEILOX.md in the repository root.
 */
package com.ljyh.mei.source.core

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.core.DataStore
import com.google.gson.Gson
import com.ljyh.mei.source.api.*
import com.ljyh.mei.utils.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class SourceSettings(
    val autoFallbackEnabled: Boolean = false,
    val preferOriginalProvider: Boolean = true,
    val fallbackOrder: List<String> = emptyList(),
    val preferredBrowseProvider: String = ProviderIds.NETEASE,
    val preferredSearchProvider: String = ProviderIds.NETEASE,
    val disabledTrackFallbacks: Set<String> = emptySet(),
    val manualMatches: Map<String, String> = emptyMap(),
    val allowAlternateVersions: Boolean = false,
)

class SourcePreferences internal constructor(private val store: DataStore<Preferences>) {
    constructor(context: Context) : this(context.dataStore)
    private val gson = Gson()
    private val key = stringPreferencesKey("source_settings_v1")
    @Volatile
    var latest: SourceSettings? = null
        private set

    fun seed(prefs: Preferences): SourceSettings = decode(prefs).also { latest = it }

    private fun decode(prefs: Preferences): SourceSettings =
        prefs[key]?.let { runCatching { gson.fromJson(it, SourceSettings::class.java) }.getOrNull() } ?: SourceSettings()

    val settings: Flow<SourceSettings> = store.data.map { prefs ->
        decode(prefs).also { latest = it }
    }
    suspend fun snapshot(): SourceSettings = settings.first()
    suspend fun update(transform: (SourceSettings) -> SourceSettings) {
        store.edit { prefs ->
            val old = prefs[key]?.let { runCatching { gson.fromJson(it, SourceSettings::class.java) }.getOrNull() } ?: SourceSettings()
            prefs[key] = gson.toJson(transform(old))
        }
    }
    suspend fun bind(origin: TrackRef, target: TrackRef) = update {
        it.copy(manualMatches = it.manualMatches + (TrackRefCodec.encode(origin) + "|" + target.providerId to TrackRefCodec.encode(target)))
    }
}
