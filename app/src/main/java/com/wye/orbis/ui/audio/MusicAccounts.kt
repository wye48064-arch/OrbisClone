package com.wye.orbis.ui.audio

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.wye.orbis.data.audio.*
import com.wye.orbis.ui.components.orbisMenuGlass
import io.github.neoruaa.glasmio.icons.SfIcon
import kotlinx.coroutines.*
import net.openid.appauth.AuthorizationService

private val GlassAccent = Color(0xFF93C8FF)

/**
 * 音源账号弹窗：与 SourceActionDialog / GlassPopupMenu 一致的深色液态玻璃面板。
 * 支持多音源同时登录（MeiloX 多平台账号模型），不再使用 Material AlertDialog 和裸 TextButton。
 */
@Composable
internal fun MusicAccountDialog(source: MusicSourceConfig, account: MusicAccount, close: () -> Unit) {
    val context = LocalContext.current
    val signedInIds by account.signedInIds.collectAsStateWithLifecycle()
    val names by account.accountNames.collectAsStateWithLifecycle()
    val thisSignedIn = source.id in signedInIds
    val otherCount = (signedInIds - source.id).size
    var scanning by rememberSaveable(source.id) { mutableStateOf(false) }
    val provider = remember { lazy { AuthorizationService(context) } }
    DisposableEffect(Unit) { onDispose { if (provider.isInitialized()) provider.value.dispose() } }
    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        account.finish(it.data, provider.value) { ok -> toast(if (ok) "已登录 ${source.name}" else "授权未完成") }
    }
    LaunchedEffect(thisSignedIn) { if (thisSignedIn) scanning = false }

    Dialog(onDismissRequest = close) {
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.widthIn(max = 336.dp).fillMaxWidth().orbisMenuGlass(shape).padding(horizontal = 20.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(GlassAccent.copy(.18f)), contentAlignment = Alignment.Center) {
                    SfIcon("music.note", null, tint = GlassAccent, size = 20.dp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(source.name, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp,
                        maxLines = 1)
                    Text(android.net.Uri.parse(source.baseUrl).host.orEmpty(), color = Color.White.copy(.62f), fontSize = 12.sp)
                }
                Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = close), contentAlignment = Alignment.Center) {
                    SfIcon("xmark", "关闭", tint = Color.White.copy(.8f), size = 15.dp)
                }
            }
            Spacer(Modifier.height(18.dp))

            when {
                thisSignedIn -> {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(.07f))
                            .border(.8.dp, Color.White.copy(.14f), RoundedCornerShape(14.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SfIcon("checkmark.circle.fill", null, tint = GlassAccent, size = 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("已登录 · ${names[source.id].orEmpty()}", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("授权仅在本次运行期间有效", color = Color.White.copy(.64f), fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    GlassDialogRow("退出此音源账号", accent = Color(0xFFFF7A7A)) { account.logout(source.id) }
                    GlassDialogRow("完成", primary = true) { close() }
                }
                scanning -> {
                    QrSignIn(source, account)
                    Spacer(Modifier.height(8.dp))
                    GlassDialogRow("取消扫码") { scanning = false }
                }
                source.oauth != null || source.qrLogin != null -> {
                    if (source.oauth != null) {
                        GlassCapsuleButton("person", "浏览器授权登录", primary = true) {
                            runCatching { launcher.launch(account.start(source, provider.value)) }
                                .onFailure { toast("无法打开授权页面") }
                        }
                    }
                    if (source.qrLogin != null) {
                        Spacer(Modifier.height(10.dp))
                        GlassCapsuleButton("qrcode.viewfinder", "扫码登录", primary = source.oauth == null) {
                            scanning = true
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("仅在本次运行期间保留授权，退出后清除。支持多个音源同时登录。",
                        color = Color.White.copy(.64f), fontSize = 12.sp, lineHeight = 18.sp)
                    if (otherCount > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text("当前已有另外 $otherCount 个音源账号处于登录状态", color = GlassAccent, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    GlassDialogRow("完成", primary = true) { close() }
                }
                else -> {
                    Text("此音源未提供 OAuth 或扫码登录接口，可直接使用搜索、歌单和播放功能。",
                        color = Color.White.copy(.78f), fontSize = 14.sp, lineHeight = 21.sp)
                    if (otherCount > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text("当前已有 $otherCount 个其他音源账号处于登录状态", color = GlassAccent, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    GlassDialogRow("完成", primary = true) { close() }
                }
            }
        }
    }
}

/**
 * 独立 Dialog 窗口没有 Activity 的 GlasmioBackdropHost，不能在里面放 GlasmioButton（会抛
 * IllegalStateException: Glass controls must be hosted by GlasmioBackdropHost）。
 * 这里用渐变描边玻璃胶囊 + 无涟漪弹簧按压形变实现同款液态质感。
 */
@Composable
private fun glassPressModifier(corner: RoundedCornerShape, onClick: () -> Unit): Modifier {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    return Modifier.graphicsLayer { scaleX = scale.value; scaleY = scale.value }
        .clip(corner)
        .pointerInput(onClick) {
            detectTapGestures(
                onPress = {
                    scope.launch { scale.animateTo(0.955f, spring(dampingRatio = 0.6f, stiffness = 520f)) }
                    val released = tryAwaitRelease()
                    scope.launch { scale.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 460f)) }
                    if (released) onClick()
                },
            )
        }
}

@Composable
private fun GlassCapsuleButton(icon: String, label: String, primary: Boolean = true, onClick: () -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    val bg = if (primary) Brush.verticalGradient(listOf(Color(0xFF5AB0FF).copy(.55f), Color(0xFF2E86E8).copy(.42f)))
        else Brush.verticalGradient(listOf(Color.White.copy(.11f), Color.White.copy(.06f)))
    Box(
        glassPressModifier(shape, onClick)
            .fillMaxWidth()
            .height(52.dp)
            .background(bg, shape)
            .border(1.dp, if (primary) GlassAccent.copy(.55f) else Color.White.copy(.2f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SfIcon(icon, null, tint = Color.White, size = 17.dp)
            Spacer(Modifier.width(8.dp))
            Text(label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun GlassDialogRow(label: String, primary: Boolean = false, accent: Color = Color.White, onClick: () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    Box(
        glassPressModifier(shape, onClick)
            .fillMaxWidth().padding(top = 10.dp).heightIn(min = 48.dp)
            .background(if (primary) GlassAccent.copy(.16f) else Color.White.copy(.06f), shape)
            .border(.8.dp, if (primary) GlassAccent.copy(.34f) else Color.White.copy(.12f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (primary) GlassAccent else accent, fontSize = 15.sp, fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun QrSignIn(source: MusicSourceConfig, account: MusicAccount) {
    var attempt by remember { mutableIntStateOf(0) }
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var message by remember { mutableStateOf("") }
    var retry by remember { mutableStateOf(false) }
    LaunchedEffect(source, attempt) {
        retry = false
        image = null
        message = "正在获取二维码…"
        try {
            account.scan(source) { url, state ->
                if (url != null && image == null) {
                    val codes = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 512, 512)
                    val pixels = IntArray(512 * 512) { if (codes[it % 512, it / 512]) -0x1000000 else -1 }
                    image = Bitmap.createBitmap(pixels, 512, 512, Bitmap.Config.ARGB_8888)
                }
                message = state
            }
        } catch (e: Exception) {
            ensureActive()
            image = null
            message = if (e is TimeoutCancellationException) "二维码已过期" else "授权未完成或二维码已失效"
            retry = true
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(212.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(11.dp),
            contentAlignment = Alignment.Center,
        ) {
            val code = image
            when {
                code != null -> Image(code.asImageBitmap(), "音乐账号授权二维码", Modifier.size(190.dp))
                retry -> SfIcon("qrcode.viewfinder", null, tint = Color(0xFF9AA0A6), size = 72.dp)
                else -> CircularProgressIndicator(Modifier.size(28.dp), color = GlassAccent, strokeWidth = 2.5.dp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(message, color = Color.White.copy(.86f), fontSize = 13.sp)
        if (retry) {
            Spacer(Modifier.height(10.dp))
            GlassDialogRow("重新获取二维码", primary = true) { attempt++ }
        }
    }
}
