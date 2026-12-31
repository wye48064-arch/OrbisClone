package com.wye.orbis.plugin.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.GeolocationPermissions
import android.webkit.JsPromptResult
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.webkit.WebViewCompat
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.ljyh.mei.data.network.AccountCaptchaWebView
import com.ljyh.mei.data.network.NeteaseUrsCaptcha
import com.ljyh.mei.source.api.MusicProvider
import com.ljyh.mei.source.api.PageRequest
import com.ljyh.mei.source.api.PlaylistCapability
import com.ljyh.mei.source.api.SourceAccount
import com.ljyh.mei.source.api.SourceErrorCode
import com.ljyh.mei.source.api.SourceException
import com.ljyh.mei.source.api.SourcePlaylist
import com.ljyh.mei.source.api.SourceStatus
import com.ljyh.mei.source.platform.SourcePlatformEffects
import com.ljyh.mei.source.platform.SourcePlatformRequest
import com.ljyh.mei.source.platform.SourceWebPromptBridge
import com.ljyh.mei.source.platform.SourceWebRequest
import com.ljyh.mei.source.platform.SourceWebTransport
import com.ljyh.mei.source.platform.createSourceWebProfile
import com.ljyh.mei.source.platform.flushSourceWebProfile
import com.ljyh.mei.source.script.InstalledPlugin
import com.ljyh.mei.source.script.PluginManifest
import com.ljyh.mei.source.update.CompatibilityMarketEntry
import com.ljyh.mei.source.update.SourceMarketItem
import com.ljyh.mei.source.update.SourceUpdateState
import com.wye.orbis.plugin.OrbisPluginHost
import com.wye.orbis.ui.components.OrbisDialog
import com.wye.orbis.ui.components.OrbisTopBar
import com.wye.orbis.ui.theme.LabelPrimary
import com.wye.orbis.ui.theme.LabelSecondary
import com.wye.orbis.ui.theme.PureBlack
import com.wye.orbis.ui.theme.SurfaceElevated
import com.wye.orbis.ui.theme.SystemBlue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * MeiloX 宿主效果全局挂载点（挂在 OrbisApp 根布局）：
 * - files.pick：系统文件选择器（返回 Keystore 保护的临时文件句柄）
 * - sdk.call / netease.ursCaptcha：网易云 URS 滑块验证
 * - sdk.call / netease.accountCaptcha：账号绑定验证码（隔离 WebView profile）
 * - sms.compose：上行短信确认（展示号码与正文，用户确认后返回状态）
 * - web.pending（web.auth）：按插件隔离 MultiProfile WebView 登录页
 * 全部使用 Orbis 统一弹窗与纯 Compose 材质组件，不引入额外 Glasmio shader，保证帧率稳定。
 */
