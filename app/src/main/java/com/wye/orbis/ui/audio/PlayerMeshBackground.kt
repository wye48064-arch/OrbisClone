package com.wye.orbis.ui.audio

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import com.wye.orbis.ui.theme.PureBlack
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * 播放页流动背景（mesh / fluid background），移植精简自 MeiloX/MeiloX 的 ui/component/FluidBackground
 * 与 component/mesh/{ShaderSource, MeshGradientRenderer, MeshFrameClock}（Apache-2.0）：
 * - 保留 AGSL 对专辑封面做多轨道旋转采样（primary / upper / lower orbits）、噪点混合、对比度/饱和度/缩放与暗角的思路；
 * - 音频节拍响应（beatMeter）与歌词层 backdrop 在 Orbis 中简化为「播放时流动、暂停时定格」；
 * - API 33+ 使用 RuntimeShader，API 31-32 回退为 Compose 径向渐变流动背景，不崩溃。
 */
private const val MESH_SHADER = """
uniform shader albumTexture;
uniform float2 resolution;
uniform float2 artworkSize;
uniform float4 primaryAndUpperOrbits;
uniform float4 lowerOrbitAndAnchor;
uniform float3 toneAndZoom;

float2 rotateOrbit(float2 p, float2 cs) {
    return float2(p.x * cs.x - p.y * cs.y, p.x * cs.y + p.y * cs.x);
}

float hash21(float2 p) {
    return fract(sin(dot(p, float2(127.1, 311.7))) * 43758.5453);
}

float valueNoise(float2 p) {
    float2 i = floor(p);
    float2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash21(i);
    float b = hash21(i + float2(1.0, 0.0));
    float c = hash21(i + float2(0.0, 1.0));
    float d = hash21(i + float2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float3 sampleArtwork(float2 q) {
    float zoom = max(toneAndZoom.z, 0.65);
    // 放大封面中心区域，四周由 BitmapShader MIRROR 镜像延展，旋转时不露边、不出现纯黑块
    float2 uv = q * (0.82 / zoom) + float2(0.5, 0.5);
    return float3(albumTexture.eval(uv * artworkSize).rgb);
}

half4 main(float2 fragCoord) {
    float2 res = max(resolution, float2(1.0, 1.0));
    float2 p = (fragCoord - res * 0.5) / max(res.x, res.y);

    float2 q1 = rotateOrbit(p, primaryAndUpperOrbits.xy);
    float2 q2 = rotateOrbit(p, primaryAndUpperOrbits.zw) * 1.18;
    float2 q3 = rotateOrbit(p, lowerOrbitAndAnchor.xy) * 0.86;
    q1 += lowerOrbitAndAnchor.zw;
    q2 -= lowerOrbitAndAnchor.zw * 1.35;

    float3 c1 = sampleArtwork(q1);
    float3 c2 = sampleArtwork(q2);
    float3 c3 = sampleArtwork(q3);

    float n = valueNoise(p * 3.4 + float2(primaryAndUpperOrbits.x, lowerOrbitAndAnchor.y) * 1.8);
    float w2 = clamp(0.32 + 0.18 * n, 0.12, 0.54);
    float w3 = clamp(0.20 + 0.12 * (1.0 - n), 0.08, 0.38);
    float3 rgb = c1 * (1.0 - w2 - w3) + c2 * w2 + c3 * w3;

    // 轻微提亮与饱和度，保留封面纹理与色相
    float luma = dot(rgb, float3(0.299, 0.587, 0.114));
    rgb = mix(float3(luma, luma, luma), rgb, toneAndZoom.y);
    rgb = (rgb - 0.5) * toneAndZoom.x + 0.5;

    float vig = smoothstep(1.15, 0.18, length(p));
    rgb *= mix(0.74, 1.06, vig);
    rgb += (hash21(fragCoord * 0.7 + float2(primaryAndUpperOrbits.y, lowerOrbitAndAnchor.x)) - 0.5) * 0.022;
    rgb = clamp(rgb, 0.0, 1.0);
    return half4(rgb.r, rgb.g, rgb.b, 1.0);
}
"""

/** 生成占位封面纹理：用封面种子色做柔和色块，给占位歌曲也能看到流动背景 */
fun placeholderMeshBitmap(accent: Color, seed: Int): Bitmap {
    val size = 96
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val random = Random(seed)
    val base = android.graphics.Color.rgb(
        (accent.red * 255).toInt().coerceIn(0, 255),
        (accent.green * 255).toInt().coerceIn(0, 255),
        (accent.blue * 255).toInt().coerceIn(0, 255),
    )
    canvas.drawColor(base)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    repeat(7) { i ->
        val light = i % 2 == 0
        paint.color = android.graphics.Color.argb(
            if (light) 90 else 120,
            (base and 0xFF).let { r -> if (light) (r + 45).coerceAtMost(255) else (r * 0.35).toInt() },
            ((base shr 8) and 0xFF).let { g -> if (light) (g + 45).coerceAtMost(255) else (g * 0.35).toInt() },
            ((base shr 16) and 0xFF).let { b -> if (light) (b + 45).coerceAtMost(255) else (b * 0.35).toInt() },
        )
        val cx = random.nextFloat() * size
        val cy = random.nextFloat() * size
        val radius = size * (0.18f + random.nextFloat() * 0.30f)
        canvas.drawCircle(cx, cy, radius, paint)
    }
    return bitmap
}

