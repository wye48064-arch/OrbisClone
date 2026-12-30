package com.wye.orbis

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.media.*
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.wye.orbis.data.video.*
import com.wye.orbis.data.books.*
import com.wye.orbis.ui.theme.OrbisTheme
import com.wye.orbis.ui.video.VideoPlayerScreen
import com.wye.orbis.ui.video.VideoPlayerViewModel
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class OrbisDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val ui get() = instrumentation.uiAutomation

    private fun eventually(label: String, condition: () -> Boolean) {
        repeat(65) {
            if (android.os.Build.VERSION.SDK_INT >= 34) ui.clearCache()
            if (condition()) return
            SystemClock.sleep(125)
        }
        fail(label)
    }

    private fun capture(name: String) {
        val image = requireNotNull(ui.takeScreenshot())
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
    }

    private fun node(label: String, root: AccessibilityNodeInfo? = ui.windows.mapNotNull { it.root }.firstOrNull { it.packageName == context.packageName } ?: ui.rootInActiveWindow): AccessibilityNodeInfo? {
        root ?: return null
        if (root.contentDescription?.toString()?.contains(label) == true || root.text?.toString() == label) return root
        for (i in 0 until root.childCount) {
            node(label, root.getChild(i))?.let { return it }
        }
        return null
    }

    private fun click(label: String) {
        eventually("Missing $label in ${ui.rootInActiveWindow?.packageName}") { node(label) != null }
        val bounds = Rect()
        requireNotNull(node(label)).getBoundsInScreen(bounds)
        tap(bounds.centerX(), bounds.centerY())
    }

    private fun tap(x: Int, y: Int) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("input tap $x $y")).use { it.readBytes() }
        SystemClock.sleep(480)
    }

    @Test
    fun portraitPlaybackAndManualFullscreen() {
        ui.serviceInfo = ui.serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        val clip = File(context.cacheDir, "orbis-device-test.mp4")
        makeClip(clip)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: VideoPlayerViewModel
            scenario.onActivity { activity ->
                val ep = TvEpisode(1, 1, "测试片段", "本地生成的无声测试画面", null, null, null, null, clip.toURI().toString())
                (activity.application as OrbisApplication).container.pendingPlayback =
                    PlaybackRequest(MediaType.Movie, 999999999, "横版视频测试", null, null, 1,
                        listOf(ep), 0, fromStart = true, sourceName = "本地测试")
                activity.setContent { OrbisTheme { VideoPlayerScreen { activity.finish() } } }
                vm = ViewModelProvider(activity)[VideoPlayerViewModel::class.java]
            }
            eventually("Video did not start") { vm.uiState.value.isPlaying && vm.uiState.value.videoWidth > 0 }
            SystemClock.sleep(850)
            // 新建 AVD 首次进入沉浸模式时，系统会遮住播放器并取得辅助功能焦点。
            for (window in ui.windows) {
                val root = window.root ?: continue
                if (root.packageName != "com.android.systemui") continue
                val ok = listOf("Got it", "GOT IT", "知道了", "确定").firstNotNullOfOrNull { node(it, root) }
                if (ok != null) {
                    val bounds = Rect()
                    ok.getBoundsInScreen(bounds)
                    tap(bounds.centerX(), bounds.centerY())
                    break
                }
            }
            if (node("暂停") == null) {
                val display = context.resources.displayMetrics
                tap(display.widthPixels / 2, display.heightPixels / 3)
                SystemClock.sleep(600)
            }
            capture("portrait")
            scenario.onActivity {
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, it.requestedOrientation)
                assertEquals(Configuration.ORIENTATION_PORTRAIT, it.resources.configuration.orientation)
            }
            click("暂停")
            assertNull(node("本地生成的无声测试画面"))
            eventually("Pause") { !vm.uiState.value.isPlaying }
            click("横版视频测试")
            eventually("Description panel") { node("本地生成的无声测试画面") != null }
            SystemClock.sleep(1300)
            capture("description")
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            SystemClock.sleep(1300)
            eventually("Panel closed") { node("本地生成的无声测试画面") == null }
            click("全屏")
            eventually("Landscape") { context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
            SystemClock.sleep(1500)
            capture("landscape")
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            eventually("Portrait on back") { context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
            SystemClock.sleep(600)
            click("全屏")
            eventually("Landscape again") { context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
            SystemClock.sleep(700)
            click("退出全屏")
            eventually("Exit fullscreen") { context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
        }
        clip.delete()
    }

    // 纯色条纹，宽高比 2.4:1。完全本地编码，不依赖网络和第三方媒体。
    private fun makeClip(file: File) {
        val w = 384
        val h = 160
        val fmt = MediaFormat.createVideoFormat("video/avc", w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, 180000)
            setInteger(MediaFormat.KEY_FRAME_RATE, 10)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val encoder = MediaCodec.createEncoderByType("video/avc")
        val muxer = MediaMuxer(file.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        try {
            encoder.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            val frame = ByteArray(w*h*3/2) { i ->
                when {
                    i < w*h -> (55 + (i % w) / 3).toByte()
                    i < w*h*5/4 -> 150.toByte()
                    else -> 92
                }
            }
            val info = MediaCodec.BufferInfo()
            var n = 0
            val deadline = SystemClock.elapsedRealtime() + 20000
            while (SystemClock.elapsedRealtime() < deadline) {
                if (n <= 180) {
                    val slot = encoder.dequeueInputBuffer(1000)
                    if (slot >= 0) {
                        if (n < 180) {
                            encoder.getInputBuffer(slot)!!.put(frame)
                            encoder.queueInputBuffer(slot, 0, frame.size, n*100000L, 0)
                        } else encoder.queueInputBuffer(slot, 0, 0, n*100000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        n++
                    }
                }
                val out = encoder.dequeueOutputBuffer(info, 1000)
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(encoder.outputFormat)
                    muxer.start()
                } else if (out >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        muxer.writeSampleData(track, encoder.getOutputBuffer(out)!!, info)
                    }
                    encoder.releaseOutputBuffer(out, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
            }
        } finally {
            encoder.release()
            if (track >= 0) muxer.stop()
            muxer.release()
        }
    }

    @Test
    fun txtPagingAndBookmark() {
        val library = BookLibrary(context)
        val file = File.createTempFile("orbis-sample", ".txt", context.cacheDir)
        file.writeText("第一章 测试\n" + "这是一段用于验证分页和阅读进度的文字。\n".repeat(180) + "第二章 结尾\n读完了。")
        val book = kotlinx.coroutines.runBlocking { library.import(android.net.Uri.fromFile(file)) }
        val id = book.id
        try {
            assertEquals(2, book.chapters.size)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent { OrbisTheme { com.wye.orbis.ui.books.ReaderScreen(id) { activity.finish() } } }
                }
                eventually("First page") { library.prefs.contains("offset:$id") && node("目录") != null }
                val display = context.resources.displayMetrics
                tap(display.widthPixels * 9 / 10, display.heightPixels / 2)
                eventually("Next page") { library.prefs.getInt("offset:$id", 0) > 0 }
                click("书签")
                click("添加此页书签")
                eventually("Saved bookmark") { !library.prefs.getStringSet("marks:$id", null).isNullOrEmpty() }
                instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                SystemClock.sleep(650)
                click("目录")
                click("第二章 结尾")
                eventually("Last chapter") { library.prefs.getFloat("progress:$id", 0f) == 1f }
            }
        } finally {
            file.delete()
            File(context.filesDir, "books/$id").deleteRecursively()
            library.prefs.edit().remove("marks:$id").remove("chapter:$id").remove("offset:$id")
                .remove("read:$id").remove("progress:$id").apply()
        }
    }

    @Test
    fun epubSpineOrder() {
        val archive = File(context.cacheDir, "device-test.epub")
        ZipOutputStream(archive.outputStream()).use { out ->
            fun entry(path: String, text: String) {
                out.putNextEntry(ZipEntry(path))
                out.write(text.toByteArray())
                out.closeEntry()
            }
            entry("META-INF/container.xml", """<container><rootfiles><rootfile full-path="OPS/index.opf"/></rootfiles></container>""")
            entry("OPS/index.opf", """<package><metadata><title>样书</title></metadata><manifest>
                <item id="a" href="a.xhtml" media-type="application/xhtml+xml"/>
                <item id="b" href="b.xhtml" media-type="application/xhtml+xml"/>
                </manifest><spine><itemref idref="b"/><itemref idref="a"/></spine></package>""")
            entry("OPS/a.xhtml", "<html><body><p>下篇</p></body></html>")
            entry("OPS/b.xhtml", "<html><body><p>上篇</p></body></html>")
        }
        val text = mutableListOf<String>()
        val meta = readEpub(archive, File(context.cacheDir, "test-cover")) { _, body -> text.add(body) }
        assertEquals("样书", meta.first)
        assertEquals(listOf("上篇", "下篇"), text)
        archive.delete()
    }
}
