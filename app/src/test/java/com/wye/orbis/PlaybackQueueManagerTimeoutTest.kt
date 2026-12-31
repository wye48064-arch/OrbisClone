package com.wye.orbis

import android.os.Looper
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import com.wye.orbis.data.audio.MusicLibraryStore
import com.wye.orbis.data.audio.MusicTrack
import com.wye.orbis.playback.PlaybackQueueManager
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 验证 PlaybackQueueManager 在获取播放地址超时时不会把 TimeoutCancellationException 当作主动取消吞掉，
 * 从而保持 isLoading/busy 永久为 true（无限转圈）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackQueueManagerTimeoutTest {
    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private val uncaughtErrors = Collections.synchronizedList(mutableListOf<Throwable>())
    private var player: ExoPlayer? = null
    private var scope: CoroutineScope? = null

    @Before
    fun setupHandler() {
        ApplicationProvider.getApplicationContext<android.app.Application>()
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            uncaughtErrors.add(throwable)
        }
    }

    @After
    fun cleanup() {
        val p = player
        if (p != null) {
            runCatching { p.release() }
        }
        scope?.cancel()
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    }

    @Test
    fun resolveTimeout_resetsLoadingAndExposesError() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val exo = ExoPlayer.Builder(context).build()
        player = exo
        val qmScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = qmScope

        val track = MusicTrack(
            id = "plugin-track-1",
            title = "超时测试曲",
            artist = "Tester",
            album = "Album",
            sourceId = "meisource:test",
        )
        val qm = PlaybackQueueManager(
            player = exo,
            scope = qmScope,
            resolveUrl = { _ ->
                withTimeout(150L) {
                    delay(10_000L)
                    Result.success("https://example.com/a.mp3")
                }
            },
            libraryStore = MusicLibraryStore(context),
        )

        qm.playQueue(listOf(track), 0)
        assertTrue("开始加载地址后应处于 loading 状态", qm.isLoading.value)

        // resolveUrl 跑在 Dispatchers.IO（真实定时器线程），超时定时器按真实墙钟走；
        // 这里在最多 3 秒真实时间内轮询并驱动主线程 Looper 消息循环，等待 IO 协程完成回到主线程更新状态。
        // 若修复未生效（超时取消被吞、busy 永久为 true），3 秒后断言 isLoading=false 仍会失败。
        val deadline = System.currentTimeMillis() + 3_000L
        while (qm.isLoading.value && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25L)
            shadowOf(Looper.getMainLooper()).idle()
        }
        shadowOf(Looper.getMainLooper()).idle()

        assertFalse("地址解析超时后 isLoading 必须复位为 false，不能无限转圈", qm.isLoading.value)
        assertNotNull("超时后应给出可展示的错误提示", qm.error.value)
        assertTrue("提示应说明超时，实际 ${qm.error.value}", qm.error.value.orEmpty().contains("超时"))
        assertEquals(
            "不应有未捕获协程异常:",
            emptyList<String>(),
            uncaughtErrors.map { it.stackTraceToString().take(800) },
        )
    }
}
