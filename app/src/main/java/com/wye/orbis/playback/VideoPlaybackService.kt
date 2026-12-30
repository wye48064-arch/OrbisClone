package com.wye.orbis.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.wye.orbis.OrbisApplication

/**
 * 影视播放器全局持有者：供播放页 ViewModel 与后台/画中画通知服务共享同一个 ExoPlayer，
 * 避免服务与页面各自持有一份播放器导致声音重叠或进度丢失。
 */
@OptIn(UnstableApi::class)
/** Activity 与播放页共享的画中画状态 / 用户离页提示回调（用于 Android 12+ 及时进入 PiP） */
object PipController {
    var inPip by androidx.compose.runtime.mutableStateOf(false)
    var onUserLeaveHint: (() -> Unit)? = null
}

object VideoPlaybackHolder {
    @Volatile
    var player: ExoPlayer? = null
        private set

    /** 通知栏「下一集 / 上一集」回调，由播放页 ViewModel 注册 */
    var onNext: (() -> Unit)? = null
    var onPrev: (() -> Unit)? = null

    /** 当前播放信息（写入系统媒体会话/通知） */
    var title: String = ""
    var subtitle: String = ""

    fun ensure(context: Context): ExoPlayer {
        player?.let { return it }
        synchronized(this) {
            player?.let { return it }
            val exo = ExoPlayer.Builder(context.applicationContext)
                .setAudioAttributes(AudioAttributes.DEFAULT, true)
                .build()
            player = exo
            return exo
        }
    }

    fun release() {
        synchronized(this) {
            onNext = null
            onPrev = null
            title = ""
            subtitle = ""
            runCatching { player?.release() }
            player = null
        }
    }
}

/**
 * 影视后台播放/画中画辅助服务：
 * 前台通知 + 系统 MediaSession，支持通知栏/锁屏 播放暂停、上一集、下一集、拖动进度，
 * 用于「听视频」后台模式与画中画场景，不触碰音库 MusicService。
 */
@OptIn(UnstableApi::class)
class VideoPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private var playerListener: Player.Listener? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        mediaSession = MediaSession(this, "OrbisVideo").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { VideoPlaybackHolder.player?.play() }
                override fun onPause() { VideoPlaybackHolder.player?.pause() }
                override fun onSkipToNext() { VideoPlaybackHolder.onNext?.invoke() }
                override fun onSkipToPrevious() { VideoPlaybackHolder.onPrev?.invoke() }
                override fun onSeekTo(pos: Long) { VideoPlaybackHolder.player?.seekTo(pos) }
                override fun onStop() { VideoPlaybackHolder.player?.pause() }
            })
            isActive = true
        }
        val p = VideoPlaybackHolder.ensure(applicationContext)
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = updateNotification()
            override fun onPlaybackStateChanged(playbackState: Int) = updateNotification()
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = updateNotification()
        }
        playerListener = listener
        p.addListener(listener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val p = VideoPlaybackHolder.player ?: VideoPlaybackHolder.ensure(applicationContext)
        when (intent?.action) {
            ACTION_TOGGLE -> if (p.isPlaying) p.pause() else p.play()
            ACTION_NEXT -> VideoPlaybackHolder.onNext?.invoke()
            ACTION_PREV -> VideoPlaybackHolder.onPrev?.invoke()
            ACTION_STOP -> {
                p.pause()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        startForegroundCompat(buildNotification())
        updateSession()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        playerListener?.let { VideoPlaybackHolder.player?.removeListener(it) }
        playerListener = null
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    private fun updateNotification() {
        if (VideoPlaybackHolder.player == null) return
        val n = buildNotification()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching { nm.notify(NOTIFICATION_ID, n) }
        updateSession()
    }

    private fun updateSession() {
        val session = mediaSession ?: return
        val p = VideoPlaybackHolder.player ?: return
        val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L
        val state = when {
            p.isPlaying -> PlaybackState.STATE_PLAYING
            p.playbackState == Player.STATE_BUFFERING && p.playWhenReady -> PlaybackState.STATE_BUFFERING
            p.playbackState == Player.STATE_ENDED -> PlaybackState.STATE_STOPPED
            else -> PlaybackState.STATE_PAUSED
        }
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, p.currentPosition.coerceAtLeast(0L), p.playbackParameters.speed)
                .build(),
        )
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, VideoPlaybackHolder.title.ifBlank { "Orbis 影视" })
                .putString(MediaMetadata.METADATA_KEY_ARTIST, VideoPlaybackHolder.subtitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
                .build(),
        )
    }

    private fun buildNotification(): Notification {
        val p = VideoPlaybackHolder.player
        val playing = p?.isPlaying == true
        val session = mediaSession
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(VideoPlaybackHolder.title.ifBlank { "正在播放" })
            .setContentText(VideoPlaybackHolder.subtitle)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(
                packageManager.getLaunchIntentForPackage(packageName)?.let {
                    PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                },
            )
        val prev = action(ACTION_PREV, android.R.drawable.ic_media_previous, "上一集")
        val toggle = action(ACTION_TOGGLE, if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play, if (playing) "暂停" else "播放")
        val next = action(ACTION_NEXT, android.R.drawable.ic_media_next, "下一集")
        builder.addAction(prev).addAction(toggle).addAction(next)
        if (session != null) {
            builder.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        }
        return builder.build()
    }

    private fun action(action: String, iconRes: Int, title: String): Notification.Action {
        val intent = Intent(this, VideoPlaybackService::class.java).setAction(action)
        val pi = PendingIntent.getService(this, action.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(Icon.createWithResource(this, iconRes), title, pi).build()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "影视播放", NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
            )
        }
    }

    companion object {
        private const val CHANNEL_ID = "orbis_video_playback"
        private const val NOTIFICATION_ID = 2201
        private const val ACTION_TOGGLE = "com.wye.orbis.video.TOGGLE"
        private const val ACTION_NEXT = "com.wye.orbis.video.NEXT"
        private const val ACTION_PREV = "com.wye.orbis.video.PREV"
        private const val ACTION_STOP = "com.wye.orbis.video.STOP"

        fun start(context: Context) {
            runCatching {
                context.startForegroundService(Intent(context.applicationContext, VideoPlaybackService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context.applicationContext, VideoPlaybackService::class.java)) }
        }
    }
}