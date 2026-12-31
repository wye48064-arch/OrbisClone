package com.wye.orbis.data.audio

import android.content.Intent
import kotlinx.coroutines.*
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.openid.appauth.*
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

data class MusicOAuth(val clientId: String, val authorize: String, val token: String) {
    fun validate(base: String) {
        val origin = base.toHttpUrl()
        require(listOf(origin, authorize.toHttpUrl(), token.toHttpUrl()).all {
            it.isHttps && it.host == origin.host && it.port == origin.port &&
                it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
        }) { "授权接口需与音源使用相同的 HTTPS 域名和端口" }
    }
}

// Browser + authorization code with AppAuth's default PKCE. No cookies, refresh tokens or disk session.
class MusicAccount {
    private class Session(val source: MusicSourceConfig, val bearer: String, val until: Long)
    private val isolated = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private val active = MutableStateFlow<String?>(null)
    val signedIn = active.asStateFlow()
    private val name = MutableStateFlow<String?>(null)
    val displayName = name.asStateFlow()
    private val timer = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var expiry: Job? = null
    private var scan: MusicSourceConfig? = null

    @Synchronized private fun connect(source: MusicSourceConfig, value: String, ttl: Long, label: String? = null) {
        expiry?.cancel()
        val current = Session(source, value, SystemClock.elapsedRealtime() + ttl)
        session = current
        name.value = label?.takeIf { it.isNotBlank() } ?: source.name
        active.value = source.id
        expiry = timer.launch {
            delay(ttl)
            synchronized(this@MusicAccount) { if (session === current) logout() }
        }
    }

    internal suspend fun scan(source: MusicSourceConfig, update: (String?, String) -> Unit) {
        val transport = QrTransport(source.baseUrl, requireNotNull(source.qrLogin))
        synchronized(this) { check(source.enabled && scan == null && session == null); scan = source }
        var ticket: String? = null
        var connected = false
        try {
            withTimeout(120_000) {
                withContext(Dispatchers.IO) {
                    val challenge = transport.start()
                    ticket = challenge.ticket
                    update(challenge.url, "请用音源官方应用扫码")
                    while (isActive) {
                        delay(2200)
                        val status = transport.poll(challenge.ticket)
                        ensureActive()
                        synchronized(this@MusicAccount) {
                            check(scan === source)
                            if (status.state == "authenticated") {
                                connect(source, requireNotNull(status.bearer), status.ttl, status.name)
                                connected = true
                            }
                        }
                        when (status.state) {
                            "scanned" -> update(challenge.url, "已扫码，请在官方应用中确认")
                            "expired" -> error("expired")
                            "authenticated" -> return@withContext
                        }
                    }
                }
            }
        } finally {
            synchronized(this) { if (scan === source) scan = null }
            if (!connected) ticket?.let { id ->
                withContext(NonCancellable + Dispatchers.IO) { runCatching { transport.cancel(id) } }
            }
        }
    }
    @Volatile private var session: Session? = null
    @Volatile private var pending: Pair<MusicSourceConfig, AuthorizationRequest>? = null

    @Synchronized fun start(source: MusicSourceConfig, service: AuthorizationService): Intent {
        check(source.enabled && session == null && scan == null)
        val oauth = requireNotNull(source.oauth)
        oauth.validate(source.baseUrl)
        val config = AuthorizationServiceConfiguration(Uri.parse(oauth.authorize), Uri.parse(oauth.token))
        val request = AuthorizationRequest.Builder(config, oauth.clientId, ResponseTypeValues.CODE,
            Uri.parse("com.wye.orbis.music:/oauth2redirect")).build()
        pending = source to request
        return service.getAuthorizationRequestIntent(request)
    }

    fun finish(data: Intent?, service: AuthorizationService, result: (Boolean) -> Unit) {
        val login = pending ?: return result(false)
        val response = data?.let { AuthorizationResponse.fromIntent(it) }
        if (response == null || response.state != login.second.state ||
            response.request.jsonSerializeString() != login.second.jsonSerializeString() || response.authorizationCode == null) {
            pending = null
            return result(false)
        }
        service.performTokenRequest(response.createTokenExchangeRequest()) { token, _ ->
            val value = token?.accessToken
            val ttl = (token?.accessTokenExpirationTime?.minus(System.currentTimeMillis()) ?: 3600000L)
                .coerceIn(0, 86400000)
            synchronized(this) {
                if (pending !== login) return@performTokenRequest
                pending = null
                if (value.isNullOrBlank() || !token.tokenType.equals("Bearer", true) || ttl == 0L) {
                    return@performTokenRequest result(false)
                }
                connect(login.first, value, ttl)
            }
            result(true)
        }
    }

    @Synchronized fun logout() {
        pending = null
        expiry?.cancel()
        scan = null
        session = null
        name.value = null
        active.value = null
    }

    @Synchronized fun check(sources: List<MusicSourceConfig>) {
        val current = session
        if (current != null && (current.source !in sources || SystemClock.elapsedRealtime() >= current.until)) logout()
        if (scan?.let { it !in sources } == true) scan = null
        if (pending?.first?.let { it !in sources } == true) pending = null
    }

    @Synchronized fun unauthorized(request: Request) {
        val current = session ?: return
        if (request.header("Authorization") == "Bearer " + current.bearer) logout()
    }

    @Synchronized fun authorizedCall(config: MusicSourceConfig, request: Request): Call? {
        val auth = session?.takeIf { it.source == config } ?: return null
        if (SystemClock.elapsedRealtime() >= auth.until) { logout(); return null }
        val base = config.baseUrl.toHttpUrl()
        val target = request.url
        if (!target.isHttps || target.host != base.host || target.port != base.port) return null
        return isolated.newCall(request.newBuilder().header("Authorization", "Bearer " + auth.bearer).build())
    }
}
