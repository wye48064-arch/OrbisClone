package com.wye.orbis

import android.app.Application
import android.os.Looper
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.wye.orbis.ui.audio.AudioSourcesScreen
import com.wye.orbis.ui.books.ReadingParticleOverlay
import com.wye.orbis.ui.books.ReadingParticleTransition
import com.wye.orbis.ui.theme.OrbisTheme
import java.util.Collections
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 针对真机日志中的两处必现崩溃做回归验证：
 * 1) AudioSourcesScreen 的 LazyColumn 曾挂 .frostedScroll()（内部含 verticalScroll），组合测量必抛无限高度异常。
 * 2) ReadingParticleTransition 的 scope 曾用 Dispatchers.Main.immediate（无 MonotonicFrameClock），enter/exit 必抛异常。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ComposeCrashRegressionTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private val uncaughtErrors = Collections.synchronizedList(mutableListOf<Throwable>())

    @Before
    fun installRecordingUncaughtHandler() {
        // 先确保 Application 初始化（OrbisApplication 会安装自己的 crash handler），再换成记录型 handler 避免测试进程被 exitProcess 杀掉
        ApplicationProvider.getApplicationContext<Application>()
        ReadingParticleTransition.cancel()
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            uncaughtErrors.add(throwable)
        }
    }

    @After
    fun restoreHandler() {
        ReadingParticleTransition.cancel()
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    }

    private fun pumpMain(ms: Long, stepMs: Long = 16L) {
        val steps = (ms / stepMs).toInt().coerceAtLeast(1)
        repeat(steps) {
            shadowOf(Looper.getMainLooper()).idleFor(stepMs, TimeUnit.MILLISECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(2L)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pumpUntil(realTimeoutMs: Long, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + realTimeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(16L, TimeUnit.MILLISECONDS)
            composeRule.mainClock.advanceTimeBy(32L)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5L)
        }
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()
        return condition()
    }

    private fun assertNoUncaught() {
        assertEquals(
            "不应有未捕获异常:",
            emptyList<String>(),
            uncaughtErrors.map { it.stackTraceToString().take(800) },
        )
    }

    @Test
    fun audioSourcesScreen_composesAndMeasuresWithoutInfiniteHeightCrash() {
        composeRule.setContent {
            OrbisTheme {
                AudioSourcesScreen(onBack = {}, onOpenSettings = {})
            }
        }
        pumpMain(400)
        composeRule.waitForIdle()

        // 显式执行一次完整精确尺寸测量与布局，确保 LazyColumn measure policy 真正跑过
        val root = composeRule.activity.window.decorView
        val w = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        root.measure(w, h)
        root.layout(0, 0, 1080, 2400)
        composeRule.waitForIdle()
        pumpMain(200)

        assertTrue("根视图应已完成测量", root.measuredWidth > 0 && root.measuredHeight > 0)
        assertNoUncaught()
    }

    @Test
    fun readingParticleTransition_enterAndExit_runWithFrameClockAndFinishCleanly() {
        composeRule.setContent {
            OrbisTheme {
                Box(Modifier.fillMaxSize()) {
                    ReadingParticleOverlay()
                }
            }
        }
        composeRule.waitForIdle()
        val context = composeRule.activity.applicationContext
        val navCount = AtomicInteger(0)
        val backCount = AtomicInteger(0)

        ReadingParticleTransition.enter(
            appContext = context,
            bookId = "smoke_book",
            coverFile = null,
            title = "闪退回归测试书",
            dotSizePx = 6f,
            onNavigateToReader = { navCount.incrementAndGet() },
        )
        val enterDone = pumpUntil(15_000L) { navCount.get() == 1 && !ReadingParticleTransition.active }

        assertNoUncaught()
        assertTrue(
            "进入转场应在限定时间内完成（nav=${navCount.get()}, active=${ReadingParticleTransition.active}, err=${ReadingParticleTransition.lastTransitionError}）",
            enterDone,
        )
        assertEquals("进入阅读转场回调应恰好触发一次", 1, navCount.get())
        assertFalse("进入转场动画完成后 active 应复位为 false", ReadingParticleTransition.active)
        assertNull("enter 动画内部不应抛异常（若为 MonotonicFrameClock 缺失即根因复现）：${ReadingParticleTransition.lastTransitionError}", ReadingParticleTransition.lastTransitionError)
        assertTrue("enter 动画进度必须真实帧推进到接近 1f（而非首帧异常被 catch 兜底），实际 peak=${ReadingParticleTransition.peakProgress}", ReadingParticleTransition.peakProgress >= 0.99f)

        ReadingParticleTransition.exit(
            appContext = context,
            bookId = "smoke_book",
            coverFile = null,
            title = "闪退回归测试书",
            dotSizePx = 6f,
            onBackToDetail = { backCount.incrementAndGet() },
        )
        val exitDone = pumpUntil(15_000L) { backCount.get() >= 1 && !ReadingParticleTransition.active && ReadingParticleTransition.progress <= 0.01f }

        assertNoUncaught()
        assertTrue(
            "退出转场应在限定时间内完成（back=${backCount.get()}, active=${ReadingParticleTransition.active}, p=${ReadingParticleTransition.progress}, err=${ReadingParticleTransition.lastTransitionError}）",
            exitDone,
        )
        assertEquals("返回详情转场回调应恰好触发一次", 1, backCount.get())
        assertFalse("退出转场动画完成后 active 应复位为 false", ReadingParticleTransition.active)
        assertNull("exit 动画内部不应抛异常：${ReadingParticleTransition.lastTransitionError}", ReadingParticleTransition.lastTransitionError)
        assertTrue("退出转场进度应回到起点 0.0，实际 ${ReadingParticleTransition.progress}", ReadingParticleTransition.progress <= 0.01f)
    }
}
