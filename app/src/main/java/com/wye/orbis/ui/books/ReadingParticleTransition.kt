package com.wye.orbis.ui.books

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

/**
 * "字落成页" particle transition — used ONLY when entering reading (0 -> 1) and exiting reading (1 -> 0).
 * Both directions share this single `progress` value, the same 900 ms linear clock, and the same pure
 * trajectory function `particlePosition(progress)`; exiting is literally running `progress` back to 0.
 *
 * Cover is sampled on a 120 x 160 lattice (at most 19,200 dust points, never above 20,000) with colors
 * taken from the cover pixels. Cover enlarges slightly first, bursts into colored dust flying along a
 * spiral path, converges line-by-line into the body text (title line forms first), and cross-fades into
 * the real reader text. Tab switches, filters, orbit swipes, grid expand and detail navigation never
 * touch this controller.
 */
object ReadingParticleTransition {
    private const val Cols = 120
    private const val Rows = 160 // 120 * 160 = 19,200 (< 20,000)

    var active by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set

    var bookId: String = ""
        private set
    private var coverImage: ImageBitmap? = null
    private var coverFilePath: String? = null

    // Screen/root coordinates reported by BookDetailScreen and ReaderScreen via onGloballyPositioned
    var coverRect by mutableStateOf<Rect?>(null)
    var readerTextRect by mutableStateOf<Rect?>(null)
    var liveLineRects by mutableStateOf<List<Rect>>(emptyList())
    var lineHeightPx: Float = 72f

    /** Wired by OrbisApp so reader -> detail navigation is driven consistently. */
    var onExitNavigate: ((bookId: String) -> Unit)? = null

    // AndroidUiDispatcher.Main 同时提供主线程 immediate 调度与 MonotonicFrameClock（Animatable/动画必需）；
    // 直接用 Dispatchers.Main.immediate 会让 animateTo 抛 MonotonicFrameClock is not available。
    private val scope = CoroutineScope(SupervisorJob() + androidx.compose.ui.platform.AndroidUiDispatcher.Main)
    private var job: Job? = null

    /** 诊断记录：最近一次转场内部捕获的非取消异常（正常情况下恒为 null），兼用于 JVM 冒烟回归断言。 */
    internal var lastTransitionError: Throwable? = null

    /** 诊断记录：enter 动画过程中实际到达的最大进度（若首帧即因缺帧时钟抛异常，该值保持 0）。 */
    internal var peakProgress: Float = 0f

    private class Dust(
        val u: Float,
        val v: Float,
        val bucket: Int,
        val slotOffset: Int,
        val lineU: Float,
        val phase: Float,
        val swirlScale: Float,
        val yJitter: Float,
    )

    private var particles: List<Dust> = emptyList()
    private val bucketBuffers = arrayOfNulls<FloatArray>(256)
    private val bucketPaints = arrayOfNulls<Paint>(256)

    // Preallocated per-frame line geometry scratch (max 48 lines)
    private val lineLeft = FloatArray(48)
    private val lineRight = FloatArray(48)
    private val lineMidY = FloatArray(48)
    private val lineStart = FloatArray(48)
    private val lineEnd = FloatArray(48)

    val readerTextAlpha: Float
        get() = if (!active) 1f else ((progress - 0.76f) / 0.22f).coerceIn(0f, 1f)

    private fun defaultCoverRect(w: Float, h: Float, density: Float): Rect {
        val cw = 108f * density
        val ch = 152f * density
        val left = 28f * density
        val top = 124f * density
        return Rect(left, top, left + cw, top + ch)
    }

    fun reportCoverBounds(rect: Rect) {
        coverRect = rect
    }

    fun reportReaderGeometry(area: Rect, lines: List<Rect>, lineHeight: Float) {
        readerTextRect = area
        lineHeightPx = lineHeight
        if (lines.isNotEmpty()) liveLineRects = lines.take(48)
    }

    fun clearLiveLines() {
        liveLineRects = emptyList()
    }

