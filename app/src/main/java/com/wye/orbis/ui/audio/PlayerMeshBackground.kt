package com.wye.orbis.ui.audio

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// 从缩略图上、下两个区域取色。直接在满屏层移动径向光心，不旋转矩形图层，边缘永远柔和无裁切线。
@Composable
fun PlayerMeshBackground(coverUrl: String?, seed: Int, isPlaying: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val fallback = remember(seed) { com.wye.orbis.ui.components.albumPalette(seed) }
    val tones by produceState(fallback[1] to fallback[4], coverUrl, seed) {
        val image = loadArtworkBitmap(context, coverUrl, 64)
        value = if (image == null) {
            fallback[1] to fallback[4]
        } else withContext(Dispatchers.Default) {
            val half = image.height / 2
            fun tone(y: Int) = accentColorFromBitmap(android.graphics.Bitmap.createBitmap(image, 0, y, image.width, half))
            tone(0) to tone(half)
        }
    }
    val drift = remember { Animatable(0f) }
    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            val end = if (drift.value < .5f) 1f else 0f
            drift.animateTo(end, tween(12500, easing = FastOutSlowInEasing))
        }
    }
    Crossfade(tones, modifier.background(Color.Black), tween(580), label = "artwork") { (a, b) ->
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(a.copy(.96f), lerp(a, b, .55f).copy(.66f), lerp(Color(0xFF090A10), a, .25f))))
                .drawWithCache {
                    val d = drift.value
                    val light = Brush.radialGradient(
                        listOf(lerp(a, Color.White, .28f).copy(.78f), a.copy(0f)),
                        center = Offset(size.width * (.22f + .48f * d), size.height * (.22f + .14f * d)),
                        radius = size.width * 1.05f,
                    )
                    val low = Brush.radialGradient(
                        listOf(b.copy(.72f), b.copy(0f)),
                        center = Offset(size.width * (.88f - .40f * d), size.height * (.62f - .16f * d)),
                        radius = size.width * .98f,
                    )
                    onDrawBehind { drawRect(low); drawRect(light) }
                }
        ) {}
    }
}
