package com.wye.orbis.data.video

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.UUID

/**
 * 片源清单解析（参考 wye48064-arch/orb 的 VideoService.parseSources）：
 * 支持 LibreTV SourceList（{sources:[{name,url}]}）、maccms-source-checker（{results:[...]}）、
 * TVBox 配置（sites / api_site）、{data:[...]} 以及裸 JSON 数组。
 */
object VideoSourceImporter {
    const val LIBRETV_URL =
        "https://raw.githubusercontent.com/PacoZhou1/libretv-sources/main/libretv-sources.json"
    const val MACCMS_CHECKED_URL =
        "https://raw.githubusercontent.com/WDXwang/maccms-source-checker/main/output/checked_sources.json"

    private val githubBlob = Regex("^https?://github\\.com/([^/]+)/([^/]+)/blob/(.+)$", RegexOption.IGNORE_CASE)

    /** GitHub blob 链接自动转 raw，避免导入时拿到 HTML 页面 */
    fun normalizeUrl(raw: String): String {
        val url = raw.trim()
        val match = githubBlob.matchEntire(url) ?: return url
        val (owner, repo, rest) = match.destructured
        return "https://raw.githubusercontent.com/$owner/$repo/$rest"
    }

    suspend fun download(client: OkHttpClient, rawUrl: String): String? = withContext(Dispatchers.IO) {
        val url = normalizeUrl(rawUrl)
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return@withContext null
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) OrbisClone")
                .header("Accept", "application/json, text/plain, */*")
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) response.body?.string() else null
            }
        }.getOrNull()
    }

    fun manual(name: String, api: String): VideoSource? {
        val cleanApi = api.trim()
        if (!cleanApi.startsWith("http://", true) && !cleanApi.startsWith("https://", true)) return null
        val fallbackHost = runCatching { java.net.URI(cleanApi).host }.getOrNull().orEmpty()
        return VideoSource(
            id = UUID.randomUUID().toString(),
            name = name.trim().ifBlank { fallbackHost.ifBlank { "影视源" } },
            api = cleanApi,
            group = "手动",
        )
    }

    fun parseJson(text: String): List<VideoSource> {
        val raw = runCatching { JsonParser.parseString(text) }.getOrNull() ?: return emptyList()
        val entries = mutableListOf<Pair<String, String>>()

        fun str(obj: JsonObject, vararg keys: String): String {
            keys.forEach { key ->
                val el = obj.get(key) ?: return@forEach
                if (el.isJsonNull || !el.isJsonPrimitive) return@forEach
                val value = runCatching { el.asString.trim() }.getOrNull().orEmpty()
                if (value.isNotEmpty()) return value
            }
            return ""
        }

        fun addFromArray(array: JsonArray) {
            array.forEach { el ->
                if (!el.isJsonObject) return@forEach
                val obj = el.asJsonObject
                val status = str(obj, "status").lowercase()
                if (status in setOf(
                        "fail", "failed", "error", "dead", "invalid", "false", "0", "no", "timeout", "offline", "失效",
                    )
                ) return@forEach
                obj.get("type")?.let { typeEl ->
                    if (typeEl.isJsonPrimitive) {
                        val primitive = typeEl.asJsonPrimitive
                        if (primitive.isNumber && runCatching { primitive.asInt }.getOrNull() != 1) return@forEach
                        if (primitive.isString) {
                            val low = primitive.asString.lowercase()
                            if (low == "3" || low.contains("csp")) return@forEach
                        }
                    }
                }
                val name = str(obj, "name", "title", "key")
                val api = str(obj, "api", "url", "Url", "api_url")
                if (api.isNotEmpty()) entries.add(name to api)
            }
        }

        when {
            raw.isJsonArray -> addFromArray(raw.asJsonArray)
            raw.isJsonObject -> {
                val obj = raw.asJsonObject
                listOf("sources", "results", "sites", "data").forEach { key ->
                    val el = obj.get(key)
                    if (el != null && el.isJsonArray) addFromArray(el.asJsonArray)
                }
                obj.get("api_site")?.takeIf { it.isJsonObject }?.asJsonObject?.let { apiSite ->
                    apiSite.entrySet().sortedBy { it.key }.forEach { (key, value) ->
                        if (value.isJsonObject) {
                            val site = value.asJsonObject
                            val name = str(site, "name").ifBlank { key }
                            val api = str(site, "api")
                            if (api.isNotEmpty()) entries.add(name to api)
                        }
                    }
                }
                if (entries.isEmpty()) {
                    val api = str(obj, "api")
                    if (api.isNotEmpty()) entries.add(str(obj, "name") to api)
                }
            }
        }

        val seenApi = mutableSetOf<String>()
        val seenName = mutableSetOf<String>()
        val out = mutableListOf<VideoSource>()
        entries.forEach { (name, rawApi) ->
            val api = rawApi.trim()
            if (!api.startsWith("http://", true) && !api.startsWith("https://", true)) return@forEach
            val apiKey = api.trimEnd('/')
            if (!seenApi.add(apiKey)) return@forEach
            val fallbackHost = runCatching { java.net.URI(api).host }.getOrNull().orEmpty()
            var finalName = name.trim().ifBlank { fallbackHost.ifBlank { "影视源" } }
            var suffix = 2
            while (!seenName.add(finalName)) {
                finalName = "${name.trim().ifBlank { fallbackHost.ifBlank { "影视源" } }} $suffix"
                suffix++
            }
            out.add(
                VideoSource(
                    id = UUID.randomUUID().toString(),
                    name = finalName,
                    api = api,
                    group = "导入",
                ),
            )
        }
        return out
    }
}