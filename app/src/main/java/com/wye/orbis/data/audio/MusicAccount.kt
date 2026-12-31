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

/**
 * Browser + authorization code with AppAuth's default PKCE, plus source-provided QR login.
 * 参考 MeiloX 多平台账号模型：不同音源（不同 source.id）可同时各自保留会话，互不顶号。
 * No cookies, refresh tokens or disk session. 会话只存内存并按 token 有效期自动过期。
 */
class MusicAccount {
    private class Session(val source: MusicSourceConfig, val bearer: String, val until: Long, val label: String)
    private val isolated = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
    private val timer = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val sessions = LinkedHashMap<String, Session>()
    private val expiryJobs = HashMap<String, Job>()
    private var pending: Pair<MusicSourceConfig, AuthorizationRequest>? = null
    @Volatile private var scan: MusicSourceConfig? = null

    // 兼容既有单账号读取：active 指向最近登录/使用的账号；完整多账号见 signedInIds / accountNames。
    private val active = MutableStateFlow<String?>(null)
    val signedIn = active.asStateFlow()
    private val name = MutableStateFlow<String?>(null)
    val displayName = name.asStateFlow()

    private val _signedInIds = MutableStateFlow<Set<String>>(emptySet())
    val signedInIds = _signedInIds.asStateFlow()
    private val _accountNames = MutableStateFlow<Map<String, String>>(emptyMap())
    val accountNames = _accountNames.asStateFlow()

    @Synchronized private fun refreshFlows(preferred: String? = active.value) {
        val next = preferred?.takeIf { sessions.containsKey(it) } ?: sessions.keys.lastOrNull()
        active.value = next
        name.value = next?.let { sessions[it]?.label }
        _signedInIds.value = sessions.keys.toSet()
        _accountNames.value = sessions.mapValues { it.value.label }
    }

    @Synchronized private fun connect(source: MusicSourceConfig, value: String, ttl: Long, label: String? = null) {
        expiryJobs.remove(source.id)?.cancel()
        val current = Session(source, value, SystemClock.elapsedRealtime() + ttl, label?.takeIf { it.isNotBlank() } ?: source.name)
        sessions[source.id] = current
        expiryJobs[source.id] = timer.launch {
            delay(ttl)
            synchronized(this@MusicAccount) {
                if (sessions[source.id]?.until == current.until) logout(source.id)
            }
        }
        refreshFlows(source.id)
    }

    internal suspend fun scan(source: MusicSourceConfig, update: (String?, String) -> Unit) {
        val transport = QrTransport(source.baseUrl, requireNotNull(source.qrLogin))
        synchronized(this) { check(source.enabled && scan == null); scan = source }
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

    @Synchronized fun start(source: MusicSourceConfig, service: AuthorizationService): Intent {
        check(source.enabled && scan?.id != source.id)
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

    /** 退出指定音源账号；sourceId 为 null 时退出当前激活账号。 */
    @Synchronized fun logout(sourceId: String? = null) {
        pending = null
        val target = sourceId ?: active.value
        if (target != null) {
            sessions.remove(target)
            expiryJobs.remove(target)?.cancel()
        }
        if (sourceId == null || scan?.id == sourceId) scan = null
        refreshFlows(preferred = if (target == active.value) null else active.value)
    }

    /** 退出全部音源账号。 */
    @Synchronized fun logoutAll() {
        pending = null
        scan = null
        expiryJobs.values.forEach { it.cancel() }
        expiryJobs.clear()
        sessions.clear()
        refreshFlows(preferred = null)
    }

    @Synchronized fun check(sources: List<MusicSourceConfig>) {
        val now = SystemClock.elapsedRealtime()
        val invalid = sessions.values.filter { it.source !in sources || now >= it.until }.map { it.source.id }
        if (invalid.isNotEmpty()) {
            invalid.forEach { sessions.remove(it); expiryJobs.remove(it)?.cancel() }
            refreshFlows()
        }
        if (scan?.let { it !in sources } == true) scan = null
        if (pending?.first?.let { it !in sources } == true) pending = null
    }

    @Synchronized fun unauthorized(request: Request) {
        val header = request.header("Authorization") ?: return
        val hit = sessions.values.firstOrNull { header == "Bearer " + it.bearer } ?: return
        logout(hit.source.id)
    }

    @Synchronized fun authorizedCall(config: MusicSourceConfig, request: Request): Call? {
        val auth = sessions[config.id]?.takeIf { it.source == config } ?: return null
        if (SystemClock.elapsedRealtime() >= auth.until) { logout(config.id); return null }
        val base = config.baseUrl.toHttpUrl()
        val target = request.url
        if (!target.isHttps || target.host != base.host || target.port != base.port) return null
        return isolated.newCall(request.newBuilder().header("Authorization", "Bearer " + auth.bearer).build())
    }
}
