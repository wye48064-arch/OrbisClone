package com.wye.orbis

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Process
import android.os.SystemClock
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
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class OrbisApplication : Application(), coil.ImageLoaderFactory {
    override fun newImageLoader(): coil.ImageLoader = coil.ImageLoader.Builder(this)
        .components { add(com.ljyh.mei.source.script.SourceArtworkRegistry.interceptor) }
        .build()
    lateinit var container: AppContainer
        private set

    private var previousCrashHandler: Thread.UncaughtExceptionHandler? = null
    private var crashHandlerInstalled = false
    private val handlingCrash = AtomicBoolean(false)

    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)
        // QuickJS 隔离沙箱进程（isolatedProcess）：绝不装崩溃页、绝不初始化宿主容器或 WebView 后缀
        if (isSourceSandboxProcess()) return
        // 最早时机装崩溃处理器：Application.onCreate / ContentProvider / 播放器原生初始化前就能兜住
        if (!isCrashProcess() && !getProcessName().endsWith(":netease")) {
            installCrashHandler()
        }
    }

    override fun onCreate() {
        super.onCreate()
        // QuickJS 隔离沙箱进程：不读取宿主文件、不弹 Activity，直接返回
        if (isSourceSandboxProcess()) return
        // 崩溃展示页跑在 :crash 独立进程，这个进程里不做任何初始化
        if (isCrashProcess()) return
        if (getProcessName().endsWith(":netease")) {
            android.webkit.WebView.setDataDirectorySuffix("netease")
            return
        }

        // 上次进程如果死在播放中途且没留下 Java 堆栈，补一条「疑似原生崩溃」记录
        runCatching { CrashLogger.inspectPreviousSession(this) }

        try {
            container = AppContainer(this)
        } catch (t: Throwable) {
            handleFatalCrash(Thread.currentThread(), t, "启动初始化异常", handToPrevious = false)
        }
    }

    private fun installCrashHandler() {
        if (crashHandlerInstalled) return
        crashHandlerInstalled = true
        val oldHandler = Thread.getDefaultUncaughtExceptionHandler()
        previousCrashHandler = oldHandler
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            handleFatalCrash(thread, throwable, "未捕获异常", handToPrevious = true)
        }
    }

    /**
     * 统一致命异常出口：同步写日志(fsync) -> 直接拉起崩溃页 + AlarmManager 300ms 兜底拉起 -> 再转交旧 handler / 杀进程。
     * 协程异常也走这里（source = "协程异常"），保证播放页协程崩溃同样能留下日志并弹出崩溃页。
     */
    fun handleFatalCrash(
        thread: Thread,
        throwable: Throwable,
        source: String = "未捕获异常",
        handToPrevious: Boolean = false,
    ) {
        if (!handlingCrash.compareAndSet(false, true)) {
            if (handToPrevious) {
                runCatching { previousCrashHandler?.uncaughtException(thread, throwable) }
            }
            return
        }
        runCatching { CrashLogger.writeCrashLogSync(this, throwable, thread, source) }
        runCatching { launchCrashScreen(throwable) }
        runCatching { Thread.sleep(150) }

        if (handToPrevious) {
            // 不吞掉系统/第三方此前安装的默认 handler，交给它按原流程上报
            val old = previousCrashHandler
            if (old != null) {
                runCatching { old.uncaughtException(thread, throwable) }
            }
        }
        Process.killProcess(Process.myPid())
        kotlin.system.exitProcess(10)
    }

    /** 播放页 / ViewModel 的协程统一挂这个 handler */
    fun coroutineExceptionHandler(): CoroutineExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        handleFatalCrash(Thread.currentThread(), throwable, "协程异常", handToPrevious = false)
    }

    private fun launchCrashScreen(throwable: Throwable) {
        val fullLog = CrashLogger.readCrashLog(this)
            .ifBlank { Log.getStackTraceString(throwable) }
        val intent = buildCrashIntent(fullLog)

        // 第一次尝试：直接 startActivity（App 还处于前台时通常立即生效）
        runCatching { startActivity(intent) }
            .onFailure { Log.w(TAG, "direct launch CrashActivity failed", it) }

        // 第二次尝试：PendingIntent + AlarmManager 延迟 300ms，
        // 主进程随后被杀、或后台启动被系统拦截时仍由系统 AlarmManager 拉起 :crash 进程
        runCatching {
            val pendingIntent = PendingIntent.getActivity(
                this,
                CRASH_ALARM_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return@runCatching
            val triggerAt = SystemClock.elapsedRealtime() + 300L
            val scheduled = runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent)
            }.isSuccess
            if (!scheduled) {
                // 部分系统未给精确闹钟权限，退回普通闹钟确保仍能拉起崩溃页
                alarmManager.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pendingIntent)
            }
        }.onFailure { Log.w(TAG, "schedule CrashActivity alarm failed", it) }
    }

    private fun buildCrashIntent(fullLog: String): Intent = Intent(this, CrashActivity::class.java).apply {
        addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TASK or
                Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or
                Intent.FLAG_ACTIVITY_NO_ANIMATION,
        )
        putExtra(CrashActivity.EXTRA_STACK, fullLog)
        putExtra(CrashActivity.EXTRA_FROM_HANDLER, true)
    }

    private fun isCrashProcess(): Boolean = currentProcessName()?.endsWith(":crash") == true

    private fun isSourceSandboxProcess(): Boolean {
        if (runCatching { Process.isIsolated() }.getOrDefault(false)) return true
        return currentProcessName()?.endsWith(":source_sandbox") == true
    }

    private fun currentProcessName(): String? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Application.getProcessName()
        } else {
            null
        }
    } catch (_: Throwable) {
        null
    }

    companion object {
        private const val TAG = "OrbisCrash"
        private const val CRASH_ALARM_REQUEST_CODE = 0x4f524249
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
    val pluginHost: com.wye.orbis.plugin.OrbisPluginHost by lazy { com.wye.orbis.plugin.OrbisPluginHost(appContext) }
    val pluginBridge: com.wye.orbis.plugin.PluginMusicBridge by lazy { com.wye.orbis.plugin.PluginMusicBridge(pluginHost) }
    val musicRepository: MusicRepository by lazy {
        MusicRepository(musicLibraryStore, musicSourceStore, okHttpClient).apply { pluginBridge = this@AppContainer.pluginBridge }
    }
    private val playbackState = androidx.compose.runtime.mutableStateOf<MusicPlayback?>(null)
    private var musicPlaybackInstance: MusicPlayback?
        get() = playbackState.value
        set(value) { playbackState.value = value }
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
