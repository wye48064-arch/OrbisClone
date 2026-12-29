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

/**
 * 音库全局播放控制器：持有 ExoPlayer + PlaybackQueueManager，
 * UI、迷你播放条与 MediaSessionService 共用同一实例（挂在 AppContainer）。
 */
@OptIn(UnstableApi::class)
class MusicPlayback(
    private val context: Context,
    scope: CoroutineScope,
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
    )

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

    fun playQueue(tracks: List<MusicTrack>, startIndex: Int) {
        ensureService()
        queueManager.playQueue(tracks, startIndex)
    }

    fun playSingle(track: MusicTrack, queue: List<MusicTrack> = listOf(track)) {
        val index = queue.indexOfFirst { it.id == track.id }.let { if (it >= 0) it else 0 }
        playQueue(queue.ifEmpty { listOf(track) }, index)
    }
}