@Composable
fun PlayerMeshBackground(
    coverUrl: String?,
    seed: Int,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fallbackAccent = remember(seed) { seedAccent(seed) }
    // 保留上一张纹理直到新封面加载完成，再 600ms 交叉淡入，切歌不闪白/闪黑
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(coverUrl, seed) {
        val loaded = loadArtworkBitmap(context, coverUrl, 256)
        bitmap = loaded ?: placeholderMeshBitmap(fallbackAccent, seed)
    }
    val accent by produceState(initialValue = fallbackAccent, key1 = bitmap) {
        value = bitmap?.let { accentColorFromBitmap(it) } ?: fallbackAccent
    }

    Crossfade(targetState = bitmap, animationSpec = tween(600), label = "player-mesh-cover") { current ->
        if (current == null) {
            Box(
                modifier = modifier.background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.72f), accent.copy(alpha = 0.35f), PureBlack),
                    ),
                ),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            MeshShaderCanvas(bitmap = current, isPlaying = isPlaying, accent = accent, modifier = modifier)
        } else {
            FallbackFluidCanvas(accent = accent, isPlaying = isPlaying, modifier = modifier)
        }
    }
}

@Composable
private fun MeshShaderCanvas(
    bitmap: Bitmap,
    isPlaying: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    // AGSL 编译失败时不让播放页崩：退回径向流动背景
    val shader = remember(bitmap) {
        runCatching {
            RuntimeShader(MESH_SHADER).apply {
                setInputShader(
                    "albumTexture",
                    BitmapShader(bitmap, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR),
                )
                setFloatUniform("artworkSize", floatArrayOf(bitmap.width.toFloat(), bitmap.height.toFloat()))
            }
        }.getOrNull()
    }
    if (shader == null) {
        FallbackFluidCanvas(accent = accent, isPlaying = isPlaying, modifier = modifier)
        return
    }
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            var last = withFrameNanos { it }
            while (isActive) {
                withFrameNanos { now ->
                    val delta = (now - last).coerceIn(0L, 100_000_000L)
                    time.floatValue += delta / 1_000_000_000f
                    last = now
                }
            }
        }
    }
    val paint = remember(shader) { Paint().apply { this.shader = shader; isAntiAlias = false } }

    Canvas(modifier = modifier) {
        val t = time.floatValue
        val a1 = t * 0.075f
        val a2 = -t * 0.052f + 1.3f
        val a3 = t * 0.040f + 2.4f
        shader.setFloatUniform("resolution", floatArrayOf(size.width, size.height))
        shader.setFloatUniform(
            "primaryAndUpperOrbits",
            floatArrayOf(cos(a1), sin(a1), cos(a2), sin(a2)),
        )
        shader.setFloatUniform(
            "lowerOrbitAndAnchor",
            floatArrayOf(cos(a3), sin(a3), 0.10f * cos(t * 0.030f), 0.08f * sin(t * 0.025f)),
        )
        shader.setFloatUniform(
            "toneAndZoom",
            floatArrayOf(1.06f, 1.16f, 1.0f + 0.04f * sin(t * 0.12f)),
        )
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
    }
}

/** API 31-32 回退：同样在播放时缓慢流动的径向色团，颜色来自封面主色 */
@Composable
private fun FallbackFluidCanvas(
    accent: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            var last = withFrameNanos { it }
            while (isActive) {
                withFrameNanos { now ->
                    time.floatValue += (now - last).coerceIn(0L, 100_000_000L) / 1_000_000_000f
                    last = now
                }
            }
        }
    }
    Canvas(modifier = modifier) {
        drawRect(PureBlack)
        val t = time.floatValue
        val w = size.width
        val h = size.height
        val lighter = Color(
            red = (accent.red * 0.75f + 0.25f).coerceIn(0f, 1f),
            green = (accent.green * 0.75f + 0.25f).coerceIn(0f, 1f),
            blue = (accent.blue * 0.75f + 0.25f).coerceIn(0f, 1f),
            alpha = 1f,
        )
        val centers = listOf(
            Offset(w * (0.32f + 0.12f * cos(t * 0.17f)), h * (0.28f + 0.08f * sin(t * 0.13f))),
            Offset(w * (0.72f + 0.10f * sin(t * 0.11f)), h * (0.52f + 0.10f * cos(t * 0.15f))),
            Offset(w * (0.46f + 0.14f * cos(t * 0.09f + 1.6f)), h * (0.78f + 0.06f * sin(t * 0.12f))),
        )
        drawRect(
            Brush.verticalGradient(
                listOf(accent.copy(alpha = 0.9f), accent.copy(alpha = 0.55f), PureBlack),
            ),
        )
        centers.forEachIndexed { i, center ->
            val color = if (i == 1) lighter.copy(alpha = 0.55f) else accent.copy(alpha = 0.62f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color, PureBlack.copy(alpha = 0f)),
                    center = center,
                    radius = w * (0.72f + 0.06f * sin(t * 0.1f + i)),
                ),
                radius = w * 0.78f,
                center = center,
            )
        }
    }
}