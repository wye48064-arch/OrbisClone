package com.wye.orbis.ui.audio

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.wye.orbis.data.audio.*
import kotlinx.coroutines.*
import net.openid.appauth.AuthorizationService

@Composable
internal fun MusicAccountDialog(source: MusicSourceConfig, account: MusicAccount, close: () -> Unit) {
    val context = LocalContext.current
    val signedIn by account.signedIn.collectAsStateWithLifecycle()
    val name by account.displayName.collectAsStateWithLifecycle()
    var scanning by rememberSaveable { mutableStateOf(false) }
    val provider = remember { lazy { AuthorizationService(context) } }
    DisposableEffect(Unit) { onDispose { if (provider.isInitialized()) provider.value.dispose() } }
    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        account.finish(it.data, provider.value) { ok -> toast(if (ok) "已登录" else "授权未完成") }
    }
    AlertDialog(onDismissRequest = close,
        title = { Text(source.name) },
        text = {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(android.net.Uri.parse(source.baseUrl).host.orEmpty(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(14.dp))
                when {
                    signedIn == source.id -> {
                        Text("已登录 · " + name.orEmpty())
                        TextButton({ account.logout(); close() }) { Text("退出登录") }
                    }
                    signedIn != null -> {
                        Text("当前账号 · " + name.orEmpty())
                        TextButton({ account.logout() }) { Text("退出当前账号，切换授权") }
                    }
                    scanning -> QrSignIn(source, account)
                    else -> {
                        if (source.oauth != null) TextButton({
                            runCatching { launcher.launch(account.start(source, provider.value)) }
                                .onFailure { toast("无法打开授权页面") }
                        }) { Text("浏览器授权登录") }
                        if (source.qrLogin != null) TextButton({ scanning = true }) { Text("扫码登录") }
                        Text("仅在本次运行期间保留授权，退出后清除。", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(if (scanning && signedIn == null) "取消" else "完成") } })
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
    val code = image
    if (retry) TextButton({ attempt++ }) { Text("重新获取") }
    else if (code != null) Image(code.asImageBitmap(), "音乐账号授权二维码", Modifier.size(210.dp))
    else CircularProgressIndicator()
    Text(message, Modifier.padding(top = 10.dp))
}
