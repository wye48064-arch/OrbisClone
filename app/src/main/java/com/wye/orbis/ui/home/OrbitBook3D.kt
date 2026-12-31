package com.wye.orbis.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.Shader
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Shelf kind index: 0 = book, 1 = music sleeve, 2 = Blu-ray case. */
internal enum class OrbitKind { Book, Music, Movie }

internal data class OrbitBookVisual(
    val key: String,
    val title: String,
    val kind: OrbitKind,
    val bitmap: ImageBitmap,
)

internal data class OrbitBookPose(
    val x: Float,
    val y: Float,
    val rotationX: Float,
    val rotationY: Float,
    val rotationZ: Float,
    val scale: Float,
    val alpha: Float,
    val shadow: Float = 0f,
)

private val proceduralCache = android.util.LruCache<String, Bitmap>(48)

/**
 * Loads a software bitmap for the 3D front cover (hardware bitmaps cannot be sampled for shaders or
 * particles), falling back immediately to a clean procedural jacket so there is never an empty face.
 */
@Composable
internal fun rememberOrbitVisual(title: String, cover: Any?, kind: OrbitKind): OrbitBookVisual {
    val context = LocalContext.current
    val key = "${kind.name}|$title|${cover?.toString()}"
    val placeholder = remember(key) {
        proceduralCoverBitmap(title, kind).asImageBitmap()
    }
    val loaded by produceState<ImageBitmap?>(initialValue = null, key) {
        val model = cover ?: return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val result = context.imageLoader.execute(
                    ImageRequest.Builder(context)
                        .data(model)
                        .size(360, 500)
                        .allowHardware(false)
                        .build()
                )
                ((result as? SuccessResult)?.drawable)?.let { drawable ->
                    drawable.toBitmap(360, 500, Bitmap.Config.ARGB_8888).asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val bmp = loaded ?: placeholder
    return remember(bmp, key) { OrbitBookVisual(key, title, kind, bmp) }
}

internal fun proceduralCoverBitmap(title: String, kind: OrbitKind): Bitmap {
    val key = "${kind.name}:$title"
    proceduralCache.get(key)?.let { return it }
    val w = 320
    val h = if (kind == OrbitKind.Book) 450 else 450
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val palette = when (kind) {
        OrbitKind.Book -> listOf(
            intArrayOf(0xFF1E2A44.toInt(), 0xFF3E5C8F.toInt(), 0xFFD8B982.toInt()),
            intArrayOf(0xFF2C1F3D.toInt(), 0xFF6E4E8E.toInt(), 0xFFE5C4A0.toInt()),
            intArrayOf(0xFF152E2A.toInt(), 0xFF35685F.toInt(), 0xFFD5E5CF.toInt()),
            intArrayOf(0xFF3A2024.toInt(), 0xFF8C4343.toInt(), 0xFFF0D8C0.toInt()),
        )
        OrbitKind.Music -> listOf(intArrayOf(0xFF182438.toInt(), 0xFF3D669C.toInt(), 0xFFB9DCFF.toInt()))
        OrbitKind.Movie -> listOf(intArrayOf(0xFF141A28.toInt(), 0xFF2B456E.toInt(), 0xFF9CC8FF.toInt()))
    }
    val triple = palette[Math.floorMod(title.hashCode(), palette.size)]
    val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    bg.shader = LinearGradient(0f, 0f, w * .4f, h.toFloat(), triple[0], triple[1], Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bg)
    // Soft atmospheric orb
    val orb = Paint(Paint.ANTI_ALIAS_FLAG)
    orb.color = triple[2]
    orb.alpha = 42
    c.drawCircle(w * .68f, h * .28f, w * .42f, orb)
    orb.alpha = 30
    c.drawCircle(w * .28f, h * .72f, w * .36f, orb)
    if (kind == OrbitKind.Music) {
        val vinyl = Paint(Paint.ANTI_ALIAS_FLAG)
        vinyl.color = 0xEE111216.toInt()
        c.drawCircle(w * .5f, h * .46f, w * .33f, vinyl)
        vinyl.color = 0xFF2B2F38.toInt()
        vinyl.style = Paint.Style.STROKE
        vinyl.strokeWidth = 1.5f
        for (i in 0..4) {
            val r = 0.22f + i * 0.018f
            c.drawCircle(w * .5f, h * .46f, w * r, vinyl)
        }
        vinyl.style = Paint.Style.FILL
        vinyl.color = triple[2]
        c.drawCircle(w * .5f, h * .46f, w * .11f, vinyl)
    } else if (kind == OrbitKind.Movie) {
        val line = Paint(Paint.ANTI_ALIAS_FLAG)
        line.color = 0x55FFFFFF.toInt()
        line.strokeWidth = 2f
        c.drawRect(w * .12f, h * .14f, w * .88f, h * .84f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0x44BBD8FA
            strokeWidth = 3f
        })
        line.strokeWidth = 2f
    }
    // Title typography
    val tp = Paint(Paint.ANTI_ALIAS_FLAG)
    tp.color = 0xFFF7F4EE.toInt()
    tp.textSize = 34f
    tp.isFakeBoldText = true
    val clean = title.trim().ifBlank { "Orbis" }
    val lines = mutableListOf<String>()
    var cur = StringBuilder()
    for (ch in clean) {
        if (tp.measureText(cur.toString() + ch) > w * .78f && cur.isNotEmpty()) {
            lines.add(cur.toString())
            cur = StringBuilder().append(ch)
            if (lines.size == 3) break
        } else cur.append(ch)
    }
    if (cur.isNotEmpty() && lines.size < 4) lines.add(cur.toString())
    var ty = if (kind == OrbitKind.Music) h * .82f else h * .20f
    for (ln in lines) {
        c.drawText(ln, w * .11f, ty, tp)
        ty += 44f
    }
    // Spine shading strip on the left edge of the artwork itself
    bg.shader = LinearGradient(0f, 0f, w * .12f, 0f, 0x99000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w * .12f, h.toFloat(), bg)
    proceduralCache.put(key, bmp)
    return bmp
}

internal fun OrbitBookVisual.sampleColor(u: Float, v: Float): Int {
    val b = bitmap.asAndroidBitmap()
    val x = (u.coerceIn(0f, 0.999f) * b.width).toInt().coerceIn(0, b.width - 1)
    val y = (v.coerceIn(0f, 0.999f) * b.height).toInt().coerceIn(0, b.height - 1)
    return b.getPixel(x, y)
}

// ---- True 3D cuboid projection ----
private class V3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f)
private class ScreenPt(var x: Float, var y: Float)

