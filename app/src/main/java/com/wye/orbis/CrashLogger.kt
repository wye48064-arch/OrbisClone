package com.wye.orbis

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 离线可读崩溃日志 + 原生崩溃面包屑。
 *
 * 崩溃线程里只做同步文件 I/O 并 fsync，绝不依赖协程/DataStore，保证进程被杀后下次启动仍能在
 * 设置-查看上次崩溃日志里读到完整堆栈；原生崩溃（Java 层捕获不到）则通过播放面包屑兜底。
 */
object CrashLogger {
    const val CRASH_FILE_NAME = "crash_last.txt"
    const val BREADCRUMB_FILE_NAME = "playback_breadcrumb.txt"

    @Volatile
    private var currentOperation: String = ""

    fun setOperation(operation: String?) {
        currentOperation = operation?.trim().orEmpty()
    }

    fun clearOperation() {
        currentOperation = ""
    }

    fun currentOperation(): String = currentOperation

    private fun crashFile(context: Context): File = File(context.filesDir, CRASH_FILE_NAME)
    private fun breadcrumbFile(context: Context): File = File(context.filesDir, BREADCRUMB_FILE_NAME)

    fun readCrashLog(context: Context): String = runCatching {
        crashFile(context).takeIf { it.exists() }?.readText(Charsets.UTF_8).orEmpty()
    }.getOrDefault("")

    fun clearCrashLog(context: Context) {
        runCatching { crashFile(context).delete() }
    }

    /** 同步写日志并 fsync；成功写入 Java 堆栈后清除面包屑，避免下次启动重复标记成原生崩溃 */
    fun writeCrashLogSync(
        context: Context,
        throwable: Throwable,
        thread: Thread = Thread.currentThread(),
        source: String = "未捕获异常",
    ): Boolean {
        val text = buildCrashLog(context, throwable, thread, source)
        val ok = writeTextSync(crashFile(context), text)
        if (ok) clearPlaybackBreadcrumb(context)
        return ok
    }

