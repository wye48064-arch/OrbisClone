package com.ljyh.mei.utils

/*
 * Portions adapted from MeiloX (https://github.com/MeiloX/MeiloX), GPL-3.0-only.
 * Copyright (C) MeiloX contributors.
 * Adapted for Orbis (package/di/resource/bridge adjustments); distributed under GPL-3.0 terms.
 * See LICENSE-MEILOX-GPL3.txt and NOTICE-MEILOX.md in the repository root.
 */

internal fun playlistCoverWithoutOverlays(cover: String): String {
    var changed = false
    val operations = cover.split(Regex("(?i)%7c|\\|"))
    val artwork = operations.mapIndexedNotNull { index, operation ->
        val queryStart = if (index == 0) operation.indexOf('?') else -1
        val processor = if (index == 0) {
            if (queryStart < 0) return@mapIndexedNotNull operation
            operation.substring(queryStart + 1)
        } else operation
        val parameters = processor.split('&')
        val watermark = parameters.indexOfFirst {
            it.substringBefore('=').equals("watermark", ignoreCase = true)
        }
        if (watermark < 0) return@mapIndexedNotNull operation
        changed = true
        if (index > 0) return@mapIndexedNotNull null
        val retained = parameters.take(watermark).joinToString("&")
        operation.substring(0, queryStart) + if (retained.isEmpty()) "" else "?$retained"
    }
    return if (changed) artwork.joinToString("%7C") else cover
}
