package com.wye.orbis.ui.audio

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// 从缩略图上、下两个区域取色。光晕在图层上移动，不逐帧解码或读取封面。
@Composable
fun PlayerMeshBackground(coverUrl: String?, seed: Int, isPlaying: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val fallback = remember(seed) { com.wye.orbis.ui.components.albumPalette(seed) }
    val tones by produceState(fallback[1] to fallback[4], coverUrl, seed) {
        val image = loadArtworkBitmap(context, coverUrl, 64)
        value = if (image == null || image.height < 2) {
            fallback[1] to fallback[4]
        } else withContext(Dispatchers.Default) {
            val half = image.height / 2
            fun tone(y: Int) = accentColorFromBitmap(android.graphics.Bitmap.createBitmap(image, 0, y, image.width, half))
            tone(0) to tone(half)
        }
    }
    val drift = remember { Animatable(0f) }
    val moving = isPlaying && com.wye.orbis.ui.theme.LocalAppearance.current.fluid
    LaunchedEffect(moving) {
        while (moving) {
            val end = if (drift.value < .5f) 1f else 0f
            drift.animateTo(end, tween(12500, easing = FastOutSlowInEasing))
        }
    }
    Crossfade(tones, modifier.clipToBounds().background(Color.Black), tween(580), label = "artwork") { (a, b) ->
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(a.copy(.96f), lerp(a,b,.55f).copy(.66f), lerp(Color(0xFF090A10), a, .25f))))) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                rotationZ = (drift.value - .5f) * 23f
                translationX = size.width * (drift.value - .5f) * .46f
                // Keep the rectangular layer outside the viewport throughout its rotation.
                scaleX = 2.15f
                scaleY = 1.22f
            }.drawWithCache {
                val light = Brush.radialGradient(listOf(lerp(a, Color.White, .32f).copy(.88f), a.copy(0f)),
                    Offset(size.width * .28f, size.height * .26f), size.height * .65f)
                val low = Brush.radialGradient(listOf(b.copy(.79f), b.copy(0f)),
                    Offset(size.width * .86f, size.height * .52f), size.height * .51f)
                onDrawBehind { drawRect(light); drawRect(low) }
            })
        }
    }
}
