package com.wye.orbis

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 崩溃日志页（运行在独立进程 :crash，主进程崩溃退出后仍能显示堆栈）。
 * 用于定位闪退，纯原生 View 实现，不依赖 Compose / 任何第三方库。
 */
class CrashActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val passed = intent.getStringExtra(EXTRA_STACK).orEmpty()
        val fromFile = runCatching { CrashLogger.readCrashLog(this) }.getOrDefault("")
        val full = passed.ifBlank { fromFile }.ifBlank { "未找到崩溃日志（crash_last.txt 为空）" }

        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(16), dp(48), dp(16), dp(16))
        }
        val title = TextView(this).apply {
            text = "Orbis 闪退了，请截图或复制下面日志"
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(0, 0, 0, dp(12))
        }
        val copy = Button(this).apply {
            text = "复制全部日志"
            setOnClickListener {
                runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("orbis_crash", full))
                    text = "已复制，可直接粘贴发送"
                }.onFailure {
                    text = "复制失败，请手动长按选择"
                }
            }
        }
        val scroll = ScrollView(this)
        val body = TextView(this).apply {
            text = full
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 12f
            setTextIsSelectable(true)
            setPadding(0, dp(12), 0, 0)
        }
        scroll.addView(body)
        root.addView(title)
        root.addView(copy, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    companion object {
        const val EXTRA_STACK = "stack"
        const val EXTRA_FROM_HANDLER = "from_handler"
    }
}