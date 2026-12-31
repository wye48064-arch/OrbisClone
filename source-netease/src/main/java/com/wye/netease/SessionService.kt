package com.wye.netease

import android.annotation.SuppressLint
import android.app.Service
import android.content.Intent
import android.os.*
import android.webkit.*

/**
 * Shares the login WebView's private process and origin. Only fixed, typed operations are
 * exposed to the host. The host never sees cookies, login fields or account credentials.
 */
class SessionService : Service() {
    companion object {
        const val PLAYLIST = 1
        const val PLAY = 2
        const val CANCEL = 3
        const val MORE = 4
        const val DONE = 5
        const val ERROR = 6
        private const val ORIGIN = NetEase.SITE + "/robots.txt"
    }

    private val main = Handler(Looper.getMainLooper())
    private val requests = mutableMapOf<Int, Request>()
    private class Request(val operation: Int, val id: Long, val reply: Messenger, var started: Boolean = false)
    private var page: WebView? = null
    private var ready = false

    private val input = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val key = msg.arg1
        if (msg.what == CANCEL) {
            requests.remove(key)
            page?.evaluateJavascript("delete window.orbisResults?.[$key]", null)
        } else if (msg.what == PLAYLIST || msg.what == PLAY) {
            val id = msg.data.getLong("id")
            if (id <= 0 || key <= 0 || msg.replyTo == null) return@Handler true
            requests[key] = Request(msg.what, id, msg.replyTo)
            if (ready) runRequest(key) else if (page == null) {
                runCatching { startPage() }.onFailure { failAll() }
            }
        }
        true
    })

    override fun onBind(intent: Intent) = input.binder

    @SuppressLint("SetJavaScriptEnabled")
    private fun startPage() {
        // Use an inert first-party document. No arbitrary HTML, remote scripts or JS interfaces.
        val web = WebView(this)
        page = web
        web.settings.apply {
            allowFileAccess = false
            allowContentAccess = false
            javaScriptEnabled = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
            override fun onPageFinished(view: WebView, url: String) {
                if (page !== view) return
                if (url != ORIGIN || view.url != ORIGIN) return failAll()
                ready = true
                requests.keys.toList().forEach(::runRequest)
            }
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame && page === view) failAll()
            }
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                if (page === view) failAll()
                return true
            }
        }
        web.loadUrl(ORIGIN)
    }

    private fun runRequest(key: Int) {
        val item = requests[key] ?: return
        if (item.started) return
        item.started = true
        val id = item.id
        val task = if (item.operation == PLAYLIST) """
            const p = (await read('/api/v6/playlist/detail?id=$id&n=5000&s=0')).playlist;
            if (!p || p.id !== $id) throw Error('denied');
            const tracks = (p.tracks || []).map(t => ({
              id:t.id, name:t.name, dt:t.dt, ar:(t.ar || []).map(a=>({name:a.name})),
              al:{name:t.al?.name, picUrl:t.al?.picUrl}
            }));
            return {id:p.id, name:p.name, coverImgUrl:p.coverImgUrl, trackCount:p.trackCount, tracks};
        """ else """
            const result = await read('/api/song/enhance/player/url/v1?ids=%5B$id%5D&level=standard&encodeType=aac');
            const row = result.data?.find(s => String(s.id) === '$id');
            if (!row) throw Error('unavailable');
            return {id:row.id, code:row.code, url:row.url, trial:!!row.freeTrialInfo};
        """
        val script = """
          (() => {
            if (location.href !== '$ORIGIN') return false;
            const output = window.orbisResults ||= {};
            output[$key] = null;
            async function read(path) {
              const res = await fetch(path, {mode:'same-origin', credentials:'same-origin', cache:'no-store'});
              if (!res.ok) throw Error([401,403].includes(res.status) ? 'denied' : 'network');
              const body = await res.json();
              if (body.code !== 200) throw Error([301,401,403,512].includes(body.code) ? 'denied' : 'unavailable');
              return body;
            }
            (async () => { $task })()
             .then(data => { if ($key in output) output[$key] = data; })
             .catch(e => { if ($key in output) output[$key] = {error:e.message}; });
            return true;
          })()
        """
        page?.evaluateJavascript(script) { ok ->
            if (ok == "true") poll(key) else finish(key, null)
        }
    }

    private fun poll(key: Int) {
        if (key !in requests) return
        page?.evaluateJavascript("window.orbisResults?.[$key]") { result ->
            if (result == "null") main.postDelayed({ poll(key) }, 90)
            else {
                page?.evaluateJavascript("delete window.orbisResults?.[$key]", null)
                finish(key, result)
            }
        }
    }

    private fun finish(key: Int, json: String?) {
        val item = requests.remove(key) ?: return
        try {
            if (json == null || !json.startsWith("{") || json.length > 4_000_000) {
                item.reply.send(Message.obtain(null, ERROR))
                return
            }
            // Keep binder transactions bounded even for large libraries.
            var offset = 0
            while (offset < json.length) {
                val end = minOf(offset + 32000, json.length)
                val message = Message.obtain(null, if (end == json.length) DONE else MORE)
                message.data.putString("value", json.substring(offset, end))
                item.reply.send(message)
                offset = end
            }
        } catch (_: RemoteException) { /* The requesting screen was closed. */ }
    }

    private fun failAll() {
        ready = false
        requests.keys.toList().forEach { finish(it, null) }
        page?.destroy()
        page = null
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        failAll()
        super.onDestroy()
    }
}