private val Y_KEY = floatArrayOf(-0.80f, -0.66f, -0.50f, 0f, 0.50f, 0.66f, 0.80f)
private val RX_KEY = floatArrayOf(76f, 76f, 80f, -4f, 72f, 74f, 76f)
private val RY_KEY = floatArrayOf(-12f, -10f, -8f, 24f, 10f, 12f, 12f)
private val RZ_KEY = floatArrayOf(-5f, -4f, -3f, -4f, 3f, 4f, 5f)
private val SC_KEY = floatArrayOf(0.74f, 0.84f, 0.92f, 1f, 0.92f, 0.84f, 0.74f)
private val AL_KEY = floatArrayOf(0f, 0.68f, 0.95f, 1f, 0.95f, 0.68f, 0f)
private val FACE_KINDS = intArrayOf(0, 3, 1, 2, 2, 2)
private val FACE_NORMALS = floatArrayOf(
    0f, 0f, 1f,
    0f, 0f, -1f,
    -1f, 0f, 0f,
    1f, 0f, 0f,
    0f, -1f, 0f,
    0f, 1f, 0f,
)
private val SPINE_U = floatArrayOf(0.16f, 0.24f, 0.74f, 0.82f)
private val PAPER_U = floatArrayOf(0.18f, 0.28f, 0.39f, 0.5f, 0.61f, 0.72f, 0.82f)
private val RING_FACTORS = floatArrayOf(0.42f, 0.56f, 0.70f, 0.84f)
private val SWEEP_COLORS = intArrayOf(0xFF090A0D.toInt(), 0xFF5A606C.toInt(), 0xFF0B0C10.toInt(), 0xFF4B515C.toInt(), 0xFF090A0D.toInt())
private val SWEEP_STOPS = floatArrayOf(0f, 0.22f, 0.5f, 0.75f, 1f)

