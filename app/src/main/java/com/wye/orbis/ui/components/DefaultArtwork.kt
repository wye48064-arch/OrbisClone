package com.wye.orbis.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.*
import kotlin.random.Random

enum class ArtworkKind { Book, Album, Cinema }

private val auroras = listOf(
    listOf(0xFF102446, 0xFF2866D9, 0xFF55D5EE, 0xFFFFD2AA, 0xFFEC5E7E),
    listOf(0xFF190F41, 0xFF5B36D9, 0xFFB891FF, 0xFFFFB78F, 0xFFF75275),
    listOf(0xFF042538, 0xFF147E98, 0xFF56E0CB, 0xFFFFD9AE, 0xFFFF7863),
).map { ramp -> ramp.map { Color(it) } }

fun albumPalette(seed: Int) = auroras[Math.floorMod(seed, auroras.size)]

/** Original vector jackets. Paths and brushes survive all transforms of the shelf. */
@Composable
fun DefaultArtwork(kind: ArtworkKind, seed: Int, modifier: Modifier = Modifier) {
    Box(modifier.graphicsLayer().drawWithCache {
        val w = size.width
        val h = size.height
        fun p(x: Float, y: Float) = Offset(w * x, h * y)
        val random = Random(seed)
        if (kind == ArtworkKind.Album) {
            val c = albumPalette(seed)
            val background = Brush.linearGradient(listOf(c[1], c[0], Color(0xFF050824)), p(.2f, 0f), p(.7f, 1f))
            val glow = Brush.radialGradient(listOf(c[4].copy(.9f), Color.Transparent), p(.95f, .18f), w * .82f)
            val folds = List(4) { i ->
                val path = Path().apply {
                    val y = i * .117f
                    moveTo(-w * .15f, h * (.30f + y))
                    cubicTo(w * .21f, h * (1.04f + y), w * .63f, h * (.04f + y), w * 1.2f, h * (.12f + y * 1.6f))
                    lineTo(w * 1.2f, h * 1.3f)
                    lineTo(-w * .15f, h * 1.3f)
                    close()
                }
                val b = Brush.linearGradient(listOf(c[0], c[1], c[2], c[3], c[4], c[0]),
                    p(.18f, .35f + i * .12f), p(.87f, .95f - i * .035f))
                path to b
            }
            val lines = List(if (w < 160f) 18 else 66) { i ->
                val y = i.toFloat() / (if (w < 160f) 18 else 66)
                Path().apply {
                    moveTo(-w * .1f, h * (.16f + .72f * y))
                    cubicTo(.48f * w, h * (1.44f - .75f * y), w * .56f, h * (-.4f + .96f * y), w * 1.1f, h * (.3f + .5f * y))
                }
            }
            val ink = Brush.horizontalGradient(listOf(c[2].copy(.08f), Color.White.copy(.55f), c[3].copy(.22f)))
            onDrawBehind {
                drawRect(background)
                drawRect(glow)
                folds.forEachIndexed { i, (path, b) ->
                    drawPath(path, b, alpha = .96f - i * .1f)
                    drawPath(path, Color.White.copy(.45f), style = Stroke(w * .0016f))
                }
                lines.forEach { drawPath(it, ink, style = Stroke(max(.55f, w * .0009f))) }
            }
        } else {
            val book = kind == ArtworkKind.Book
            val sky = if (book) Brush.verticalGradient(0f to Color(0xFF071D40), .38f to Color(0xFF28728B),
                .59f to Color(0xFFF8DCAC), 1f to Color(0xFF123557)) else
                Brush.verticalGradient(0f to Color(0xFF141639), .30f to Color(0xFF653F69),
                    .56f to Color(0xFFFF775F), .69f to Color(0xFFFFDC8E), 1f to Color(0xFF582033))
            val sun = if (book) p(.64f, .345f) else p(.5f, .51f)
            val halo = Brush.radialGradient(listOf(Color(0xBFFFF0B2), Color.Transparent), sun, w * .47f)
            val stars = List(if (w > 200) 78 else 22) { p(random.nextFloat(), random.nextFloat() * .46f) }
            val ridges = List(6) { layer ->
                Path().apply {
                    moveTo(0f, h)
                    for (step in 0..100) {
                        val x = step * .01f
                        val m = sin(x * 9.0 + layer * 2.3) * .040 + sin(x * 18.4 + layer) * .017 +
                            sin(x * 44.2 + layer * .9) * .006
                        val y = if (book) .503 + layer * .068 + m + random.nextFloat() * .011
                            else .66 + layer * .034 - abs(.5 - x) * .48 + .45 * m
                        lineTo(w * x, h * y.toFloat())
                    }
                    lineTo(w, h)
                    close()
                }
            }
            val treeLine = Path()
            if (book) repeat(76) {
                val x = random.nextFloat()
                val y = .89f - .2f * abs(x - .48f) + random.nextFloat() * .08f
                val a = .025f + random.nextFloat() * (.035f + abs(x - .48f) * .35f)
                treeLine.moveTo(w * x, h * (y - a))
                for (d in listOf(-1, 1)) {
                    for (i in 1..8) {
                        treeLine.lineTo(w * (x + a * .03f * d * i), h * (y - a + i * a / 8))
                        treeLine.lineTo(w * (x + a * .01f * d * i), h * (y - a + i * a / 8))
                    }
                    treeLine.lineTo(w * x, h * y)
                    treeLine.close()
                }
            }
            val mist = Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF051628)), startY = .76f * h)
            onDrawBehind {
                drawRect(sky)
                drawRect(halo)
                stars.forEachIndexed { i, dot -> drawCircle(Color.White.copy(.67f), w * (.001f + i % 4 * .00045f), dot) }
                drawCircle(Color(0xFFFFEDC5), w * if (book) .112f else .23f, sun)
                ridges.forEachIndexed { i, path ->
                    val near = if (book) Color(0xFF062039) else Color(0xFF1E1733)
                    val far = if (book) Color(0xFF9FBEBD) else Color(0xFFE17961)
                    drawPath(path, lerp(far, near, i / 5f))
                }
                if (book) drawPath(treeLine, Color(0xFF061B30))
                else {
                    drawCircle(Color(0xFF151427), .012f * w, p(.5f, .748f))
                    drawLine(Color(0xFF151427), p(.5f, .76f), p(.5f, .845f), .032f * w, StrokeCap.Round)
                    for (d in listOf(-1, 1)) {
                        drawLine(Color(0xFF151427), p(.5f, .805f), p(.5f + d * .025f, .872f), .014f * w)
                        drawLine(Color(0xFF151427), p(.5f, .757f), p(.5f + d * .034f, .798f), .011f * w)
                    }
                }
                drawRect(mist)
            }
        }
    })
}
