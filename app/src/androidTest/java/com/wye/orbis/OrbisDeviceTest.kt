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

    private fun assertHeaderRows() {
        fun bounds(label: String) = Rect().also { requireNotNull(node(label)) { label }.getBoundsInScreen(it) }
        val title = bounds("横版视频测试")
        val buttons = listOf("关闭", "投屏", "全屏", "刷新换线路", "画中画", "字幕", "截图", "1x").map(::bounds)
        assertTrue("Title $title overlaps $buttons", buttons.all { it.top >= title.bottom })
        assertTrue("Clipped toolbar $buttons", buttons.all { it.width() > 0 && it.height() > 0 })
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
                        listOf(ep), 0, fromStart = true, sourceName = "本地测试",
                        playLines = listOf("线路甲", "线路乙").map { name ->
                            VideoPlayLine(name, listOf(VideoPlayEpisode("测试片段", clip.toURI().toString())))
                        })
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
            assertHeaderRows()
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
            assertHeaderRows()
            capture("landscape")
            instrumentation.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            eventually("Portrait on back") { context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
            eventually("Portrait toolbar ready") {
                val root = ui.rootInActiveWindow ?: return@eventually false
                val bounds = Rect().also { root.getBoundsInScreen(it) }
                bounds.height() > bounds.width() && node("退出全屏") == null && node("全屏") != null
            }
            ui.waitForIdle(350, 2500)
            capture("portrait-return")
            click("全屏")
            eventually("Landscape again") { context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE }
            eventually("Landscape toolbar ready") { node("退出全屏") != null }
            ui.waitForIdle(350, 2500)
            click("退出全屏")
            eventually("Exit fullscreen") { context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT }
            SystemClock.sleep(650)
            scenario.onActivity { vm.seekTo(4000) }
            eventually("seek") { vm.uiState.value.positionMs >= 3500 }
            click("选集")
            click("线路乙")
            eventually("Switch line without restarting") {
                val state = vm.uiState.value
                state.currentLineName == "线路乙" && state.isPlaying && state.positionMs >= 3500
            }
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

    private fun swipe(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        val screen = context.resources.displayMetrics
        fun point(x: Int, y: Int) = "${screen.widthPixels * x / 100} ${screen.heightPixels * y / 100}"
        val cmd = "input swipe ${point(fromX, fromY)} ${point(toX, toY)} 340"
        android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).use { it.readBytes() }
        SystemClock.sleep(780)
    }

    @Test
    fun homeShelvesAndFavorites() {
        val library = BookLibrary(context)
        val books = listOf("山间手记", "海岸", "星图").map { name ->
            val file = File(context.cacheDir, "$name.txt")
            file.writeText("第一章 清晨\n" + "书页与阅读进度测试。\n".repeat(120))
            try { kotlinx.coroutines.runBlocking { library.import(android.net.Uri.fromFile(file)) } }
            finally { file.delete() }
        }
        val book = books.first()
        library.prefs.edit().putLong("read:" + book.id, System.currentTimeMillis())
            .putFloat("progress:" + book.id, 0.36f).apply()
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                eventually("Shelf populated") { node("继续阅读") != null }
                SystemClock.sleep(700)
                capture("home-books")
                click("下一项")
                eventually("Next edition") { node("2 / 3") != null }
                SystemClock.sleep(450)
                capture("home-orbit")
                click("上一项")
                eventually("Previous edition") { node("36%") != null }
                click("上一项")
                eventually("Wrap to last") { node("3 / 3") != null }
                click("下一项")
                eventually("Wrap to first") { node("36%") != null }
                click("收藏书籍")
                eventually("Favorite saved") { library.prefs.getStringSet("favorites", null)?.contains(book.id) == true }
                click("收藏")
                eventually("Favorite is visible") { node("取消收藏") != null && node("山间手记") != null }
                click("在读")
                eventually("Reading progress") { node("36%") != null }
                swipe(50, 59, 50, 23)
                eventually("One book retained") { node("36%") != null }
                swipe(82, 46, 18, 46)
                eventually("Music shelf") { node("在听") != null }
                SystemClock.sleep(600)
                swipe(50, 60, 50, 25)
                swipe(50, 25, 50, 60)
                assertNotNull(node("在听"))
                capture("home-music")
                swipe(18, 46, 82, 46)
                eventually("Reading filter restored") { node("36%") != null }
                click("切换区域")
                click("影区")
                eventually("Cinema shelf") { node("已看完") != null }
                SystemClock.sleep(600)
                capture("home-video")
                swipe(82, 46, 18, 46)
                eventually("Return to reading") { node("36%") != null }
                click("继续阅读")
                eventually("Reader opened") { node("目录") != null }
            }
        } finally {
            books.forEach { File(context.filesDir, "books/" + it.id).deleteRecursively() }
            val stars = library.prefs.getStringSet("favorites", null).orEmpty() - book.id
            library.prefs.edit().putStringSet("favorites", stars).remove("read:" + book.id)
                .remove("progress:" + book.id).remove("offset:" + book.id).remove("chapter:" + book.id).apply()
        }
    }

    @Test
    fun progressGoesToDetailsEvenIfSourceWasRemoved() {
        val container = (context.applicationContext as OrbisApplication).container
        val title = "离线影片入口测试"
        val history = WatchProgress("movie", 0, title, null, null, 1, 1, title, 5000, 100000,
            System.currentTimeMillis(), sourceId = "missing-orbis-test-source", vodId = "42",
            identityKey = "title:movie:离线影片入口测试:2026")
        kotlinx.coroutines.runBlocking { container.videoLibraryStore.saveProgress(history) }
        ActivityScenario.launch(MainActivity::class.java).use {
            eventually("Home ready") { node("书区") != null }
            swipe(18, 46, 82, 46)
            eventually("Watch history visible") { node(title) != null }
            val old = container.pendingPlayback
            click("影片详情")
            eventually("Detail page") { node("返回") != null && node("更多") != null }
            assertSame(old, container.pendingPlayback)
            capture("history-detail")
            click("返回")
            eventually("Still on film shelf") { node(title) != null }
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
