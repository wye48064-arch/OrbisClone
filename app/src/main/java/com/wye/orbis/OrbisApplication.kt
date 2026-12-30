package com.wye.orbis

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Process
import android.util.Log
import com.wye.orbis.data.audio.MusicLibraryStore
import com.wye.orbis.data.audio.MusicRepository
import com.wye.orbis.data.audio.MusicSourceStore
import com.wye.orbis.data.video.NoOpVideoSourceResolver
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.VideoCmsRepository
import com.wye.orbis.data.video.VideoLibraryStore
import com.wye.orbis.data.video.VideoMetadataEnricher
import com.wye.orbis.data.video.VideoRepository
import com.wye.orbis.data.video.VideoSettingsStore
import com.wye.orbis.data.video.VideoSourceResolver
import com.wye.orbis.data.video.VideoSourceStore
import com.wye.orbis.playback.MusicPlayback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class OrbisApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        // 崩溃展示页跑在 :crash 独立进程，这个进程里不做任何初始化
        if (currentProcessName()?.endsWith(":crash") == true) return

        installCrashHandler()
        try {
            container = AppContainer(this)
        } catch (t: Throwable) {
            showCrashAndExit(t)
        }
    }

    private fun installCrashHandler() {
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            saveCrashLog(throwable)
            launchCrashScreen(throwable)
            Process.killProcess(Process.myPid())
            kotlin.system.exitProcess(10)
        }
    }

    private fun showCrashAndExit(t: Throwable) {
        saveCrashLog(t)
        launchCrashScreen(t)
        try {
            Thread.sleep(800)
        } catch (_: InterruptedException) {
        }
        Process.killProcess(Process.myPid())
    }

    private fun saveCrashLog(t: Throwable) {
        try {
            File(filesDir, "crash_last.txt").writeText(Log.getStackTraceString(t))
        } catch (_: Throwable) {
        }
    }

    private fun launchCrashScreen(t: Throwable) {
        try {
            val intent = Intent(this, CrashActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                )
                putExtra(CrashActivity.EXTRA_STACK, Log.getStackTraceString(t))
            }
            startActivity(intent)
            Thread.sleep(500)
        } catch (_: Throwable) {
        }
    }

    private fun currentProcessName(): String? = try {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            null
        }
    } catch (_: Throwable) {
        null
    }
}

/** 全应用共享依赖（影库：数据源设置 / 本地进度收藏 / TMDB 仓库 / 影视源占位 / 播放传参） */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    /** 离开页面后仍需落盘的收尾写操作（如播放页退出时保存进度） */
    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val videoSettingsStore: VideoSettingsStore = VideoSettingsStore(appContext)
    val videoLibraryStore: VideoLibraryStore = VideoLibraryStore(appContext)
    val videoSourceStore: VideoSourceStore = VideoSourceStore(appContext)
    val videoRepository: VideoRepository = VideoRepository(appContext, videoSettingsStore, okHttpClient)
    val videoMetadataEnricher: VideoMetadataEnricher = VideoMetadataEnricher(appContext, videoRepository, okHttpClient)
    val videoCmsRepository: VideoCmsRepository = VideoCmsRepository(okHttpClient)

    /** 影视源解析接口占位：目前不接任何片源，返回 null */
    val videoSourceResolver: VideoSourceResolver = NoOpVideoSourceResolver()

    /** 音库：用户导入音源 / 本地记录 / 仓库 / 全局播放器（ExoPlayer + 队列 + MediaSession） */
    val musicSourceStore: MusicSourceStore = MusicSourceStore(appContext)
    val musicLibraryStore: MusicLibraryStore = MusicLibraryStore(appContext)
    val musicRepository: MusicRepository = MusicRepository(musicSourceStore, okHttpClient)
    private var musicPlaybackInstance: MusicPlayback? = null
    val musicPlayback: MusicPlayback
        get() = musicPlaybackInstance ?: synchronized(this) {
            musicPlaybackInstance ?: MusicPlayback(appContext, applicationScope, musicRepository, musicLibraryStore)
                .also { musicPlaybackInstance = it }
        }

    /** 未进入音库/未开始播放前不提前创建 ExoPlayer；全局迷你条用这个读取已初始化的实例 */
    fun currentMusicPlayback(): MusicPlayback? = musicPlaybackInstance

    /** 详情页 / 继续观看 -> 播放页的一次性传参 */
    var pendingPlayback: PlaybackRequest? = null
}