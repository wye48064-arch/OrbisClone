package com.wye.orbis.playback

import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.wye.orbis.data.audio.MusicLibraryStore
import com.wye.orbis.data.audio.MusicRepository
import com.wye.orbis.data.audio.MusicTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 音库全局播放控制器：持有 ExoPlayer + PlaybackQueueManager，
 * UI、迷你播放条与 MediaSessionService 共用同一实例（挂在 AppContainer）。
 */
@OptIn(UnstableApi::class)
class MusicPlayback(
    private val context: Context,
    private val scope: CoroutineScope,
    repository: MusicRepository,
    libraryStore: MusicLibraryStore,
) {
    val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    val queueManager: PlaybackQueueManager = PlaybackQueueManager(
        player = player,
        scope = scope,
        resolveUrl = { track -> repository.resolvePlayUrl(track) },
        libraryStore = libraryStore,
        restartPrevious = { context.getSharedPreferences("appearance", 0).getBoolean("restartPrevious", true) },
    )

    private var sleepTimer: Job? = null
    private val remaining = MutableStateFlow(0)
    val sleepMinutes = remaining.asStateFlow()

    fun setSleepTimer(minutes: Int) {
        sleepTimer?.cancel()
        remaining.value = minutes
        if (minutes <= 0) return
        sleepTimer = scope.launch {
            val deadline = android.os.SystemClock.elapsedRealtime() + minutes * 60_000L
            while (remaining.value > 0) {
                delay(1_000)
                val left = (deadline - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                remaining.value = ((left + 59_999) / 60_000).toInt()
            }
            queueManager.pauseForTimer()
        }
    }

    val sessionPlayer get() = queueManager.sessionPlayer

    @Volatile
    private var serviceRequested = false

    private fun ensureService() {
        if (serviceRequested) return
        serviceRequested = true
        runCatching {
            context.applicationContext.startService(Intent(context.applicationContext, MusicService::class.java))
        }
    }

    fun playQueue(tracks: List<MusicTrack>, startIndex: Int, resumeMs: Long = 0L) {
        ensureService()
        queueManager.playQueue(tracks, startIndex, resumeMs)
    }

    fun playSingle(track: MusicTrack, queue: List<MusicTrack> = listOf(track)) {
        val index = queue.indexOfFirst { it.id == track.id }.let { if (it >= 0) it else 0 }
        playQueue(queue.ifEmpty { listOf(track) }, index)
    }
}
