package com.wye.orbis.data.audio

import android.content.Intent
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
    @Volatile private var session: Session? = null
    @Volatile private var pending: Pair<MusicSourceConfig, AuthorizationRequest>? = null

    @Synchronized fun start(source: MusicSourceConfig, service: AuthorizationService): Intent {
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
            if (pending !== login) return@performTokenRequest
            pending = null
            val value = token?.accessToken
            if (value.isNullOrBlank() || !token.tokenType.equals("Bearer", true)) return@performTokenRequest result(false)
            val ttl = (token.accessTokenExpirationTime?.minus(System.currentTimeMillis()) ?: 3600000L)
                .coerceIn(0, 86400000)
            session = Session(login.first, value, SystemClock.elapsedRealtime() + ttl)
            active.value = login.first.id
            result(true)
        }
    }

    @Synchronized fun logout() {
        pending = null
        session = null
        active.value = null
    }

    @Synchronized fun check(sources: List<MusicSourceConfig>) {
        val current = session
        if (current != null && (current.source !in sources || SystemClock.elapsedRealtime() >= current.until)) logout()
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
