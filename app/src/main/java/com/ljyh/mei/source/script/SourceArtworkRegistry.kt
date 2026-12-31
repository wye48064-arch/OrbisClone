/*
 * Portions adapted from MeiloX (https://github.com/MeiloX/MeiloX), GPL-3.0-only.
 * Copyright (C) MeiloX contributors.
 * Adapted for Orbis (package/di/resource/bridge adjustments); distributed under GPL-3.0 terms.
 * See LICENSE-MEILOX-GPL3.txt and NOTICE-MEILOX.md in the repository root.
 */
package com.ljyh.mei.source.script

import com.ljyh.mei.source.api.SourceErrorCode
import com.ljyh.mei.source.api.SourceException
import com.ljyh.mei.source.api.TrackRef
import java.security.MessageDigest

/**
 * Artwork token registry ported from MeiloX; Coil3 interceptor removed for Orbis (Coil2 bridge resolves via [resolve]).
 */
object SourceArtworkRegistry {
    private const val PREFIX = "meisource-artwork:"
    @Volatile private var durable: SourceArtworkStore? = null
    internal fun attach(store: SourceArtworkStore) { durable = store }
    internal fun isLegacy(value: String) = value.startsWith(PREFIX)
    private val entries = object : LinkedHashMap<String, suspend () -> String>(128, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, suspend () -> String>?) = size > 4096
    }

    internal fun register(namespace: String, url: String, load: suspend () -> String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest((namespace + "\n" + url).toByteArray())
            .joinToString("") { "%02x".format(it) }
        val key = PREFIX + digest
        synchronized(entries) { entries[key] = load }
        return key
    }

    internal fun owns(value: String) = isLegacy(value) || durable?.owns(value) == true
    internal suspend fun needsMetadataRefresh(value: String): Boolean {
        if (isLegacy(value)) return synchronized(entries) { value !in entries }
        return durable?.needsMetadataRefresh(value) == true
    }
    internal suspend fun resolve(value: String, trackRef: TrackRef? = null): String {
        if (!isLegacy(value)) return durable?.resolve(value, trackRef) ?: throw SourceException(SourceErrorCode.MISSING_PROVIDER)
        val loader = synchronized(entries) { entries[value] } ?: throw SourceException(SourceErrorCode.MISSING_PROVIDER)
        return loader()
    }

    /** Coil2 interceptor: resolves plugin artwork handles/tokens to cached local files off the main thread. */
    val interceptor = coil.intercept.Interceptor { chain ->
        val data = chain.request.data?.toString().orEmpty()
        if (owns(data)) {
            val resolved = runCatching { resolve(data) }.getOrNull()
            if (!resolved.isNullOrBlank()) chain.proceed(chain.request.newBuilder().data(resolved).build())
            else chain.proceed(chain.request)
        } else chain.proceed(chain.request)
    }
}