@Composable
internal fun PluginEffectHost(host: OrbisPluginHost) {
    val effects = host.platformEffects
    val pending by effects.pending.collectAsStateWithLifecycle(initialValue = null)
    val page by effects.web.pending.collectAsStateWithLifecycle(initialValue = null)
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        onDispose { host.platformEffects.pending.value?.fail(SourceErrorCode.CANCELLED) }
    }

    var pickerOwner by remember { mutableStateOf<SourcePlatformRequest?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val owner = pickerOwner
        pickerOwner = null
        if (owner?.active == true) {
            if (uri == null) owner.fail(SourceErrorCode.CANCELLED)
            else coroutineScope.launch {
                try {
                    val result = withContext(Dispatchers.IO) { effects.selected(owner, uri) }
                    owner.finish(result)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Throwable) {
            if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error; owner.fail(SourceErrorCode.UNAVAILABLE) }
            }
        }
    }

    LaunchedEffect(pending, pickerOwner) {
        val request = pending ?: return@LaunchedEffect
        if (request.effect.type == "files.pick" && pickerOwner == null) {
            pickerOwner = request
            val arr = runCatching {
                request.effect.parameters.getAsJsonArray("mimeTypes")?.mapNotNull { el ->
                    el?.takeIf { it.isJsonPrimitive }?.asString
                }?.filter { it.isNotBlank() }?.toTypedArray()
            }.getOrNull()
            val mime = if (!arr.isNullOrEmpty()) arr else arrayOf("*/*")
            try {
                filePicker.launch(mime)
            } catch (error: Throwable) {
            if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error
                pickerOwner = null
                request.fail(SourceErrorCode.UNAVAILABLE)
            }
        } else if (request.effect.type == "sdk.call") {
            val name = request.effect.parameters.get("name")?.takeIf { it.isJsonPrimitive }?.let { p -> runCatching { p.asString }.getOrNull() }
            if (name == "netease.ursCaptcha") {
                val activity = context.findActivityCompat() ?: run { request.fail(SourceErrorCode.UNAVAILABLE); return@LaunchedEffect }
                try {
                    val type = request.effect.parameters.getAsJsonObject("arguments")?.get("captchaType")?.asString.orEmpty()
                    val value = NeteaseUrsCaptcha.validate(activity, type, request.scope.token)
                    request.finish(JsonPrimitive(value))
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: SourceException) { request.fail(error.code) }
                catch (error: Throwable) {
            if (error is CancellationException && error !is kotlinx.coroutines.TimeoutCancellationException) throw error; request.fail(SourceErrorCode.UNAVAILABLE) }
            }
        } else if (request.effect.type == "qr.scan" || request.effect.type == "qqmusic.qrLogin") {
            // 未引入相机扫码 SDK 的效果优雅降级（不影响移动端扫码登录与网页登录）
            request.fail(SourceErrorCode.UNSUPPORTED)
        }
    }

    // 账号绑定验证码
    val captchaReq = pending?.takeIf {
        it.effect.type == "sdk.call" && runCatching { it.effect.parameters.get("name")?.takeIf { p -> p.isJsonPrimitive }?.asString }.getOrNull() == "netease.accountCaptcha"
    }
    if (captchaReq != null) {
        key(captchaReq) { PluginAccountCaptchaDialog(captchaReq) }
    }

    // 上行短信确认
    val smsReq = pending?.takeIf { it.effect.type == "sms.compose" }
    if (smsReq != null) {
        key(smsReq) { PluginSmsComposeDialog(smsReq) }
    }

    // WebView 隔离网页登录/授权
    if (page != null) {
        Dialog(
            onDismissRequest = { page?.fail(SourceErrorCode.CANCELLED) },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
        ) {
            PluginWebAuthContent(effects, page!!, Modifier.fillMaxSize())
        }
    }
}

private tailrec fun Context.findActivityCompat(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityCompat()
    else -> null
}

