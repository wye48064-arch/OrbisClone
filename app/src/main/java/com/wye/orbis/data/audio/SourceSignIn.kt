package com.wye.orbis.data.audio

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Optional JSON-over-HTTPS adapter for a provider that explicitly supports device authorization. */
data class SourceQrEndpoints(val start: String, val poll: String, val cancel: String) {
    companion object {
        fun parse(endpoints: JsonObject, base: String): SourceQrEndpoints? {
            val names = listOf("startQrLogin", "pollQrLogin", "cancelQrLogin")
            if (names.none(endpoints::has)) return null
            val urls = names.map { name ->
                val path = requireNotNull(endpoints.get(name)?.asString?.trim()?.takeIf { it.isNotEmpty() }) {
                    "扫码登录需同时提供发起、查询和取消接口"
                }
                trustedUrl(base, path)
            }
            return SourceQrEndpoints(urls[0], urls[1], urls[2])
        }

        fun trustedUrl(base: String, path: String): String {
            val origin = base.toHttpUrl()
            val url = requireNotNull(origin.resolve(path))
            require(origin.isHttps && url.isHttps && url.host == origin.host && url.port == origin.port &&
                url.username.isEmpty() && url.password.isEmpty() && url.fragment == null &&
                origin.username.isEmpty() && origin.password.isEmpty()) { "扫码登录只允许音源同域 HTTPS 地址" }
            return url.toString()
        }
    }
}

internal class QrChallenge(val ticket: String, val url: String)
internal class QrStatus(val state: String, val bearer: String?, val name: String?, val ttl: Long)

internal fun qrStatus(json: JsonObject): QrStatus {
    val state = json.get("state").asString
    require(state in listOf("pending", "scanned", "authenticated", "expired"))
    val success = state == "authenticated"
    require(json.get("authenticated")?.asJsonPrimitive?.isBoolean == true && json.get("authenticated").asBoolean == success)
    val token = if (success) json.get("access_token")?.asString else null
    if (success) {
        require(!token.isNullOrBlank() && token.length <= 8192 && token.all { it.code in 33..126 })
        require(json.get("token_type")?.asString.equals("Bearer", true))
    }
    val ttl = (json.get("expires_in")?.asLong ?: 3600L).coerceAtMost(86400L)
    if (success) require(ttl > 0)
    val name = json.get("displayName")?.takeIf { it.isJsonPrimitive }?.asString?.take(50)
    return QrStatus(state, token, name, ttl * 1000)
}

internal class QrTransport(private val base: String, private val endpoints: SourceQrEndpoints) {
    private val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .callTimeout(7, TimeUnit.SECONDS).build()

    private fun post(path: String, ticket: String? = null): JsonObject {
        val form = FormBody.Builder()
        if (ticket != null) form.add("ticket", ticket)
        val request = Request.Builder().url(SourceQrEndpoints.trustedUrl(base, path)).post(form.build()).build()
        return client.newCall(request).execute().use {
            check(it.isSuccessful)
            if (path == endpoints.cancel) return@use JsonObject()
            val body = requireNotNull(it.body)
            require(!body.source().request(32769))
            JsonParser.parseString(body.string()).asJsonObject
        }
    }

    fun start(): QrChallenge {
        val json = post(endpoints.start)
        val ticket = json.get("ticket").asString
        val url = json.get("url").asString
        require(ticket.isNotBlank() && ticket.length <= 1024 && url.startsWith("https://") && url.length <= 1024)
        return QrChallenge(ticket, SourceQrEndpoints.trustedUrl(base, url))
    }

    fun poll(ticket: String) = qrStatus(post(endpoints.poll, ticket))
    fun cancel(ticket: String) { post(endpoints.cancel, ticket) }
}
