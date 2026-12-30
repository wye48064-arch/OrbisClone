package com.wye.orbis.playback

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 外部播放器调起：按常见播放器包名优先尝试（MX Player / VLC / mpv 等），
 * 都没有时退回系统选择器；一个可用的都没有就返回 false 由调用方提示并回退内置 ExoPlayer。
 */
object ExternalVideoPlayer {
    private val knownPlayers = listOf(
        "com.mxtech.videoplayer.ad",
        "com.mxtech.videoplayer.pro",
        "org.videolan.vlc",
        "is.xyz.mpv",
        "com.brouken.player",
        "org.courville.nova",
        "com.kmplayer",
    )

    fun launch(context: Context, url: String, title: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return false
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
        val pm = context.packageManager
        fun build(pkg: String?): Intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            putExtra(Intent.EXTRA_TITLE, title)
            putExtra("title", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (pkg != null) setPackage(pkg)
        }
        for (pkg in knownPlayers) {
            val intent = build(pkg)
            val resolved = runCatching { intent.resolveActivity(pm) }.getOrNull()
            if (resolved != null) {
                val ok = runCatching { context.startActivity(intent) }.isSuccess
                if (ok) return true
            }
        }
        val generic = build(null)
        val handlers = runCatching { pm.queryIntentActivities(generic, 0) }.getOrNull().orEmpty()
            .filter { it.activityInfo?.packageName != context.packageName }
        if (handlers.isEmpty()) return false
        return runCatching {
            val chooser = Intent.createChooser(generic, title).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.isSuccess
    }
}