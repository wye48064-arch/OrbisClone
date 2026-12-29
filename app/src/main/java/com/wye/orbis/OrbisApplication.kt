package com.wye.orbis

import android.app.Application
import android.content.Context
import com.wye.orbis.data.video.NoOpVideoSourceResolver
import com.wye.orbis.data.video.PlaybackRequest
import com.wye.orbis.data.video.VideoLibraryStore
import com.wye.orbis.data.video.VideoRepository
import com.wye.orbis.data.video.VideoSettingsStore
import com.wye.orbis.data.video.VideoSourceResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class OrbisApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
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
    val videoRepository: VideoRepository = VideoRepository(appContext, videoSettingsStore, okHttpClient)

    /** 影视源解析接口占位：目前不接任何片源，返回 null */
    val videoSourceResolver: VideoSourceResolver = NoOpVideoSourceResolver()

    /** 详情页 / 继续观看 -> 播放页的一次性传参 */
    var pendingPlayback: PlaybackRequest? = null
}