    private fun buildCrashLog(
        context: Context,
        throwable: Throwable,
        thread: Thread,
        source: String,
    ): String = buildString {
        append("时间：")
        append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.getDefault()).format(Date()))
        append('\n')
        append("App版本：")
        append(appVersion(context))
        append('\n')
        append("触发来源：")
        append(source.ifBlank { "未捕获异常" })
        append('\n')
        append("当前操作：")
        append(currentOperation.ifBlank { "无（可能处于启动阶段）" })
        append('\n')
        append("设备：")
        append("${Build.MANUFACTURER} ${Build.MODEL} / Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        append('\n')
        append("ABI：")
        append(Build.SUPPORTED_ABIS.joinToString())
        append('\n')
        append("线程：")
        append("${thread.name} (id=${thread.id})")
        append("\n\n")
        append("异常：")
        append("${throwable.javaClass.name}: ${throwable.message.orEmpty()}")
        append("\n\n完整堆栈：\n")
        append(Log.getStackTraceString(throwable))
        append('\n')
    }

    private fun appVersion(context: Context): String = runCatching {
        val pkg = context.packageManager.getPackageInfo(context.packageName, 0)
        "${pkg.versionName} (${pkg.longVersionCode})"
    }.getOrDefault("未知")

    /**
     * 播放过程面包屑（每一步都同步写盘并 fsync）：
     * 开始初始化播放器 -> ExoPlayer 已创建 -> setMediaItem 完成 -> prepare 完成 ->
     * 准备启动前台服务 -> 服务已启动 -> PlayerView 已挂载 -> 首帧已渲染。
     */
    fun recordPlaybackBreadcrumb(context: Context, step: String, detail: String = currentOperation()) {
        val text = buildString {
            append("time=")
            append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.getDefault()).format(Date()))
            append('\n')
            append("step=")
            append(step)
            append('\n')
            append("detail=")
            append(detail.ifBlank { "无" })
            append('\n')
        }
        writeTextSync(breadcrumbFile(context), text)
    }

    fun clearPlaybackBreadcrumb(context: Context) {
        runCatching { breadcrumbFile(context).takeIf { it.exists() }?.delete() }
    }

    /**
     * App 启动时调用：如果上次进程在播放中途消失且没留下 Java 堆栈（大概率是原生崩溃/系统杀进程），
     * 在 crash_last.txt 顶部补上「上次疑似原生崩溃，停在：xxx」。
     */
    fun inspectPreviousSession(context: Context) {
        val raw = runCatching {
            breadcrumbFile(context).takeIf { it.exists() }?.readText(Charsets.UTF_8).orEmpty()
        }.getOrDefault("")
        if (raw.isBlank()) return
        val fields = raw.lineSequence().mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) null else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }.toMap()
        val step = fields["step"].orEmpty().ifBlank { "未知步骤" }
        val time = fields["time"].orEmpty()
        val detail = fields["detail"].orEmpty()

        val exitSection = readPreviousExitReasonSection(context)
        val notice = buildString {
            append("【上次疑似原生崩溃】\n")
            append("上次疑似原生崩溃，停在：")
            append(step)
            if (time.isNotBlank()) append("（记录时间：$time）")
            append('\n')
            if (detail.isNotBlank() && detail != "无") {
                append("播放信息：")
                append(detail)
                append('\n')
            }
            append(exitSection)
            append("说明：未捕获到 Java 异常，请结合上方步骤与系统退出原因定位进程终止原因。\n\n")
        }
        val existing = readCrashLog(context)
        val content = if (existing.isBlank()) notice else notice + existing
        writeTextSync(crashFile(context), content)
        clearPlaybackBreadcrumb(context)
    }

    /** 读取系统记录的上一次进程退出原因（reason / description / status / 时间） */
    private fun readPreviousExitReasonSection(context: Context): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return "系统退出原因：当前 Android 版本不支持读取历史退出记录\n"
        }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val records = runCatching {
            am?.getHistoricalProcessExitReasons(context.packageName, 0, 10).orEmpty()
        }.getOrDefault(emptyList())
        val crashProcess = "${context.packageName}:crash"
        val candidates = records.filter { it.processName != crashProcess }
        val record = candidates.filter { it.processName == context.packageName }
            .maxByOrNull { it.timestamp }
            ?: candidates.maxByOrNull { it.timestamp }
        if (record == null) {
            return "系统退出原因：未读取到历史进程退出记录\n"
        }
        return buildString {
            append("系统退出原因：")
            append(exitReasonName(record.reason))
            append(" (reason=${record.reason})\n")
            append("退出说明：")
            append(record.description?.takeIf { it.isNotBlank() }?.take(500) ?: "无")
            append('\n')
            append("退出状态：")
            append(record.status)
            if ((record.reason == ApplicationExitInfo.REASON_SIGNALED ||
                    record.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) &&
                record.status in 1..64
            ) {
                append("（${signalName(record.status)}）")
            }
            append('\n')
            append("退出时间：")
            append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.getDefault()).format(Date(record.timestamp)))
            append('\n')
            append("退出进程：")
            append(record.processName)
            append('\n')
        }
    }

    private fun exitReasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_UNKNOWN -> "REASON_UNKNOWN"
        ApplicationExitInfo.REASON_EXIT_SELF -> "REASON_EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "REASON_SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "REASON_LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH -> "REASON_CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "REASON_CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "REASON_ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "REASON_INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "REASON_PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "REASON_USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "REASON_USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "REASON_DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "REASON_OTHER"
        ApplicationExitInfo.REASON_FREEZER -> "REASON_FREEZER"
        ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "REASON_PACKAGE_STATE_CHANGE"
        ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "REASON_PACKAGE_UPDATED"
        else -> "REASON_$reason"
    }

    private fun signalName(signal: Int): String = when (signal) {
        4 -> "SIGILL"
        5 -> "SIGTRAP"
        6 -> "SIGABRT"
        7 -> "SIGBUS"
        8 -> "SIGFPE"
        9 -> "SIGKILL"
        11 -> "SIGSEGV"
        31 -> "SIGSYS"
        else -> "SIG$signal"
    }

    private fun writeTextSync(file: File, text: String): Boolean = runCatching {
        file.parentFile?.mkdirs()
        FileOutputStream(file, false).use { output ->
            output.write(text.toByteArray(Charsets.UTF_8))
            output.flush()
            runCatching { output.fd.sync() }
        }
        true
    }.getOrDefault(false)
}