@Composable
private fun PluginAccountCaptchaDialog(request: SourcePlatformRequest) {
    var attempt by remember(request) { mutableIntStateOf(0) }
    var challengeHeight by remember(request, attempt) { mutableIntStateOf(0) }
    var failed by remember(request, attempt) { mutableStateOf(false) }
    val loading = challengeHeight == 0 && !failed
    LaunchedEffect(request, attempt, loading) {
        if (loading) {
            delay(20_000)
            failed = true
        }
    }
    OrbisDialog(
        onDismissRequest = { request.fail(SourceErrorCode.CANCELLED) },
        containerColor = SurfaceElevated,
        title = { Text("安全验证", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    if (failed) "验证码加载超时，可点击重试" else "请在下方完成滑块或拼图验证",
                    color = LabelSecondary, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                if (!failed) {
                    BoxWithConstraints(
                        Modifier.fillMaxWidth().height(if (loading) 56.dp else challengeHeight.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val width = maxWidth.value.toInt().coerceAtLeast(200)
                        key(request, attempt, width) {
                            AndroidView(
                                factory = { ctx ->
                                    AccountCaptchaWebView(ctx).apply {
                                        runCatching {
                                            loadChallenge(
                                                namespace = "${request.scope.token}:$attempt:$width",
                                                width = width,
                                                onReady = { height -> challengeHeight = height.coerceIn(160, 320) },
                                                onFailed = { failed = true },
                                                onValidated = { request.finish(JsonPrimitive(it)) },
                                            )
                                        }.onFailure { failed = true }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().requiredHeight(if (loading) 240.dp else challengeHeight.dp)
                                    .alpha(if (loading) 0f else 1f),
                                onRelease = { view -> runCatching { view.closeChallenge() } },
                            )
                        }
                        if (loading) CircularProgressIndicator(Modifier.height(24.dp), color = SystemBlue, strokeWidth = 2.dp)
                    }
                }
            }
        },
        confirmButton = {
            Row {
                if (failed) {
                    TextButton(onClick = { failed = false; challengeHeight = 0; attempt++ }) { Text("重试", color = SystemBlue) }
                }
                TextButton(onClick = { request.fail(SourceErrorCode.CANCELLED) }) { Text("取消", color = LabelSecondary) }
            }
        },
    )
}

@Composable
private fun PluginSmsComposeDialog(request: SourcePlatformRequest) {
    val destination = request.effect.parameters.get("destination")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    val body = request.effect.parameters.get("body")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    val valid = destination.length in 1..64 && destination.removePrefix("+").all { it in '0'..'9' } &&
        destination.removePrefix("+").isNotEmpty() && body.length in 1..1000 && '\u0000' !in body
    LaunchedEffect(request) { if (!valid) request.fail(SourceErrorCode.INVALID_RESPONSE) }
    if (!valid) return
    val ctx = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    OrbisDialog(
        onDismissRequest = { request.fail(SourceErrorCode.CANCELLED) },
        containerColor = SurfaceElevated,
        title = { Text("需要发送验证短信", color = LabelPrimary, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text("账号安全策略要求本机向指定号码发送一条上行短信以完成验证。请复制短信内容并在手机短信 App 中发送：",
                    color = LabelSecondary, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(12.dp))
                Column(Modifier.fillMaxWidth().background(PureBlack.copy(alpha = 0.6f), androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(12.dp)) {
                    Text("收件号码：$destination", color = LabelPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text("短信内容：$body", color = LabelPrimary, fontSize = 14.sp, lineHeight = 20.sp)
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    runCatching {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("OrbisSms", "$destination\n$body"))
                    }
                    copied = true
                }) { Text(if (copied) "已复制号码与短信内容" else "复制号码与短信内容", color = SystemBlue) }
            }
        },
        confirmButton = {
            TextButton(onClick = { request.finish(JsonObject().apply { addProperty("status", "sent") }) }) {
                Text("我已发送", color = SystemBlue)
            }
        },
        dismissButton = {
            TextButton(onClick = { request.fail(SourceErrorCode.CANCELLED) }) { Text("取消", color = LabelSecondary) }
        },
    )
}

@Composable
private fun PluginWebAuthContent(effects: SourcePlatformEffects, page: SourceWebRequest, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val dark = true
    val neteaseAccountPage = page.scope.providerId == "netease"
    var title by remember(page) { mutableStateOf(page.recipe.title) }
    var webView by remember(page) { mutableStateOf<WebView?>(null) }
    var transport by remember(page) { mutableStateOf<SourceWebTransport?>(null) }
    var bridge by remember(page) { mutableStateOf<SourceWebPromptBridge?>(null) }
    var canGoBack by remember(page) { mutableStateOf(false) }
    var canPanHorizontally by remember(page) { mutableStateOf(false) }
    var progress by remember(page) { mutableIntStateOf(0) }
    var pageError by remember(page) { mutableStateOf(false) }
    var initialized by remember(page) { mutableStateOf(false) }
    var finishing by remember(page) { mutableStateOf(false) }
    var lastGesture by remember(page) { mutableStateOf(0L) }
    var fileCallback by remember(page) { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var fileOrigin by remember(page) { mutableStateOf<String?>(null) }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileCallback
        val origin = fileOrigin
        fileCallback = null
        fileOrigin = null
        val selected = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)?.toList().orEmpty()
        val network = transport
        if (callback != null && origin != null && network != null && page.isActive && selected.isNotEmpty()) {
            coroutineScope.launch {
                try {
                    withContext(Dispatchers.IO) { network.registerSelectedFiles(context, selected, origin) }
                    page.scope.ensureCurrent()
                    callback.onReceiveValue(selected.toTypedArray())
                } catch (cancelled: CancellationException) {
                    runCatching { callback.onReceiveValue(null) }
                    throw cancelled
                } catch (_: Exception) { runCatching { callback.onReceiveValue(null) } }
            }
        } else runCatching { callback?.onReceiveValue(null) }
    }

    val finish: () -> Unit = {
        if (!finishing && page.isActive) {
            finishing = true
            coroutineScope.launch {
                try {
                    val cookies = transport?.selectedCookies() ?: JsonObject()
                    if (!page.recipe.acceptsCookieResult(cookies)) {
                        pageError = true
                        finishing = false
                    } else page.finish(cookies)
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { page.fail(SourceErrorCode.PLUGIN) }
            }
        }
    }
    val goBack: () -> Unit = {
        if (webView?.canGoBack() == true) webView?.goBack()
        else if (page.recipe.auth) page.fail(SourceErrorCode.CANCELLED)
        else finish()
    }
    BackHandler { goBack() }

    Column(modifier.background(PureBlack).imePadding().navigationBarsPadding()) {
        OrbisTopBar(
            title = title.ifBlank { "网页登录" },
            onBack = goBack,
            showRule = true,
            actions = {
                TextButton(onClick = { pageError = false; webView?.reload() }, enabled = initialized && !finishing) {
                    Text("刷新", color = SystemBlue, fontSize = 14.sp)
                }
                if (page.recipe.auth) {
                    TextButton(onClick = finish, enabled = initialized && !finishing) {
                        Text("完成", color = SystemBlue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.fillMaxWidth(0.02f))
            },
        )
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { viewContext ->
                    WebView(viewContext).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        val profile = try {
                            createSourceWebProfile(context, page.profileName, page.browserProfileName).also {
                                WebViewCompat.setProfile(this, page.browserProfileName)
                            }
                        } catch (_: Exception) {
                            destroy()
                            page.fail(SourceErrorCode.UNAVAILABLE)
                            return@apply
                        }
                        runCatching {
                            profile.serviceWorkerController.serviceWorkerWebSettings.apply {
                                blockNetworkLoads = false
                                allowFileAccess = false
                                allowContentAccess = false
                                cacheMode = WebSettings.LOAD_DEFAULT
                            }
                        }
                        val network = SourceWebTransport(page, profile.cookieManager)
                        val promptScope = CoroutineScope(coroutineScope.coroutineContext + SupervisorJob(coroutineScope.coroutineContext[Job]))
                        transport = network
                        settings.apply {
                            page.recipe.userAgentSuffix?.let { userAgentString = "$userAgentString $it" }
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            blockNetworkLoads = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                            useWideViewPort = true
                            loadWithOverviewMode = true
                            allowFileAccess = false
                            allowContentAccess = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                            javaScriptCanOpenWindowsAutomatically = false
                            setSupportMultipleWindows(false)
                            setSupportZoom(true)
                            builtInZoomControls = true
                            displayZoomControls = false
                            mediaPlaybackRequiresUserGesture = true
                        }
                        profile.cookieManager.setAcceptCookie(true)
                        profile.cookieManager.setAcceptThirdPartyCookies(this, true)
                        setDownloadListener { _, _, _, _, _ -> }
                        setOnTouchListener { _, event ->
                            if (event.actionMasked == MotionEvent.ACTION_UP) lastGesture = SystemClock.elapsedRealtime()
                            false
                        }
                        setOnScrollChangeListener { _, _, _, _, _ ->
                            canPanHorizontally = canScrollHorizontally(-1) || canScrollHorizontally(1)
                        }
                        val open: suspend (String, Boolean) -> Boolean = { value, gesture ->
                            try {
                                if (!page.isActive) {
                                    false
                                } else {
                                    page.scope.ensureCurrent()
                                    val target = runCatching { page.recipe.checkedPageUrl(value, url) }.getOrNull()
                                    if (target != null) { loadUrl(target); true }
                                    else {
                                        val navigation = page.recipe.navigation(value, page.owner)
                                        val mapped = if (gesture && navigation != null) page.owner.navigate(navigation) else null
                                        if (mapped == null) false else {
                                            page.scope.ensureCurrent()
                                            if (!page.isActive) false else {
                                                loadUrl(page.recipe.checkedPageUrl(mapped))
                                                true
                                            }
                                        }
                                    }
                                }
                            } catch (_: Throwable) {
                                false
                            }
                        }
                        val prompts = SourceWebPromptBridge(viewContext, page, network, promptScope, dark,
                            setTitle = { title = it }, open = open, closePage = goBack,
                            hasRecentGesture = { lastGesture > 0 && SystemClock.elapsedRealtime() - lastGesture in 0..1500 })
                        bridge = prompts
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                handleNavigation(request.url)

                            @Deprecated("Required for WebView implementations using the legacy callback")
                            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                                handleNavigation(Uri.parse(url))

                            private fun handleNavigation(url: Uri): Boolean {
                                if (!page.isActive) return true
                                if (neteaseAccountPage && url.scheme == "orpheus") {
                                    if (url.host == "openurl") {
                                        val target = url.getQueryParameter("url")
                                        val checked = target?.let { runCatching { page.recipe.checkedPageUrl(it) }.getOrNull() }
                                        if (checked != null) coroutineScope.launch { open(checked, false) }
                                    } else if (page.recipe.navigation(url.toString(), page.owner) != null &&
                                        lastGesture > 0 && SystemClock.elapsedRealtime() - lastGesture in 0..1500
                                    ) {
                                        coroutineScope.launch { open(url.toString(), true) }
                                    }
                                    return true
                                }
                                return false
                            }
                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                pageError = false
                                canGoBack = view.canGoBack()
                            }
                            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) { canGoBack = view.canGoBack() }
                            override fun onPageFinished(view: WebView, url: String?) {
                                canGoBack = view.canGoBack()
                                canPanHorizontally = view.canScrollHorizontally(-1) || view.canScrollHorizontally(1)
                            }
                            override fun onScaleChanged(view: WebView, oldScale: Float, newScale: Float) {
                                canPanHorizontally = view.canScrollHorizontally(-1) || view.canScrollHorizontally(1)
                            }
                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) pageError = true
                            }
                            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                if (request.isForMainFrame) pageError = true
                            }
                            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) { handler.cancel() }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onJsPrompt(view: WebView, url: String?, message: String?, defaultValue: String?, result: JsPromptResult): Boolean =
                                try {
                                    prompts.onPrompt(view, url, message, result)
                                } catch (_: Throwable) {
                                    runCatching { result.cancel() }
                                    true
                                }
                            override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress }
                            override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
                            override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback) {
                                callback.invoke(origin, false, false)
                            }
                            override fun onShowFileChooser(wv: WebView?, callback: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean {
                                if (callback == null || params == null || !page.isActive || fileCallback != null) {
                                    callback?.onReceiveValue(null)
                                    return true
                                }
                                try {
                                    fileOrigin = network.fileChooserOrigin(wv?.url ?: page.recipe.url)
                                    fileCallback = callback
                                    filePicker.launch(params.createIntent())
                                } catch (_: Exception) {
                                    fileCallback = null
                                    fileOrigin = null
                                    callback.onReceiveValue(null)
                                }
                                return true
                            }
                        }
                        webView = this
                        val view = this
                        try {
                            page.attach {
                                runCatching { fileCallback?.onReceiveValue(null) }
                                fileCallback = null
                                fileOrigin = null
                                runCatching { promptScope.cancel() }
                                runCatching { network.close() }
                                runCatching { prompts.close() }
                                runCatching { view.stopLoading() }
                                runCatching { view.webChromeClient = null }
                                runCatching { view.destroy() }
                                if (page.browserProfileName == page.profileName) runCatching { flushSourceWebProfile(profile) }
                            }
                        } catch (_: Throwable) {
                            page.fail(SourceErrorCode.UNAVAILABLE)
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            if (!initialized || progress in 1..99) {
                LinearProgressIndicator(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = SystemBlue)
            }
            if (pageError) {
                Column(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().background(SurfaceElevated).padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("页面加载异常，可点击刷新或继续尝试登录", color = LabelPrimary, fontSize = 12.sp)
                    TextButton(onClick = { pageError = false; webView?.reload() }) { Text("重新加载", color = SystemBlue) }
                }
            }
        }
    }

    LaunchedEffect(webView, transport) {
        val view = webView ?: return@LaunchedEffect
        val network = transport ?: return@LaunchedEffect
        try {
            withContext(Dispatchers.IO) { network.installCookies() }
            page.scope.ensureCurrent()
            initialized = true
            if (page.isActive) {
                if (neteaseAccountPage) {
                    view.loadUrl(page.recipe.url, mapOf("X-Requested-With" to "com.netease.cloudmusic"))
                } else {
                    view.loadUrl(page.recipe.url)
                }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Throwable) { runCatching { page.fail(SourceErrorCode.PLUGIN) } }
    }
    DisposableEffect(page) { onDispose { runCatching { page.dispose() } } }
}
