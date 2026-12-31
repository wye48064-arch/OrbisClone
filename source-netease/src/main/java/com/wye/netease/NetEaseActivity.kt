package com.wye.netease

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.util.AtomicFile
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.webkit.*
import android.widget.*
import java.io.File

/** Dedicated, non-exported process. No native JS bridge, cookie export or access to login fields. */
class NetEaseActivity : Activity() {
    companion object {
        const val CLEAR = "clear"
        private const val SYNC = """
          (() => {
            if (location.origin !== 'https://music.163.com') return;
            window.orbisLibrary = null;
            async function read(path) {
              const response = await fetch(path, {mode:'same-origin', cache:'no-store'});
              const body = await response.json();
              if (body.code !== 200) throw Error();
              return body;
            }
            (async () => {
              const {profile} = await read('/api/nuser/account/get');
              if (!profile || !Number.isSafeInteger(profile.userId)) {
                window.orbisLibrary = 'login'; return;
              }
              const playlists = [];
              for (let offset=0; offset<5000;) {
                const page = await read('/api/user/playlist?uid='+profile.userId+'&limit=100&offset='+offset);
                for (const {id,name,coverImgUrl,trackCount} of page.playlist)
                  playlists.push({id,name,coverImgUrl,trackCount});
                if (!page.more || !page.playlist.length) break;
                offset += page.playlist.length;
              }
              window.orbisLibrary = {nickname:profile.nickname, playlists};
            })().catch(() => window.orbisLibrary = 'failed');
          })()
        """

        private fun cache(context: Context) = AtomicFile(File(context.noBackupFilesDir, "netease-library.json"))
        fun read(context: Context) = runCatching { NetEase.library(cache(context).readFully().decodeToString()) }.getOrNull()
    }

    private var adjustedZoom = false
    private lateinit var web: WebView
    private lateinit var sync: Button
    private lateinit var status: TextView
    private fun official(uri: Uri) = uri.scheme == "https" && uri.host == "music.163.com" && uri.port in listOf(-1, 443)
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (intent.getBooleanExtra(CLEAR, false)) {
            WebStorage.getInstance().deleteAllData()
            CookieManager.getInstance().removeAllCookies {
                CookieManager.getInstance().flush()
                cache(this).delete()
                setResult(RESULT_OK)
                finish()
            }
            return
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setOnApplyWindowInsetsListener { view, insets ->
                val pad = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                view.setPadding(pad.left, pad.top, pad.right, pad.bottom)
                insets
            }
        }
        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fun action(label: String, block: () -> Unit) = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = label
            setTextColor(Color.rgb(0, 112, 230))
            setOnClickListener { block() }
        }
        bar.addView(action("关闭") { finish() })
        bar.addView(TextView(this).apply {
            text = "网易云音乐"
            gravity = Gravity.CENTER
            textSize = 17f
        }, LinearLayout.LayoutParams(0, -2, 1f))
        sync = action("同步歌单") {
            if (web.url?.let { official(Uri.parse(it)) } != true) return@action
            sync.isEnabled = false
            status.text = "正在同步歌单…"
            web.evaluateJavascript(SYNC) { poll(80) }
        }
        bar.addView(sync)
        panel.addView(bar)
        status = TextView(this).apply {
            text = "在 music.163.com 登录后，点「同步歌单」"
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(12))
        }
        panel.addView(status)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            settings.cacheMode = WebSettings.LOAD_NO_CACHE
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.userAgentString = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String) {
                    if (adjustedZoom || !official(Uri.parse(url))) return
                    adjustedZoom = true
                    view.post {
                        if (!isDestroyed && view.width > 0 && resources.configuration.screenWidthDp < 600) {
                            view.zoomBy(1.85f)
                            view.postDelayed({ if (!isDestroyed) view.scrollTo(view.scrollX, 0) }, 350)
                        }
                    }
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                    request.url.scheme != "https" || (request.isForMainFrame && !official(request.url))

                override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                    if (request.isForMainFrame) status.text = "官网连接失败，点此重试"
                }
            }
        }
        status.setOnClickListener { if (sync.isEnabled) web.reload() }
        panel.addView(web, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(panel)
        web.loadUrl(NetEase.SITE + "/#/login")
    }

    private fun poll(left: Int) {
        if (isFinishing || isDestroyed) return
        web.evaluateJavascript("location.origin==='https://music.163.com' ? window.orbisLibrary : null") { reply ->
            if (isFinishing || isDestroyed) return@evaluateJavascript
            if (reply == "null" && left > 0) {
                web.postDelayed({ poll(left - 1) }, 350)
                return@evaluateJavascript
            }
            sync.isEnabled = true
            if (reply == "\"login\"") {
                status.text = "尚未登录，请完成官网验证后重新同步"
                return@evaluateJavascript
            }
            if (reply == null || !reply.startsWith("{") || reply.length > 2_000_000) {
                status.text = "歌单同步失败，请检查网络或重新登录"
                return@evaluateJavascript
            }
            sync.isEnabled = false
            Thread {
                val ok = runCatching {
                    val library = NetEase.library(reply)
                    val file = cache(applicationContext)
                    val stream = file.startWrite()
                    try {
                        stream.write(NetEase.snapshot(library))
                        file.finishWrite(stream)
                    } catch (e: Exception) {
                        file.failWrite(stream)
                        throw e
                    }
                    library.playlists.size
                }.getOrNull()
                runOnUiThread {
                    if (isDestroyed || isFinishing) return@runOnUiThread
                    if (ok == null) {
                        status.text = "歌单保存失败，请重试"
                        sync.isEnabled = true
                    } else {
                        CookieManager.getInstance().flush()
                        Toast.makeText(this, "已同步 $ok 个歌单", Toast.LENGTH_SHORT).show()
                        setResult(RESULT_OK)
                        finish()
                    }
                }
            }.start()
        }
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            web.stopLoading()
            (web.parent as? LinearLayout)?.removeView(web)
            web.destroy()
        }
        super.onDestroy()
    }
}
