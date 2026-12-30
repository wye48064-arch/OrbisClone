package com.wye.orbis.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.wye.orbis.data.audio.MusicLibraryStore
import com.wye.orbis.data.audio.MusicTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * 播放队列管理，移植并精简自 MeiloX/MeiloX 的 playback/PlaybackQueueManager.kt（Apache-2.0）：
 * - 保留「队列 + 当前项 + shuffle / repeat / 上一首 / 下一首 / 队列增删」的状态模型思路；
 * - 去掉多音源 SourceRouter、账号登录与跨平台 TrackRef，改为 Orbis 的 MusicTrack + 解析回调；
 * - 通过 [sessionPlayer] 向 Media3 MediaSession 暴露上一首/下一首命令，供通知栏与锁屏控制使用。
 */
@OptIn(UnstableApi::class)
class PlaybackQueueManager(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val resolveUrl: suspend (MusicTrack) -> Result<String>,
    private val libraryStore: MusicLibraryStore,
) : Player.Listener {

    private val _queue = MutableStateFlow<List<MusicTrack>>(emptyList())
    val queue: StateFlow<List<MusicTrack>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _currentTrack = MutableStateFlow<MusicTrack?>(null)
    val currentTrack: StateFlow<MusicTrack?> = _currentTrack.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _shuffleEnabled = MutableStateFlow(false)
    val shuffleEnabled: StateFlow<Boolean> = _shuffleEnabled.asStateFlow()

    private var playJob: Job? = null
    private val history = ArrayDeque<Int>()

    init {
        player.addListener(this)
    }

    fun playQueue(tracks: List<MusicTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        val index = startIndex.coerceIn(0, tracks.lastIndex)
        _queue.value = tracks
        _currentIndex.value = index
        history.clear()
        playAt(index)
    }

    private fun playAt(index: Int) {
        val tracks = _queue.value
        if (index !in tracks.indices) return
        val track = tracks[index]
        _currentIndex.value = index
        _currentTrack.value = track
        _error.value = null
        _isLoading.value = true
        playJob?.cancel()
        playJob = scope.launch {
            val result = runCatching { resolveUrl(track) }.getOrElse { Result.failure(it) }
            ensureActive()
            result.onSuccess { url ->
                _isLoading.value = false
                val item = MediaItem.Builder()
                    .setUri(url)
                    .setMediaId(track.id)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(track.title)
                            .setArtist(track.artist)
                            .setAlbumTitle(track.album.ifBlank { null })
                            .apply { track.coverUrl?.takeIf { it.isNotBlank() }?.let { setArtworkUri(Uri.parse(it)) } }
                            .build(),
                    )
                    .build()
                player.setMediaItem(item)
                player.prepare()
                player.play()
                runCatching { libraryStore.recordRecent(track) }
            }.onFailure { err ->
                _isLoading.value = false
                _isPlaying.value = false
                _error.value = err.message ?: "无法播放这首歌"
                player.stop()
                player.clearMediaItems()
            }
        }
    }

    fun pauseForTimer() {
        playJob?.cancel()
        _isLoading.value = false
        player.pause()
    }

    fun togglePlayPause() {
        val track = _currentTrack.value ?: return
        if (_error.value != null || player.mediaItemCount == 0) {
            if (_currentIndex.value >= 0) playAt(_currentIndex.value)
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        }
    }

    fun playNext(auto: Boolean = false) {
        val tracks = _queue.value
        if (tracks.isEmpty()) return
        val current = _currentIndex.value.coerceAtLeast(0)
        if (_shuffleEnabled.value && tracks.size > 1) {
            history.addLast(current)
            val next = Random.nextInt(tracks.size - 1).let { if (it >= current) it + 1 else it }
            playAt(next)
            return
        }
        val next = current + 1
        if (next < tracks.size) {
            playAt(next)
        } else if (_repeatMode.value == Player.REPEAT_MODE_ALL || !auto || tracks.size == 1) {
            playAt(0)
        } else {
            // 队列播完且未开启循环：停在末尾
            _isPlaying.value = false
        }
    }

    fun playPrevious() {
        val tracks = _queue.value
        if (tracks.isEmpty()) return
        if (player.currentPosition > 3_000L && player.mediaItemCount > 0) {
            player.seekTo(0L)
            return
        }
        val current = _currentIndex.value.coerceAtLeast(0)
        if (_shuffleEnabled.value && history.isNotEmpty()) {
            val prev = history.removeLast()
            if (prev in tracks.indices) {
                // 回退不写入历史
                _currentIndex.value = prev
                playAtInternal(prev)
                return
            }
        }
        val prev = if (current - 1 >= 0) current - 1 else tracks.lastIndex
        playAt(prev)
    }

    /** 历史回退/切歌统一入口：避免 playAt 修改 history */
    private fun playAtInternal(index: Int) {
        val currentHistory = history.toList()
        playAt(index)
        history.clear()
        history.addAll(currentHistory)
    }

    fun jumpTo(index: Int) {
        if (index !in _queue.value.indices) return
        val current = _currentIndex.value
        if (current in _queue.value.indices) history.addLast(current)
        playAt(index)
    }

    fun toggleShuffle() {
        _shuffleEnabled.value = !_shuffleEnabled.value
        history.clear()
    }

    fun cycleRepeatMode() {
        val next = when (_repeatMode.value) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        _repeatMode.value = next
        player.repeatMode = next
    }

    fun seekTo(positionMs: Long) {
        if (player.mediaItemCount > 0) {
            player.seekTo(positionMs.coerceAtLeast(0L))
        }
    }

    fun setVolume(volume: Float) {
        player.volume = volume.coerceIn(0f, 1f)
    }

    fun removeAt(index: Int) {
        val tracks = _queue.value.toMutableList()
        if (index !in tracks.indices) return
        val wasCurrent = index == _currentIndex.value
        tracks.removeAt(index)
        _queue.value = tracks
        if (tracks.isEmpty()) {
            clear()
            return
        }
        if (wasCurrent) {
            _currentIndex.value = index.coerceAtMost(tracks.lastIndex)
            playAt(_currentIndex.value)
        } else if (index < _currentIndex.value) {
            _currentIndex.value -= 1
        }
    }

    fun clear() {
        playJob?.cancel()
        history.clear()
        player.stop()
        player.clearMediaItems()
        _queue.value = emptyList()
        _currentIndex.value = -1
        _currentTrack.value = null
        _isPlaying.value = false
        _isLoading.value = false
        _error.value = null
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        _isPlaying.value = isPlaying
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_BUFFERING -> if (player.playWhenReady) _isLoading.value = true
            Player.STATE_READY, Player.STATE_ENDED, Player.STATE_IDLE -> _isLoading.value = false
        }
        if (playbackState == Player.STATE_ENDED && _repeatMode.value == Player.REPEAT_MODE_OFF) {
            playNext(auto = true)
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        _isPlaying.value = false
        _isLoading.value = false
        _error.value = "播放失败：${error.errorCodeName}"
    }

    /** 给 MediaSession 的代理：锁屏/通知栏的上一首、下一首改走队列切换 */
    val sessionPlayer: Player = object : ForwardingPlayer(player) {
        override fun getAvailableCommands(): Player.Commands {
            return super.getAvailableCommands().buildUpon()
                .add(Player.COMMAND_SEEK_TO_NEXT)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS)
                .add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .add(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .build()
        }

        override fun hasNextMediaItem(): Boolean = _queue.value.size > 1 || _repeatMode.value != Player.REPEAT_MODE_OFF
        override fun hasPreviousMediaItem(): Boolean = _queue.value.size > 1
        override fun seekToNext() = playNext(auto = false)
        override fun seekToPrevious() = playPrevious()
        override fun seekToNextMediaItem() = playNext(auto = false)
        override fun seekToPreviousMediaItem() = playPrevious()
    }
}