    private suspend fun buildOrReuseParticles(
        appContext: android.content.Context,
        bookId: String,
        coverFile: File?,
        title: String,
        dotSizePx: Float,
    ): Boolean = withContext(Dispatchers.Default) {
        val path = coverFile?.absolutePath
        if (particles.isNotEmpty() && this@ReadingParticleTransition.bookId == bookId && coverFilePath == path) {
            // Same cover grid reused for exit -> exact reverse of entry
            return@withContext true
        }
        val bmp: Bitmap = runCatching {
            if (coverFile != null) {
                val res = appContext.imageLoader.execute(
                    ImageRequest.Builder(appContext)
                        .data(coverFile)
                        .size(240, 320)
                        .allowHardware(false)
                        .build()
                )
                ((res as? SuccessResult)?.drawable)?.let { dr ->
                    val w = 240; val h = 320
                    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val c = android.graphics.Canvas(out)
                    dr.setBounds(0, 0, w, h)
                    dr.draw(c)
                    out
                }
            } else null
        }.getOrNull() ?: run {
            // Procedural fallback sampled from default jacket colors
            val w = 120; val h = 160
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val hash = Math.floorMod(title.hashCode(), 5)
            val base = listOf(0xFF1E2A44.toInt(), 0xFF3B2A55.toInt(), 0xFF24483E.toInt(), 0xFF593433.toInt(), 0xFF233B5E.toInt())[hash]
            p.color = base
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            p.color = 0xFFF4EEE2.toInt()
            c.drawRect(w * .14f, h * .2f, w * .86f, h * .52f, p)
            b
        }
        val scaled = Bitmap.createScaledBitmap(bmp, Cols, Rows, true)
        val argb = IntArray(Cols * Rows)
        scaled.getPixels(argb, 0, Cols, 0, 0, Cols, Rows)
        coverImage = bmp.asImageBitmap()
        coverFilePath = path
        this@ReadingParticleTransition.bookId = bookId

        val counts = IntArray(256)
        val tmpBuckets = IntArray(Cols * Rows)
        val valid = ArrayList<Int>(Cols * Rows)
        for (i in 0 until Cols * Rows) {
            val a = (argb[i] ushr 24) and 0xFF
            if (a < 24) continue // transparent padding on custom covers
            val c = argb[i]
            val bIdx = ((c shr 16) and 0xE0) or (((c shr 8) and 0xE0) shr 3) or ((c and 0xFF) shr 6)
            tmpBuckets[i] = bIdx
            counts[bIdx]++
            valid.add(i)
        }
        val running = IntArray(256)
        for (b in 0 until 256) {
            running[b] = 0
            bucketBuffers[b] = if (counts[b] > 0) FloatArray(counts[b] * 2) else null
            if (counts[b] > 0) {
                val rb = ((b shr 5) and 0x7) * 255 / 7
                val gb = ((b shr 2) and 0x7) * 255 / 7
                val bb = (b and 0x3) * 255 / 3
                bucketPaints[b] = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(rb, gb, bb)
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = dotSizePx
                    style = Paint.Style.STROKE
                }
            } else bucketPaints[b] = null
        }
        val out = ArrayList<Dust>(valid.size)
        for (raw in valid) {
            val col = raw % Cols
            val row = raw / Cols
            val b = tmpBuckets[raw]
            val slot = running[b]++
            val u = (col + 0.5f) / Cols
            val v = (row + 0.5f) / Rows
            // Deterministic hash jitter in [0, 1) so enter and exit use identical seeds
            val h1 = fract(sin(raw * 12.9898f) * 43758.5453f)
            val h2 = fract(sin(raw * 78.233f + 1.7f) * 19341.123f)
            val h3 = fract(sin(raw * 37.719f + 4.2f) * 9127.77f)
            out.add(
                Dust(
                    u = u, v = v, bucket = b, slotOffset = slot * 2,
                    lineU = (col + 0.5f) / Cols,
                    phase = h1 * 6.283f,
                    swirlScale = 0.45f + h2 * 0.85f,
                    yJitter = (h3 - 0.5f) * 0.42f,
                )
            )
        }
        particles = out
        true
    }

    private fun fract(x: Float): Float = x - kotlin.math.floor(x)

    fun enter(
        appContext: android.content.Context,
        bookId: String,
        coverFile: File?,
        title: String,
        dotSizePx: Float,
        onNavigateToReader: () -> Unit,
    ) {
        if (active) return
        lastTransitionError = null
        peakProgress = 0f
        job?.cancel()
        job = scope.launch {
            var navigated = false
            fun navigateOnce() {
                if (!navigated) {
                    navigated = true
                    runCatching { onNavigateToReader() }
                }
            }
            try {
                buildOrReuseParticles(appContext, bookId, coverFile, title, dotSizePx)
                // Ensure live line rects are fresh or cleared before navigating
                clearLiveLines()
                val rp = appContext.getSharedPreferences("orbis_books", 0)
                val dm = appContext.resources.displayMetrics
                lineHeightPx = (rp.getInt("size", 19) + rp.getInt("spacing", 10)) * dm.density
                readerTextRect = Rect(20f * dm.density, 76f * dm.density, dm.widthPixels - 20f * dm.density, dm.heightPixels - 110f * dm.density)
                progress = 0f
                active = true
                val navJob = launch {
                    delay(165L)
                    if (active) navigateOnce()
                }
                try {
                    val anim = Animatable(0f)
                    anim.animateTo(1f, animationSpec = tween(durationMillis = 900, easing = LinearEasing)) {
                        this@ReadingParticleTransition.progress = this.value
                        if (this.value > peakProgress) peakProgress = this.value
                    }
                    navJob.join()
                } catch (c: kotlinx.coroutines.CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    lastTransitionError = t
                    navigateOnce()
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                // 粒子构建或动画异常时保证仍能正常进入阅读页，绝不抛成全局未捕获异常
                lastTransitionError = t
                clearLiveLines()
                navigateOnce()
            } finally {
                active = false
            }
        }
    }

    fun exit(
        appContext: android.content.Context,
        bookId: String,
        coverFile: File?,
        title: String,
        dotSizePx: Float,
        onBackToDetail: () -> Unit,
    ) {
        lastTransitionError = null
        job?.cancel()
        job = scope.launch {
            var backed = false
            fun backOnce() {
                if (!backed) {
                    backed = true
                    runCatching { onBackToDetail() }
                }
            }
            try {
                val currentP = if (active) progress else 1f
                buildOrReuseParticles(appContext, bookId, coverFile, title, dotSizePx)
                progress = currentP
                active = true
                backOnce()
                val anim = Animatable(currentP)
                anim.animateTo(0f, animationSpec = tween(durationMillis = 900, easing = LinearEasing)) {
                    this@ReadingParticleTransition.progress = this.value
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                lastTransitionError = t
                backOnce()
            } finally {
                active = false
            }
        }
    }

    fun cancel() {
        job?.cancel()
        active = false
    }

    internal fun drawFrame(scopeDraw: androidx.compose.ui.graphics.drawscope.DrawScope) {
        val w = scopeDraw.size.width
        val h = scopeDraw.size.height
        val p = progress // Read only during draw phase -> zero recomposition of overlay during animation
        val rect = coverRect ?: defaultCoverRect(w, h, scopeDraw.density)
        val enlarge = 1f + 0.18f * sin(PI.toFloat() * (p / 0.22f).coerceIn(0f, 1f))

        // Build current target line table (48 lines max)
        val live = liveLineRects
        val lineCount: Int
        if (live.isNotEmpty()) {
            lineCount = minOf(48, live.size)
            for (i in 0 until lineCount) {
                val r = live[i]
                lineLeft[i] = r.left
                lineRight[i] = r.left + r.width.coerceAtLeast(8f)
                lineMidY[i] = (r.top + r.bottom) * 0.5f
            }
        } else {
            val density = scopeDraw.density
            val area = readerTextRect ?: Rect(20f * density, 76f * density, w - 20f * density, h - 110f * density)
            val lh = lineHeightPx.coerceAtLeast(24f)
            val maxLines = ((area.height / lh) - 1).toInt().coerceIn(6, 48)
            lineCount = maxLines
            for (i in 0 until lineCount) {
                lineLeft[i] = area.left
                lineRight[i] = area.left + area.width * if (i == lineCount - 1) 0.64f else 0.97f
                lineMidY[i] = area.top + lh * (i + 0.55f)
            }
        }
        // Title line forms first, body lines settle progressively line-by-line
        for (i in 0 until lineCount) {
            lineStart[i] = (i.toFloat() / lineCount) * 0.26f
            lineEnd[i] = 1f - ((lineCount - 1 - i).toFloat() / lineCount) * 0.20f
        }

        val cx = (rect.left + rect.right) * 0.5f
        val cy = (rect.top + rect.bottom) * 0.5f
        val halfW = rect.width * 0.5f
        val halfH = rect.height * 0.5f
        val particleAlpha = 1f - ((p - 0.80f) / 0.18f).coerceIn(0f, 1f)

        for (d in particles) {
            val line = minOf(lineCount - 1, (d.v * lineCount).toInt().coerceIn(0, lineCount - 1))
            val s0 = lineStart[line]
            val s1 = lineEnd[line].coerceAtLeast(s0 + 0.01f)
            val localT = ((p - s0) / (s1 - s0)).coerceIn(0f, 1f)
            val q = localT * localT * (3f - 2f * localT) // smoothstep easing, pure function of progress

            val startX = cx + (d.u * 2f - 1f) * halfW * enlarge
            val startY = cy + (d.v * 2f - 1f) * halfH * enlarge
            val targetX = lineLeft[line] + d.lineU * (lineRight[line] - lineLeft[line])
            val targetY = lineMidY[line] + d.yJitter * lineHeightPx * 0.35f

            val dx = targetX - startX
            val dy = targetY - startY
            val len = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
            val tx = dx / len
            val ty = dy / len
            val nx = -ty
            val ny = tx

            // Spiral vortex offset: envelope sin(PI * localT) is 0 at both ends -> exact cover & exact text endpoints
            val env = sin(PI.toFloat() * localT)
            val swirlRadius = env * (len * 0.24f + w * 0.16f * d.swirlScale)
            val ang = d.phase + localT * 5.4f
            val ox = nx * (kotlin.math.cos(ang) * swirlRadius * 0.72f) + tx * (sin(ang) * swirlRadius * 0.42f)
            val oy = ny * (kotlin.math.cos(ang) * swirlRadius * 0.72f) + ty * (sin(ang) * swirlRadius * 0.42f)

            val px = startX + (targetX - startX) * q + ox
            val py = startY + (targetY - startY) * q + oy
            val buf = bucketBuffers[d.bucket]
            if (buf != null) {
                buf[d.slotOffset] = px
                buf[d.slotOffset + 1] = py
            }
        }

        scopeDraw.drawIntoCanvas { cc ->
            val canvas = cc.nativeCanvas
            if (particleAlpha > 0.01f) {
                for (b in 0 until 256) {
                    val paint = bucketPaints[b] ?: continue
                    val buf = bucketBuffers[b] ?: continue
                    paint.alpha = (particleAlpha.coerceIn(0f, 1f) * 255).toInt()
                    canvas.drawPoints(buf, paint)
                }
            }
            // Solid cover snapshot cross-dissolve: enlarges first and hides dissolve edge;
            // on exit the exact same function brings it back at progress -> 0.
            val coverAlpha = 1f - ((p - 0.05f) / 0.13f).coerceIn(0f, 1f)
            val img = coverImage
            if (img != null && coverAlpha > 0.01f) {
                val dstLeft = (cx - halfW * enlarge).toInt()
                val dstTop = (cy - halfH * enlarge).toInt()
                val dstW = (halfW * 2f * enlarge).toInt().coerceAtLeast(1)
                val dstH = (halfH * 2f * enlarge).toInt().coerceAtLeast(1)
                scopeDraw.drawImage(
                    image = img,
                    srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
                    srcSize = androidx.compose.ui.unit.IntSize(img.width, img.height),
                    dstOffset = androidx.compose.ui.unit.IntOffset(dstLeft, dstTop),
                    dstSize = androidx.compose.ui.unit.IntSize(dstW, dstH),
                    alpha = coverAlpha.coerceIn(0f, 1f),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium,
                )
            }
        }
    }
}

/**
 * Root overlay composable — attach once inside OrbisApp's outermost Box. Only `active` is read at
 * composition scope; `progress` is read inside draw scope so animation frames redraw only this Canvas.
 */
@Composable
fun ReadingParticleOverlay() {
    if (!ReadingParticleTransition.active) return
    Canvas(
        Modifier
            .fillMaxSize()
    ) {
        ReadingParticleTransition.drawFrame(this)
    }
}
