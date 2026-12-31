package com.wye.orbis.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.unit.*
import com.wye.orbis.ui.theme.PureBlack

// Record once. Only a narrow strip gets a RenderEffect, never the header or a playback surface.
@Composable
fun Modifier.scrollEdge(height: Dp = 42.dp, distance: () -> Int): Modifier {
    val page = rememberGraphicsLayer()
    val strip = rememberGraphicsLayer()
    val tint = PureBlack
    return drawWithCache {
        val h = minOf(height.toPx(), size.height)
        val radius = 7.dp.toPx()
        val bounds = IntSize(size.width.toInt(), minOf(size.height, h + 2 * radius).toInt())
        val mask = Brush.verticalGradient(0f to Color.Black, .32f to Color.Black.copy(.78f),
            1f to Color.Transparent, endY = h)
        val wash = Brush.verticalGradient(listOf(tint.copy(.66f), Color.Transparent), endY = h)
        strip.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
        strip.compositingStrategy = CompositingStrategy.Offscreen
        onDrawWithContent {
            val progress = (distance() / 32.dp.toPx()).coerceIn(0f, 1f)
            if (progress == 0f || h <= 0f || bounds.width == 0) {
                drawContent()
            } else {
                page.record { this@onDrawWithContent.drawContent() }
                drawLayer(page)
                strip.record(size = bounds) {
                    drawLayer(page)
                    drawRect(wash)
                    drawRect(mask, blendMode = BlendMode.DstIn)
                }
                strip.alpha = progress
                clipRect(bottom = h) { drawLayer(strip) }
            }
        }
    }
}

@Composable
fun Modifier.headerEdge(distance: () -> Int) =
    scrollEdge(WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 78.dp, distance)

@Composable
fun Modifier.frostedScroll(state: ScrollState = rememberScrollState()) =
    scrollEdge { state.value }.verticalScroll(state)