/**
 * Zero-allocation-per-frame 3D cuboid painter. All geometry arrays, paths, matrices and
 * ScreenPt holders are preallocated once; bitmap shaders are cached per Bitmap via LruCache.
 */
internal class Book3DPainter(
    private val coverPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG),
    private val fillPaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG),
    private val strokePaint: Paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
    private val workMatrix: Matrix = Matrix(),
    private val dstQuad: FloatArray = FloatArray(8),
    private val srcQuad: FloatArray = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
) {
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bitmapShaders = object : android.util.LruCache<android.graphics.Bitmap, android.graphics.BitmapShader>(12) {
        override fun create(key: android.graphics.Bitmap): android.graphics.BitmapShader =
            android.graphics.BitmapShader(key, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    }
    private val faceLocal = Array(6) { FloatArray(12) }
    private val facePts = Array(6) { Array(4) { ScreenPt(0f, 0f) } }
    private val normalRotZ = FloatArray(6)
    private val visOrder = IntArray(6)
    private val visZ = FloatArray(6)
    private val pathA = AndroidPath()
    private val stripPath = AndroidPath()
    private val discMatrix = Matrix()
    private val discVals = FloatArray(9)
    private val discCircle = AndroidPath()
    private val discRing = AndroidPath()
    private val discPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val discC = ScreenPt(0f, 0f)
    private val discX = ScreenPt(0f, 0f)
    private val discY = ScreenPt(0f, 0f)

    private fun rotateZComponent(vx: Float, vy: Float, vz: Float, sX: Float, cX: Float, sY: Float, cY: Float): Float {
        val z1 = -vx * sY + vz * cY
        return vy * sX + z1 * cX
    }

    private fun projInto(
        out: ScreenPt, vx: Float, vy: Float, vz: Float,
        centerX: Float, centerY: Float, focal: Float,
        sX: Float, cX: Float, sY: Float, cY: Float, sZ: Float, cZ: Float,
    ) {
        val x1 = vx * cY + vz * sY
        val z1 = -vx * sY + vz * cY
        val y2 = vy * cX - z1 * sX
        val z2 = vy * sX + z1 * cX
        val x3 = x1 * cZ - y2 * sZ
        val y3 = x1 * sZ + y2 * cZ
        val s = focal / (focal - z2).coerceAtLeast(40f)
        out.x = centerX + x3 * s
        out.y = centerY + y3 * s
    }

    fun draw(
        scope: DrawScope,
        visual: OrbitBookVisual,
        centerX: Float,
        centerY: Float,
        widthPx: Float,
        heightPx: Float,
        pose: OrbitBookPose,
        shadowTint: Int = 0x55000000,
    ) {
        if (pose.alpha <= 0.004f || widthPx <= 1f || heightPx <= 1f) return
        val kind = visual.kind
        val thicknessRatio = when (kind) {
            OrbitKind.Book -> 0.145f
            OrbitKind.Music -> 0.048f
            OrbitKind.Movie -> 0.075f
        }
        val W = widthPx * pose.scale
        val H = heightPx * pose.scale
        val T = W * thicknessRatio
        val hw = W / 2f
        val hh = H / 2f
        val zF = T / 2f
        val zB = -T / 2f
        val focal = max(widthPx, heightPx) * 3.6f

        val rxR = (pose.rotationX * PI / 180.0).toFloat()
        val ryR = (pose.rotationY * PI / 180.0).toFloat()
        val rzR = (pose.rotationZ * PI / 180.0).toFloat()
        val sX = sin(rxR); val cX = cos(rxR)
        val sY = sin(ryR); val cY = cos(ryR)
        val sZ = sin(rzR); val cZ = cos(rzR)

        // Populate the 6 face local corners (exact original face definitions)
        setFace(0, -hw, -hh, zF, hw, -hh, zF, hw, hh, zF, -hw, hh, zF)
        setFace(1, hw, -hh, zB, -hw, -hh, zB, -hw, hh, zB, hw, hh, zB)
        setFace(2, -hw, -hh, zB, -hw, -hh, zF, -hw, hh, zF, -hw, hh, zB)
        setFace(3, hw, -hh, zF, hw, -hh, zB, hw, hh, zB, hw, hh, zF)
        setFace(4, -hw, -hh, zF, hw, -hh, zF, hw, -hh, zB, -hw, -hh, zB)
        setFace(5, hw, hh, zF, -hw, hh, zF, -hw, hh, zB, hw, hh, zB)

        var visCount = 0
        for (i in 0 until 6) {
            val no = i * 3
            val nx = FACE_NORMALS[no]
            val ny = FACE_NORMALS[no + 1]
            val nz = FACE_NORMALS[no + 2]
            val z1n = -nx * sY + nz * cY
            val z2n = ny * sX + z1n * cX
            normalRotZ[i] = z2n
            if (z2n > 0.02f) {
                val loc = faceLocal[i]
                val r0z = rotateZComponent(loc[0], loc[1], loc[2], sX, cX, sY, cY)
                val r2z = rotateZComponent(loc[6], loc[7], loc[8], sX, cX, sY, cY)
                visOrder[visCount] = i
                visZ[visCount] = (r0z + r2z) * 0.5f
                visCount++
                val pt = facePts[i]
                projInto(pt[0], loc[0], loc[1], loc[2], centerX, centerY, focal, sX, cX, sY, cY, sZ, cZ)
                projInto(pt[1], loc[3], loc[4], loc[5], centerX, centerY, focal, sX, cX, sY, cY, sZ, cZ)
                projInto(pt[2], loc[6], loc[7], loc[8], centerX, centerY, focal, sX, cX, sY, cY, sZ, cZ)
                projInto(pt[3], loc[9], loc[10], loc[11], centerX, centerY, focal, sX, cX, sY, cY, sZ, cZ)
            }
        }

        // Stable insertion sort by visZ ascending (farthest first, identical to sortedBy on original faces)
        for (i in 1 until visCount) {
            val keyIdx = visOrder[i]
            val keyZ = visZ[i]
            var j = i - 1
            while (j >= 0 && visZ[j] > keyZ) {
                visOrder[j + 1] = visOrder[j]
                visZ[j + 1] = visZ[j]
                j--
            }
            visOrder[j + 1] = keyIdx
            visZ[j + 1] = keyZ
        }

        scope.drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            canvas.save()
            val alphaF = pose.alpha.coerceIn(0f, 1f)
            val alphaInt = (alphaF * 255).toInt()

            if (pose.shadow > 0.01f) {
                val cosRx = cos(Math.toRadians(pose.rotationX.toDouble())).toFloat().coerceIn(0f, 1f)
                val shY = centerY + H * (0.14f + 0.40f * cosRx)
                shadowPaint.alpha = (pose.shadow.coerceIn(0f, 1f) * alphaF * 190).toInt()
                shadowPaint.shader = android.graphics.RadialGradient(
                    centerX, shY, W * .56f,
                    shadowTint, 0x00000000, Shader.TileMode.CLAMP
                )
                canvas.drawOval(
                    centerX - W * .52f, shY - H * .05f,
                    centerX + W * .52f, shY + H * .07f, shadowPaint
                )
                shadowPaint.shader = null
            }

            if (kind != OrbitKind.Book) {
                drawDisc(canvas, pose, W, H, T, visual.key, centerX, centerY, focal, sX, cX, sY, cY, sZ, cZ)
            }

            val boardColor = when (kind) {
                OrbitKind.Book -> 0xFF3A3F4B.toInt()
                OrbitKind.Music -> 0xFF1D2028.toInt()
                OrbitKind.Movie -> 0xFF1C56A0.toInt()
            }
            val paperTop = when (kind) {
                OrbitKind.Book -> 0xFFF8F3E8.toInt()
                OrbitKind.Music -> 0xFF26354E.toInt()
                OrbitKind.Movie -> 0xFF3E7BC4.toInt()
            }
            val paperBottom = when (kind) {
                OrbitKind.Book -> 0xFFE6DAC2.toInt()
                OrbitKind.Music -> 0xFF162238.toInt()
                OrbitKind.Movie -> 0xFF214E86.toInt()
            }
            val lineColor = when (kind) {
                OrbitKind.Book -> 0x779B8C73
                OrbitKind.Music -> 0x44FFFFFF
                OrbitKind.Movie -> 0x55D6ECFF
            }

            for (o in 0 until visCount) {
                val fi = visOrder[o]
                val faceKind = FACE_KINDS[fi]
                val pts = facePts[fi]
                val p0 = pts[0]; val p1 = pts[1]; val p2 = pts[2]; val p3 = pts[3]
                when (faceKind) {
                    0 -> {
                        dstQuad[0] = p0.x; dstQuad[1] = p0.y
                        dstQuad[2] = p1.x; dstQuad[3] = p1.y
                        dstQuad[4] = p2.x; dstQuad[5] = p2.y
                        dstQuad[6] = p3.x; dstQuad[7] = p3.y
                        val b = visual.bitmap.asAndroidBitmap()
                        srcQuad[0] = 0f; srcQuad[1] = 0f
                        srcQuad[2] = b.width.toFloat(); srcQuad[3] = 0f
                        srcQuad[4] = b.width.toFloat(); srcQuad[5] = b.height.toFloat()
                        srcQuad[6] = 0f; srcQuad[7] = b.height.toFloat()
                        workMatrix.reset()
                        workMatrix.setPolyToPoly(srcQuad, 0, dstQuad, 0, 4)
                        val bs = bitmapShaders.get(b)
                        bs.setLocalMatrix(workMatrix)
                        coverPaint.shader = bs
                        coverPaint.alpha = alphaInt
                        quadPath(pts, pathA)
                        canvas.drawPath(pathA, coverPaint)
                        coverPaint.shader = null

                        fillPaint.shader = LinearGradient(
                            p0.x, p0.y, p2.x, p2.y,
                            0x1FFFFFFF, 0x16000000, Shader.TileMode.CLAMP
                        )
                        fillPaint.alpha = alphaInt
                        canvas.drawPath(pathA, fillPaint)
                        fillPaint.shader = null
                    }
                    1 -> {
                        fillPaint.shader = LinearGradient(
                            p0.x, p0.y, p1.x, p1.y,
                            0xFF242833.toInt(), 0xFF4C5364.toInt(), Shader.TileMode.CLAMP
                        )
                        fillPaint.alpha = alphaInt
                        quadPath(pts, pathA)
                        canvas.drawPath(pathA, fillPaint)
                        fillPaint.shader = null
                        strokePaint.style = Paint.Style.STROKE
                        strokePaint.strokeWidth = max(1f, widthPx * .005f)
                        strokePaint.color = 0x4DFFFFFF
                        strokePaint.alpha = alphaInt
                        for (u in SPINE_U) {
                            val ax = p0.x + (p3.x - p0.x) * u
                            val ay = p0.y + (p3.y - p0.y) * u
                            val bx = p1.x + (p2.x - p1.x) * u
                            val by = p1.y + (p2.y - p1.y) * u
                            canvas.drawLine(ax, ay, bx, by, strokePaint)
                        }
                    }
                    2 -> {
                        fillPaint.shader = LinearGradient(
                            (p0.x + p1.x) / 2f, (p0.y + p1.y) / 2f,
                            (p3.x + p2.x) / 2f, (p3.y + p2.y) / 2f,
                            paperTop, paperBottom, Shader.TileMode.CLAMP
                        )
                        fillPaint.alpha = alphaInt
                        quadPath(pts, pathA)
                        canvas.drawPath(pathA, fillPaint)
                        fillPaint.shader = null
                        fillPaint.color = boardColor
                        fillPaint.alpha = alphaInt
                        drawQuadStrip(canvas, pts, 0f, 0.08f, fillPaint)
                        drawQuadStrip(canvas, pts, 0.92f, 1f, fillPaint)
                        strokePaint.style = Paint.Style.STROKE
                        strokePaint.strokeWidth = max(1f, min(widthPx, heightPx) * .004f)
                        strokePaint.color = lineColor
                        strokePaint.alpha = alphaInt
                        for (u in PAPER_U) {
                            val ax = p0.x + (p3.x - p0.x) * u
                            val ay = p0.y + (p3.y - p0.y) * u
                            val bx = p1.x + (p2.x - p1.x) * u
                            val by = p1.y + (p2.y - p1.y) * u
                            canvas.drawLine(ax, ay, bx, by, strokePaint)
                        }
                    }
                    3 -> {
                        fillPaint.shader = null
                        fillPaint.color = boardColor
                        fillPaint.alpha = alphaInt
                        quadPath(pts, pathA)
                        canvas.drawPath(pathA, fillPaint)
                    }
                }
            }
            canvas.restore()
        }
    }

    private fun setFace(i: Int, x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, x3: Float, y3: Float, z3: Float) {
        val a = faceLocal[i]
        a[0] = x0; a[1] = y0; a[2] = z0
        a[3] = x1; a[4] = y1; a[5] = z1
        a[6] = x2; a[7] = y2; a[8] = z2
        a[9] = x3; a[10] = y3; a[11] = z3
    }

    private fun drawQuadStrip(canvas: android.graphics.Canvas, pts: Array<ScreenPt>, t0: Float, t1: Float, p: Paint) {
        val p0 = pts[0]; val p1 = pts[1]; val p2 = pts[2]; val p3 = pts[3]
        val ax = p0.x + (p3.x - p0.x) * t0; val ay = p0.y + (p3.y - p0.y) * t0
        val bx = p1.x + (p2.x - p1.x) * t0; val by = p1.y + (p2.y - p1.y) * t0
        val cx = p1.x + (p2.x - p1.x) * t1; val cy = p1.y + (p2.y - p1.y) * t1
        val dx = p0.x + (p3.x - p0.x) * t1; val dy = p0.y + (p3.y - p0.y) * t1
        stripPath.rewind()
        stripPath.moveTo(ax, ay); stripPath.lineTo(bx, by); stripPath.lineTo(cx, cy); stripPath.lineTo(dx, dy)
        stripPath.close()
        canvas.drawPath(stripPath, p)
    }

    private fun drawDisc(
        canvas: android.graphics.Canvas,
        pose: OrbitBookPose,
        W: Float,
        H: Float,
        T: Float,
        seedKey: String,
        centerX: Float, centerY: Float, focal: Float,
        sX: Float, cX: Float, sY: Float, cY: Float, sZ: Float, cZ: Float,
    ) {
        val clX = W * .40f
        val clZ = -T * .4f
        val radius = W * .46f
        val n_z2 = cY * cX
        if (n_z2 <= 0.01f) return
        projInto(discC, clX, 0f, clZ, centerX, centerY, focal, sX, cX, sY, cY, sZ, cZ)
        projInto(discX, clX + radius, 0f, clZ, centerX, centerY, focal, sX, cX, sY, cY, sZ, cZ)
        projInto(discY, clX, radius, clZ, centerX, centerY, focal, sX, cX, sY, cY, sZ, cZ)
        val ux = discX.x - discC.x
        val uy = discX.y - discC.y
        val vx = discY.x - discC.x
        val vy = discY.y - discC.y
        discVals[0] = ux / radius; discVals[1] = vx / radius; discVals[2] = discC.x
        discVals[3] = uy / radius; discVals[4] = vy / radius; discVals[5] = discC.y
        discVals[6] = 0f; discVals[7] = 0f; discVals[8] = 1f
        discMatrix.setValues(discVals)

        val p = discPaint
        p.alpha = (pose.alpha * 255).coerceIn(0f, 255f).toInt()
        p.style = Paint.Style.FILL
        discCircle.rewind()
        discCircle.addCircle(0f, 0f, radius, AndroidPath.Direction.CW)
        discCircle.transform(discMatrix)
        p.shader = android.graphics.SweepGradient(discC.x, discC.y, SWEEP_COLORS, SWEEP_STOPS)
        canvas.drawPath(discCircle, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = max(1f, W * .004f)
        p.color = 0x2BFFFFFF
        for (f in RING_FACTORS) {
            discRing.rewind()
            discRing.addCircle(0f, 0f, radius * f, AndroidPath.Direction.CW)
            discRing.transform(discMatrix)
            canvas.drawPath(discRing, p)
        }
        p.style = Paint.Style.FILL
        p.color = if (seedKey.hashCode() % 2 == 0) 0xFF5B9BFF.toInt() else 0xFF7CC4FA.toInt()
        discRing.rewind()
        discRing.addCircle(0f, 0f, radius * .27f, AndroidPath.Direction.CW)
        discRing.transform(discMatrix)
        canvas.drawPath(discRing, p)
        p.color = 0xFF101216.toInt()
        discRing.rewind()
        discRing.addCircle(0f, 0f, radius * .06f, AndroidPath.Direction.CW)
        discRing.transform(discMatrix)
        canvas.drawPath(discRing, p)
    }

    private fun quadPath(pts: Array<ScreenPt>, out: AndroidPath): AndroidPath {
        out.rewind()
        out.moveTo(pts[0].x, pts[0].y)
        out.lineTo(pts[1].x, pts[1].y)
        out.lineTo(pts[2].x, pts[2].y)
        out.lineTo(pts[3].x, pts[3].y)
        out.close()
        return out
    }
}

internal fun orbitPoseFor(
    s: Float,
    coverHeightPx: Float,
    center: Offset,
    enterRotation: Float = 0f,
): OrbitBookPose {
    val sc = s.coerceIn(-3f, 3f)
    val idx = (sc + 3f).toInt().coerceIn(0, 5)
    val t = (sc + 3f) - idx
    fun key(arr: FloatArray): Float = arr[idx] + (arr[idx + 1] - arr[idx]) * t
    val yOff = key(Y_KEY) * coverHeightPx
    val rx = key(RX_KEY) + enterRotation * (1f - min(abs(sc), 1f))
    val ry = key(RY_KEY)
    val rz = key(RZ_KEY)
    val sca = key(SC_KEY)
    val alpha = key(AL_KEY)
    val shadow = 0.30f + 0.45f * (1f - min(abs(sc), 1f))
    return OrbitBookPose(
        x = center.x,
        y = center.y + yOff,
        rotationX = rx,
        rotationY = ry,
        rotationZ = rz,
        scale = sca,
        alpha = alpha,
        shadow = shadow,
    )
}

/**
 * Orbit stage gesture detector: exact 450 ms long press or two-finger pinch-out expands the grid,
 * plain taps hit-test covers, and vertical drag motion is left unconsumed for the pager.
 */
internal fun Modifier.orbitStageGestures(
    enabled: Boolean,
    onTap: (Offset) -> Unit,
    onLongPress: () -> Unit,
    onPinchExpand: () -> Unit,
): Modifier = pointerInput(enabled) {
    if (!enabled) return@pointerInput
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val touchSlop = viewConfiguration.touchSlop
        val start = down.position
        var pinchTriggered = false

        // Phase 1 result codes: 0 = released cleanly (tap), 1 = moved past slop / cancelled, 2 = pinch expand; null = 450ms long press
        val result: Int = withTimeoutOrNull(450L) {
            var totalZoom = 1f
            while (true) {
                val event = awaitPointerEvent()
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) return@withTimeoutOrNull 0
                if (pressed.size >= 2) {
                    totalZoom *= event.calculateZoom()
                    if (totalZoom > 1.26f) {
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                        return@withTimeoutOrNull 2
                    }
                    if (totalZoom < .72f) return@withTimeoutOrNull 1
                } else {
                    if ((pressed[0].position - start).getDistance() > touchSlop) return@withTimeoutOrNull 1
                }
            }
            @Suppress("UNREACHABLE_CODE") 1
        } ?: 3

        if (result == 3 || result == 2) {
            if (result == 2) onPinchExpand() else onLongPress()
            // Consume subsequent pointer events until all fingers lift so the release neither clicks nor flings.
            while (true) {
                val ev = awaitPointerEvent()
                ev.changes.forEach { if (it.pressed) it.consume() }
                if (ev.changes.none { it.pressed }) break
            }
        } else if (result == 0) {
            onTap(start)
        }
    }
}
