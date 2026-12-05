package com.filmr.tv.core.plugin

import com.filmr.tv.domain.model.LocalScraperResult
import com.filmr.tv.domain.model.ScraperInfo
import com.filmr.tv.domain.model.StreamSubtitle
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.mozilla.javascript.Context as RhinoContext
import org.mozilla.javascript.Function
import org.mozilla.javascript.ScriptableObject

/**
 * Executes CloudStream / NuvioJS provider scripts using Mozilla Rhino in interpreted mode
 * (optimizationLevel = -1, required for Android ART/Dalvik) with native OkHttp + Jsoup bridges.
 */
@Singleton
class JsScraperEngine @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    inner class ScraperHttpBridge(private val diagnostics: TestDiagnostics?) {
        fun get(url: String, headersJson: String? = null): String {
            diagnostics?.addStep("HTTP GET: $url")
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            parseHeaders(headersJson).forEach { (k, v) -> builder.header(k, v) }
            return okHttpClient.newCall(builder.build()).execute().use { resp ->
                resp.body?.string().orEmpty()
            }
        }

        fun post(url: String, body: String, headersJson: String? = null, contentType: String = "application/json"): String {
            diagnostics?.addStep("HTTP POST: $url")
            val reqBody = if (contentType.contains("form", ignoreCase = true)) {
                val form = FormBody.Builder()
                body.split("&").forEach { pair ->
                    val kv = pair.split("=", limit = 2)
                    if (kv.size == 2) form.add(kv[0], kv[1])
                }
                form.build()
            } else {
                body.toRequestBody(contentType.toMediaTypeOrNull())
            }
            val builder = Request.Builder()
                .url(url)
                .post(reqBody)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
            parseHeaders(headersJson).forEach { (k, v) -> builder.header(k, v) }
            return okHttpClient.newCall(builder.build()).execute().use { resp ->
                resp.body?.string().orEmpty()
            }
        }

        fun selectHtml(html: String, cssQuery: String): String {
            val doc = Jsoup.parse(html)
            val elements = doc.select(cssQuery)
            val arr = elements.map { el ->
                mapOf(
                    "text" to el.text(),
                    "html" to el.html(),
                    "href" to el.attr("abs:href").ifBlank { el.attr("href") },
                    "src" to el.attr("abs:src").ifBlank { el.attr("src") },
                    "dataSrc" to el.attr("data-src")
                )
            }
            return org.json.JSONArray(arr).toString()
        }

        private fun parseHeaders(headersJson: String?): Map<String, String> {
            if (headersJson.isNullOrBlank()) return emptyMap()
            return runCatching {
                json.parseToJsonElement(headersJson).jsonObject
                    .mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() }
                    .filterValues { it.isNotBlank() }
            }.getOrDefault(emptyMap())
        }
    }

    suspend fun executeScraper(
        scraper: ScraperInfo,
        title: String,
        year: String?,
        mediaType: String,
        season: Int?,
        episode: Int?,
        imdbId: String?,
        diagnostics: TestDiagnostics? = null
    ): List<LocalScraperResult> = withContext(Dispatchers.IO) {
        val scriptCode = runCatching {
            val req = Request.Builder().url(scraper.scriptUrl).build()
            okHttpClient.newCall(req).execute().use { it.body?.string().orEmpty() }
        }.getOrElse { err ->
            diagnostics?.addStep("Failed to download script: ${err.message}")
            return@withContext emptyList()
        }

        if (scriptCode.isBlank()) {
            diagnostics?.addStep("Empty provider script")
            return@withContext emptyList()
        }
        diagnostics?.addStep("Loaded ${scraper.name} (${scriptCode.length} chars)")

        val rhino = RhinoContext.enter()
        try {
            rhino.optimizationLevel = -1
            rhino.languageVersion = RhinoContext.VERSION_ES6
            val scope = rhino.initStandardObjects()

            val bridge = ScraperHttpBridge(diagnostics)
            ScriptableObject.putProperty(scope, "http", RhinoContext.javaToJS(bridge, scope))
            ScriptableObject.putProperty(scope, "PROVIDER_NAME", scraper.name)

            // Provide a minimal CommonJS `exports` & `module` shim for CloudStream/Nuvio JS plugins
            rhino.evaluateString(
                scope,
                "var module = { exports: {} }; var exports = module.exports;",
                "shim.js",
                1,
                null
            )
            rhino.evaluateString(scope, scriptCode, scraper.filename.ifBlank { "${scraper.id}.js" }, 1, null)

            val fn = (scope.get("getStreams", scope) as? Function)
                ?: ((scope.get("exports", scope) as? ScriptableObject)?.get("getStreams", scope) as? Function)
                ?: (scope.get("loadLinks", scope) as? Function)

            if (fn == null) {
                diagnostics?.addStep("Entry function getStreams/loadLinks not found")
                return@withContext emptyList()
            }

            val queryPayload = org.json.JSONObject()
                .put("title", title)
                .put("year", year ?: "")
                .put("mediaType", mediaType)
                .put("season", season ?: org.json.JSONObject.NULL)
                .put("episode", episode ?: org.json.JSONObject.NULL)
                .put("imdbId", imdbId ?: "")
                .toString()

            val rawOutput = fn.call(rhino, scope, scope, arrayOf(queryPayload))
            val jsonStr = RhinoContext.toString(rawOutput)
            diagnostics?.addStep("Provider returned payload (${jsonStr.length} bytes)")
            parseResultsJson(jsonStr, scraper.name)
        } catch (t: Throwable) {
            diagnostics?.addStep("JS Execution error: ${t.message}")
            emptyList()
        } finally {
            RhinoContext.exit()
        }
    }

    private fun parseResultsJson(raw: String, providerName: String): List<LocalScraperResult> {
        if (raw.isBlank() || raw == "undefined" || raw == "null") return emptyList()
        return runCatching {
            val element = json.parseToJsonElement(raw)
            val arr: JsonArray = when (element) {
                is JsonArray -> element
                is JsonObject -> element["streams"]?.jsonArray ?: element["links"]?.jsonArray ?: JsonArray(emptyList())
                else -> JsonArray(emptyList())
            }
            arr.mapNotNull { item ->
                val obj = item as? JsonObject ?: return@mapNotNull null
                val url = obj["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val headers = (obj["headers"] as? JsonObject)
                    ?.mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() }
                    ?.filterValues { it.isNotBlank() }
                    .orEmpty()
                val subs = obj["subtitles"]?.jsonArray?.mapNotNull { s ->
                    val subObj = s as? JsonObject ?: return@mapNotNull null
                    val sUrl = subObj["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    StreamSubtitle(
                        url = sUrl,
                        lang = subObj["lang"]?.jsonPrimitive?.contentOrNull ?: "ar",
                        label = subObj["label"]?.jsonPrimitive?.contentOrNull
                    )
                }.orEmpty()
                LocalScraperResult(
                    title = obj["title"]?.jsonPrimitive?.contentOrNull
                        ?: obj["name"]?.jsonPrimitive?.contentOrNull
                        ?: providerName,
                    url = url,
                    quality = obj["quality"]?.jsonPrimitive?.contentOrNull,
                    headers = headers,
                    subtitles = subs,
                    isTorrent = obj["isTorrent"]?.jsonPrimitive?.booleanOrNull == true ||
                        url.startsWith("magnet:", ignoreCase = true),
                    infoHash = obj["infoHash"]?.jsonPrimitive?.contentOrNull
                )
            }
        }.getOrDefault(emptyList())
    }
}
