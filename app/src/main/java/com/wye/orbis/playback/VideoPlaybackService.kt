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
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import com.wye.orbis.CrashLogger
import com.wye.orbis.MainActivity
import com.wye.orbis.R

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

@OptIn(UnstableApi::class)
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
            // API 37 AVD 的 goldfish H.264 解码器会在首帧失败。实体设备保留 Media3 默认顺序。
            val renderers = DefaultRenderersFactory(context.applicationContext)
                .setEnableDecoderFallback(true)
                .setMediaCodecSelector { type, secure, tunneling ->
                    MediaCodecSelector.DEFAULT.getDecoderInfos(type, secure, tunneling)
                        .sortedBy { it.name == "c2.goldfish.h264.decoder" }
                }
            val exo = ExoPlayer.Builder(context.applicationContext, renderers)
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
 *
 * 注意：这个服务只是后台增强能力，任何初始化/通知/权限异常都必须在这里吞掉并 stopSelf，
 * 绝不能把异常抛回主线程拖垮正在进行的播放页（服务起不来就降级为无通知播放）。
 */
@OptIn(UnstableApi::class)
class VideoPlaybackService : Service() {

    private var mediaSession: MediaSession? = null
    private var playerListener: Player.Listener? = null
    private var failed = false
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        // 服务只是后台增强能力：初始化任一步失败都立即 stopSelf 降级无通知播放，绝不拖垮进程
        val initResult = runCatching {
            createChannel()
            mediaSession = MediaSession(this, "OrbisVideo").apply {
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() { runCatching { VideoPlaybackHolder.player?.play() } }
                    override fun onPause() { runCatching { VideoPlaybackHolder.player?.pause() } }
                    override fun onSkipToNext() { runCatching { VideoPlaybackHolder.onNext?.invoke() } }
                    override fun onSkipToPrevious() { runCatching { VideoPlaybackHolder.onPrev?.invoke() } }
                    override fun onSeekTo(pos: Long) { runCatching { VideoPlaybackHolder.player?.seekTo(pos) } }
                    override fun onStop() { runCatching { VideoPlaybackHolder.player?.pause() } }
                })
                isActive = true
            }
            val p = VideoPlaybackHolder.ensure(applicationContext)
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) = updateNotificationSafe()
                override fun onPlaybackStateChanged(playbackState: Int) = updateNotificationSafe()
                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) = updateNotificationSafe()
            }
            playerListener = listener
            p.addListener(listener)
        }
        initResult.onFailure { Log.w(TAG, "service init failed", it) }
        if (initResult.isFailure) {
            failed = true
            runCatching { CrashLogger.recordPlaybackBreadcrumb(applicationContext, "服务初始化失败（已降级）") }
            runCatching { stopSelf() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (failed) {
            runCatching { stopSelf() }
            return START_NOT_STICKY
        }
        return try {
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
            val notification = runCatching { buildNotification() }
                .onFailure { Log.w(TAG, "buildNotification failed", it) }
                .getOrNull()
            if (notification == null || !startForegroundSafely(notification)) {
                failed = true
                runCatching { CrashLogger.recordPlaybackBreadcrumb(applicationContext, "前台服务启动失败（已降级）") }
                runCatching { stopSelf() }
                return START_NOT_STICKY
            }
            CrashLogger.recordPlaybackBreadcrumb(applicationContext, "服务已启动")
            updateSessionSafe()
            START_STICKY
        } catch (t: Throwable) {
            Log.w(TAG, "onStartCommand failed", t)
            failed = true
            runCatching { CrashLogger.recordPlaybackBreadcrumb(applicationContext, "服务启动异常（已降级）") }
            runCatching { stopSelf() }
            START_NOT_STICKY
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        runCatching { playerListener?.let { VideoPlaybackHolder.player?.removeListener(it) } }
        playerListener = null
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
        if (foregroundStarted) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            foregroundStarted = false
        }
        super.onDestroy()
    }

    private fun updateNotificationSafe() {
        if (failed) return
        runCatching {
            if (VideoPlaybackHolder.player == null) return
            val n = buildNotification()
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, n)
        }.onFailure { Log.w(TAG, "updateNotification failed", it) }
        updateSessionSafe()
    }

    private fun updateSessionSafe() {
        runCatching { updateSession() }.onFailure { Log.w(TAG, "updateSession failed", it) }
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
        val launch = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val builder = Notification.Builder(this, CHANNEL_ID)
            // 必须使用应用自身包内的资源：framework 的 android.R.drawable 会被系统当成本应用资源解析，
            // 在部分 Android 14/15 机型上会导致 BadNotification / startForeground 直接抛异常闪退
            .setSmallIcon(R.drawable.ic_video_stat)
            .setContentTitle(VideoPlaybackHolder.title.ifBlank { "正在播放" })
            .setContentText(VideoPlaybackHolder.subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    launch,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
        val prev = action(ACTION_PREV, R.drawable.ic_video_prev, "上一集")
        val toggle = action(
            ACTION_TOGGLE,
            if (playing) R.drawable.ic_video_pause else R.drawable.ic_video_play,
            if (playing) "暂停" else "播放",
        )
        val next = action(ACTION_NEXT, R.drawable.ic_video_next, "下一集")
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
        val pi = PendingIntent.getService(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Action.Builder(Icon.createWithResource(this, iconRes), title, pi).build()
    }

    private fun startForegroundSafely(notification: Notification): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            foregroundStarted = true
            true
        }.onFailure { Log.w(TAG, "startForeground failed", it) }.getOrDefault(false)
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
        private const val TAG = "OrbisVideoService"
        private const val CHANNEL_ID = "orbis_video_playback"
        private const val NOTIFICATION_ID = 2201
        private const val ACTION_TOGGLE = "com.wye.orbis.video.TOGGLE"
        private const val ACTION_NEXT = "com.wye.orbis.video.NEXT"
        private const val ACTION_PREV = "com.wye.orbis.video.PREV"
        private const val ACTION_STOP = "com.wye.orbis.video.STOP"

        fun start(context: Context): Boolean = runCatching {
                context.startForegroundService(Intent(context.applicationContext, VideoPlaybackService::class.java))
                true
            }.onFailure { Log.w(TAG, "start service failed", it) }.getOrDefault(false)

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context.applicationContext, VideoPlaybackService::class.java)) }
        }
    }
}
