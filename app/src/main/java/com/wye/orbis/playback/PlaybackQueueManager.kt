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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.random.Random

/** A queue of Orbis tracks. Resolve only the selected track, never persist resolved URLs. */
@OptIn(UnstableApi::class)
class PlaybackQueueManager(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val resolveUrl: suspend (MusicTrack) -> Result<String>,
    private val libraryStore: MusicLibraryStore,
    private val restartPrevious: () -> Boolean = { true },
) {
    private val songs = MutableStateFlow(emptyList<MusicTrack>())
    private val cursor = MutableStateFlow(-1)
    private val selected = MutableStateFlow<MusicTrack?>(null)
    private val playing = MutableStateFlow(false)
    private val busy = MutableStateFlow(false)
    private val failure = MutableStateFlow<String?>(null)
    private val repeat = MutableStateFlow(Player.REPEAT_MODE_OFF)
    private val shuffle = MutableStateFlow(false)
    val queue = songs.asStateFlow()
    val currentIndex = cursor.asStateFlow()
    val currentTrack = selected.asStateFlow()
    val isPlaying = playing.asStateFlow()
    val isLoading = busy.asStateFlow()
    val error = failure.asStateFlow()
    val repeatMode = repeat.asStateFlow()
    val shuffleEnabled = shuffle.asStateFlow()

    private val previousIds = ArrayDeque<String>()
    private var pending: Job? = null
    private var checkpointJob: Job? = null
    private var autoStart = false

    private fun checkpoint() {
        val item = runCatching { player.currentMediaItem }.getOrNull() ?: return
        val progress = runCatching { if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition }.getOrDefault(0L)
        scope.launch {
            try { libraryStore.savePosition(item.mediaId, progress) }
            catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
            catch (_: Throwable) { }
        }
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing.value = isPlaying
                checkpointJob?.cancel()
                if (!isPlaying) return checkpoint()
                val song = selected.value ?: return
                scope.launch {
                    try { libraryStore.recordRecent(song) }
                    catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                    catch (_: Throwable) { }
                }
                checkpointJob = scope.launch {
                    while (player.isPlaying) {
                        kotlinx.coroutines.delay(5000)
                        checkpoint()
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                busy.value = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_ENDED) {
                    checkpoint()
                    playNext(auto = true)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                failure.value = if (selected.value?.sourceId == com.wye.netease.NetEase.ID)
                    "网易云播放中断，请重试以刷新播放地址" else "播放失败（${error.errorCodeName}）"
                busy.value = false
            }
        })
    }

    fun playQueue(tracks: List<MusicTrack>, startIndex: Int = 0, resumeMs: Long = 0L) {
        if (tracks.isEmpty()) return
        previousIds.clear()
        songs.value = tracks.toList()
        load(startIndex.coerceIn(tracks.indices), resumeMs)
    }

    private fun unload() {
        pending?.cancel()
        checkpoint()
        player.pause()
        player.clearMediaItems()
        failure.value = null
        busy.value = false
    }

    private fun load(index: Int, resumeMs: Long = 0L) {
        val song = songs.value.getOrNull(index) ?: return
        unload()
        cursor.value = index
        selected.value = song
        busy.value = true
        autoStart = true
        pending = scope.launch {
            try {
                val url = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { resolveUrl(song).getOrThrow() }
                ensureActive()
                val tags = MediaMetadata.Builder().setTitle(song.title).setArtist(song.artist).setAlbumTitle(song.album)
                song.coverUrl?.let { tags.setArtworkUri(Uri.parse(it)) }
                val media = MediaItem.Builder().setMediaId(song.id).setMediaMetadata(tags.build()).setUri(url).build()
                player.setMediaItem(media, resumeMs.coerceAtLeast(0))
                player.playWhenReady = autoStart
                player.prepare()
            } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
                // 注意：TimeoutCancellationException 是 CancellationException 子类，若被下面的 CancellationException 先捕获并抛回，
                // 外层协程会静默取消，busy.value 永久停在 true（一直转圈）。超时必须先于普通取消处理。
                if (kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == false) throw timeout
                busy.value = false
                failure.value = "获取播放地址超时，请检查网络或切换音源后重试"
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: com.wye.netease.NetEase.SourceError) {
                busy.value = false
                failure.value = error.message
            } catch (_: Throwable) {
                busy.value = false
                failure.value = "无法播放，请检查文件权限或音源"
            }
        }
    }

    fun togglePlayPause() {
        when {
            selected.value == null -> return
            failure.value != null -> load(cursor.value, player.currentPosition.coerceAtLeast(0L))
            player.mediaItemCount == 0 -> autoStart = !autoStart
            player.playWhenReady && player.playbackState != Player.STATE_ENDED -> player.pause()
            else -> {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0L)
                player.play()
            }
        }
    }

    fun pauseForTimer() {
        autoStart = false
        player.pause()
    }

    fun playNext(auto: Boolean = false) {
        val count = songs.value.size
        if (count == 0) return
        val next = cursor.value + 1
        when {
            shuffle.value && count > 1 -> jumpTo((cursor.value + Random.nextInt(1, count)) % count)
            next < count -> load(next)
            !auto || repeat.value == Player.REPEAT_MODE_ALL -> load(0)
        }
    }

    fun playPrevious() {
        if (songs.value.isEmpty()) return
        if (restartPrevious() && player.currentPosition > 3000) return seekTo(0L)
        val prior = previousIds.removeLastOrNull()
        val index = songs.value.indexOfFirst { it.id == prior }
        load(if (index >= 0) index else Math.floorMod(cursor.value - 1, songs.value.size))
    }

    fun jumpTo(index: Int) {
        if (index !in songs.value.indices) return
        if (shuffle.value) selected.value?.let { previousIds.addLast(it.id) }
        if (previousIds.size > 100) previousIds.removeFirst()
        load(index)
    }

    fun enqueue(track: MusicTrack): Boolean {
        if (songs.value.drop(cursor.value + 1).any { it.id == track.id }) return false
        songs.value = songs.value + track
        return true
    }

    fun toggleShuffle() {
        previousIds.clear()
        shuffle.value = !shuffle.value
    }

    fun cycleRepeatMode() {
        setRepeatMode(when (repeat.value) {
            Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_ALL
        })
    }

    fun setRepeatMode(mode: Int) {
        require(mode in Player.REPEAT_MODE_OFF..Player.REPEAT_MODE_ALL)
        repeat.value = mode
        // ExoPlayer sees only one resolved item. Repeat-all must advance through the Orbis queue.
        player.repeatMode = if (repeat.value == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun removeAt(index: Int) {
        if (index !in songs.value.indices) return
        songs.value = songs.value.filterIndexed { i, _ -> i != index }
        when {
            songs.value.isEmpty() -> clear()
            cursor.value == index -> load(index.coerceAtMost(songs.value.lastIndex))
            cursor.value > index -> cursor.value--
        }
    }

    fun clear() {
        unload()
        selected.value = null
        cursor.value = -1
        songs.value = emptyList()
        previousIds.clear()
    }

    fun seekTo(positionMs: Long) {
        if (player.currentMediaItem == null) return
        player.seekTo(positionMs.coerceAtLeast(0))
        if (!player.isPlaying) checkpoint()
    }

    fun setVolume(volume: Float) { player.volume = volume.coerceIn(0f, 1f) }

    val sessionPlayer: Player = object : ForwardingPlayer(player) {
        override fun getAvailableCommands() = super.getAvailableCommands().buildUpon().addAll(
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_NEXT
        ).build()
        override fun hasPreviousMediaItem() = songs.value.isNotEmpty()
        override fun hasNextMediaItem() = songs.value.isNotEmpty()
        override fun seekToNext() = playNext()
        override fun seekToNextMediaItem() = playNext()
        override fun seekToPrevious() = playPrevious()
        override fun seekToPreviousMediaItem() = playPrevious()
    }
}
