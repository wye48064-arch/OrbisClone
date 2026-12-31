package com.wye.orbis

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import java.util.Collections
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 主界面冷启动与底栏四个 Tab 切换冒烟测试：组合、测量、页面切换期间不得出现未捕获异常。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MainActivitySmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private var previousHandler: Thread.UncaughtExceptionHandler? = null
    private val uncaughtErrors = Collections.synchronizedList(mutableListOf<Throwable>())

    @Before
    fun setupHandler() {
        ApplicationProvider.getApplicationContext<Application>()
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
            uncaughtErrors.add(throwable)
        }
    }

    @After
    fun restoreHandler() {
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
    }

    private fun pumpMain(ms: Long) {
        repeat((ms / 16L).toInt().coerceAtLeast(1)) {
            shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun coldStartAndBottomTabs_doNotCrash() {
        // 触发真实 MainActivity 启动
        val activity = composeRule.activity
        pumpMain(600)
        composeRule.waitForIdle()

        for (label in listOf("书库", "音库", "影库", "主页")) {
            val nodes = composeRule.onAllNodesWithText(label).fetchSemanticsNodes()
            assertTrue("底栏 Tab「$label」节点必须存在，不能静默跳过", nodes.isNotEmpty())
            composeRule.onAllNodesWithText(label)[0].performClick()
            pumpMain(800)
            composeRule.waitForIdle()
            assertFalse("切换到「$label」后 MainActivity 不应异常退出", activity.isFinishing)
            assertEquals(
                "切换到「$label」不应产生未捕获异常:",
                emptyList<String>(),
                uncaughtErrors.map { it.stackTraceToString().take(800) },
            )
        }

        assertFalse("MainActivity 不应异常退出", activity.isFinishing)
        assertEquals(
            "冷启动及 Tab 切换不应产生未捕获异常:",
            emptyList<String>(),
            uncaughtErrors.map { it.stackTraceToString().take(800) },
        )
    }
}
