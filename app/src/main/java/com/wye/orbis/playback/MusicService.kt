package com.wye.orbis.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.wye.orbis.MainActivity
import com.wye.orbis.OrbisApplication

/**
 * Media3 后台播放服务：给通知栏 / 锁屏 / 系统媒体控制提供 MediaSession。
 * 会话的 Player 使用 PlaybackQueueManager.sessionPlayer，因此锁屏切歌同样走队列逻辑。
 */
@UnstableApi
class MusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as? OrbisApplication
        val container = app?.let { runCatching { it.container }.getOrNull() }
        if (container == null) {
            stopSelf()
            return
        }
        val playback = container.musicPlayback
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        mediaSession = runCatching {
            MediaSession.Builder(this, playback.sessionPlayer)
                .setId("orbis_music")
                .setSessionActivity(openApp)
                .build()
        }.getOrNull()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player: Player? = mediaSession?.player
        if (player == null || !player.playWhenReady || player.playbackState == Player.STATE_ENDED) {
            stopSelf()
        } else {
            super.onTaskRemoved(rootIntent)
        }
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}