package com.filmr.tv.core.addon

import com.filmr.tv.core.streams.StreamBadgeBuilder
import com.filmr.tv.core.streams.StreamRankingFacts
import com.filmr.tv.core.streams.StreamScorer
import com.filmr.tv.core.streams.supportsResource
import com.filmr.tv.core.streams.supportsStreamResource
import com.filmr.tv.domain.model.Addon
import com.filmr.tv.domain.model.AddonCatalog
import com.filmr.tv.domain.model.AddonResource
import com.filmr.tv.domain.model.AddonStreams
import com.filmr.tv.domain.model.CatalogExtra
import com.filmr.tv.domain.model.Meta
import com.filmr.tv.domain.model.MetaPreview
import com.filmr.tv.domain.model.ProxyHeaders
import com.filmr.tv.domain.model.Stream
import com.filmr.tv.domain.model.StreamBehaviorHints
import com.filmr.tv.domain.model.StreamSourceType
import com.filmr.tv.domain.model.StreamSubtitle
import com.filmr.tv.domain.model.Video
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class StremioAddonService @Inject constructor(
    private val okHttpClient: OkHttpClient
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun normalizeManifestUrl(rawUrl: String): String {
        var cleaned = rawUrl.trim()
        if (cleaned.startsWith("stremio://", ignoreCase = true)) {
            cleaned = "https://" + cleaned.removePrefix("stremio://")
        }
        if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
            cleaned = "https://$cleaned"
        }
        return if (cleaned.endsWith("/manifest.json", ignoreCase = true)) {
            cleaned
        } else {
            cleaned.trimEnd('/') + "/manifest.json"
        }
    }

    fun baseUrlOf(manifestUrl: String): String =
        normalizeManifestUrl(manifestUrl).removeSuffix("/manifest.json").trimEnd('/')

    suspend fun fetchManifest(rawUrl: String): Result<Addon> = withContext(Dispatchers.IO) {
        runCatching {
            val manifestUrl = normalizeManifestUrl(rawUrl)
            val body = getJson(manifestUrl)
            val root = json.parseToJsonElement(body).jsonObject

            val id = root["id"]?.jsonPrimitive?.contentOrNull
                ?: throw IllegalArgumentException("Manifest missing 'id'")
            val name = root["name"]?.jsonPrimitive?.contentOrNull ?: id
            val version = root["version"]?.jsonPrimitive?.contentOrNull ?: "1.0.0"
            val description = root["description"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val logo = root["logo"]?.jsonPrimitive?.contentOrNull

            val topTypes = root["types"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
            val topPrefixes = root["idPrefixes"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()

            val resources = root["resources"]?.jsonArray?.mapNotNull { item ->
                when (item) {
                    is JsonPrimitive -> item.contentOrNull?.let { AddonResource(name = it, types = topTypes) }
                    is JsonObject -> {
                        val rName = item["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                        val rTypes = item["types"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: topTypes
                        val rPrefixes = item["idPrefixes"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        AddonResource(name = rName, types = rTypes, idPrefixes = rPrefixes)
                    }
                    else -> null
                }
            }.orEmpty()

            val catalogs = root["catalogs"]?.jsonArray?.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val cType = obj["type"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val cId = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val cName = obj["name"]?.jsonPrimitive?.contentOrNull ?: cId
                val extra = obj["extra"]?.jsonArray?.mapNotNull { ex ->
                    val exObj = ex as? JsonObject ?: return@mapNotNull null
                    val exName = exObj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    CatalogExtra(
                        name = exName,
                        isRequired = exObj["isRequired"]?.jsonPrimitive?.booleanOrNull ?: false,
                        options = exObj["options"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                    )
                }.orEmpty()
                AddonCatalog(type = cType, id = cId, name = cName, extra = extra)
            }.orEmpty()

            Addon(
                id = id,
                name = name,
                version = version,
                description = description,
                transportUrl = manifestUrl,
                logo = logo,
                resources = resources,
                types = topTypes,
                idPrefixes = topPrefixes,
                catalogs = catalogs,
                enabled = true
            )
        }
    }

    suspend fun fetchCatalog(
        addon: Addon,
        type: String,
        catalogId: String,
        searchQuery: String? = null
    ): List<MetaPreview> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrlOf(addon.transportUrl)
            val encodedType = encodeSegment(type)
            val encodedId = encodeSegment(catalogId)
            val url = if (!searchQuery.isNullOrBlank()) {
                val encodedSearch = encodeSegment(searchQuery.trim())
                "$base/catalog/$encodedType/$encodedId/search=$encodedSearch.json"
            } else {
                "$base/catalog/$encodedType/$encodedId.json"
            }
            val body = getJson(url)
            val root = json.parseToJsonElement(body).jsonObject
            root["metas"]?.jsonArray?.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                MetaPreview(
                    id = id,
                    type = obj["type"]?.jsonPrimitive?.contentOrNull ?: type,
                    name = name,
                    poster = obj["poster"]?.jsonPrimitive?.contentOrNull,
                    background = obj["background"]?.jsonPrimitive?.contentOrNull,
                    releaseInfo = obj["releaseInfo"]?.jsonPrimitive?.contentOrNull,
                    imdbRating = obj["imdbRating"]?.jsonPrimitive?.contentOrNull,
                    description = obj["description"]?.jsonPrimitive?.contentOrNull
                )
            }.orEmpty()
        }.getOrDefault(emptyList())
    }

    suspend fun fetchMeta(addons: List<Addon>, type: String, id: String): Meta? = withContext(Dispatchers.IO) {
        val candidates = addons.filter { it.enabled && it.supportsResource("meta", type, id) }
        for (addon in candidates) {
            val parsed = runCatching {
                val base = baseUrlOf(addon.transportUrl)
                val url = "$base/meta/${encodeSegment(type)}/${encodeSegment(id)}.json"
                val root = json.parseToJsonElement(getJson(url)).jsonObject
                val metaObj = root["meta"] as? JsonObject ?: return@runCatching null
                parseMetaObject(metaObj, type, id)
            }.getOrNull()
            if (parsed != null) return@withContext parsed
        }
        null
    }

    suspend fun fetchStreamsFromAllAddons(
        addons: List<Addon>,
        type: String,
        videoId: String
    ): List<AddonStreams> = coroutineScope {
        val eligible = addons.filter { it.enabled && it.supportsStreamResource(type, videoId) }
        eligible.map { addon ->
            async(Dispatchers.IO) {
                val streams = runCatching {
                    val base = baseUrlOf(addon.transportUrl)
                    val url = "$base/stream/${encodeSegment(type)}/${encodeSegment(videoId)}.json"
                    val root = json.parseToJsonElement(getJson(url)).jsonObject
                    val rawList = root["streams"]?.jsonArray.orEmpty()
                    rawList.mapNotNull { el ->
                        parseStreamObject(el as? JsonObject ?: return@mapNotNull null, addon)
                    }.sortedByDescending { stream ->
                        val facts = StreamRankingFacts.parse(stream.displayTitle, stream.sizeBytes)
                        StreamScorer.score(facts)
                    }
                }.getOrDefault(emptyList())

                if (streams.isNotEmpty()) {
                    AddonStreams(
                        addonName = addon.name,
                        addonLogo = addon.logo,
                        sourceType = if (streams.any { it.isTorrent }) StreamSourceType.TORRENT_P2P else StreamSourceType.STREMIO_HTTP,
                        streams = streams
                    )
                } else null
            }
        }.awaitAll().filterNotNull()
    }

    private fun parseMetaObject(obj: JsonObject, fallbackType: String, fallbackId: String): Meta {
        val videos = obj["videos"]?.jsonArray?.mapNotNull { el ->
            val v = el as? JsonObject ?: return@mapNotNull null
            val vid = v["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            Video(
                id = vid,
                title = v["title"]?.jsonPrimitive?.contentOrNull ?: v["name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                season = v["season"]?.jsonPrimitive?.intOrNull,
                episode = v["episode"]?.jsonPrimitive?.intOrNull ?: v["number"]?.jsonPrimitive?.intOrNull,
                released = v["released"]?.jsonPrimitive?.contentOrNull,
                overview = v["overview"]?.jsonPrimitive?.contentOrNull,
                thumbnail = v["thumbnail"]?.jsonPrimitive?.contentOrNull,
                available = v["available"]?.jsonPrimitive?.booleanOrNull
            )
        }.orEmpty()

        return Meta(
            id = obj["id"]?.jsonPrimitive?.contentOrNull ?: fallbackId,
            type = obj["type"]?.jsonPrimitive?.contentOrNull ?: fallbackType,
            name = obj["name"]?.jsonPrimitive?.contentOrNull ?: fallbackId,
            poster = obj["poster"]?.jsonPrimitive?.contentOrNull,
            background = obj["background"]?.jsonPrimitive?.contentOrNull,
            logo = obj["logo"]?.jsonPrimitive?.contentOrNull,
            description = obj["description"]?.jsonPrimitive?.contentOrNull,
            releaseInfo = obj["releaseInfo"]?.jsonPrimitive?.contentOrNull,
            imdbRating = obj["imdbRating"]?.jsonPrimitive?.contentOrNull,
            runtime = obj["runtime"]?.jsonPrimitive?.contentOrNull,
            genres = obj["genres"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            cast = obj["cast"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            director = obj["director"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            videos = videos
        )
    }

    private fun parseStreamObject(obj: JsonObject, addon: Addon): Stream? {
        val url = obj["url"]?.jsonPrimitive?.contentOrNull
        val infoHash = obj["infoHash"]?.jsonPrimitive?.contentOrNull
        val externalUrl = obj["externalUrl"]?.jsonPrimitive?.contentOrNull
        val ytId = obj["ytId"]?.jsonPrimitive?.contentOrNull
        if (url.isNullOrBlank() && infoHash.isNullOrBlank() && externalUrl.isNullOrBlank() && ytId.isNullOrBlank()) {
            return null
        }

        val hintsObj = obj["behaviorHints"] as? JsonObject
        val proxyObj = hintsObj?.get("proxyHeaders") as? JsonObject
        val reqHeaders = (proxyObj?.get("request") as? JsonObject)
            ?.mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() }
            ?.filterValues { it.isNotBlank() }
            .orEmpty()

        val hints = hintsObj?.let {
            StreamBehaviorHints(
                bingeGroup = it["bingeGroup"]?.jsonPrimitive?.contentOrNull,
                filename = it["filename"]?.jsonPrimitive?.contentOrNull,
                videoSize = it["videoSize"]?.jsonPrimitive?.longOrNull,
                notWebReady = it["notWebReady"]?.jsonPrimitive?.booleanOrNull,
                proxyHeaders = if (reqHeaders.isNotEmpty()) ProxyHeaders(request = reqHeaders) else null
            )
        }

        val subtitles = obj["subtitles"]?.jsonArray?.mapNotNull { subEl ->
            val s = subEl as? JsonObject ?: return@mapNotNull null
            val subUrl = s["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            StreamSubtitle(
                id = s["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                url = subUrl,
                lang = s["lang"]?.jsonPrimitive?.contentOrNull ?: "ar",
                label = s["label"]?.jsonPrimitive?.contentOrNull
            )
        }.orEmpty()

        val name = obj["name"]?.jsonPrimitive?.contentOrNull
        val title = obj["title"]?.jsonPrimitive?.contentOrNull
        val description = obj["description"]?.jsonPrimitive?.contentOrNull
        val rawTitle = listOfNotNull(name, title, description, hints?.filename).joinToString(" ")
        val facts = StreamRankingFacts.parse(rawTitle, hints?.videoSize)
        val badges = StreamBadgeBuilder.buildFromFacts(facts, isTorrent = !infoHash.isNullOrBlank())
        val sourceType = when {
            !infoHash.isNullOrBlank() || url?.startsWith("magnet:", ignoreCase = true) == true -> StreamSourceType.TORRENT_P2P
            !url.isNullOrBlank() -> StreamSourceType.STREMIO_HTTP
            else -> StreamSourceType.EXTERNAL_URL
        }

        return Stream(
            name = name,
            title = title,
            description = description,
            url = url,
            infoHash = infoHash,
            fileIdx = obj["fileIdx"]?.jsonPrimitive?.intOrNull,
            sources = obj["sources"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
            externalUrl = externalUrl,
            ytId = ytId,
            behaviorHints = hints,
            subtitles = subtitles,
            addonName = addon.name,
            addonLogo = addon.logo,
            sourceType = sourceType,
            badges = badges,
            qualityLabel = facts.resolution.takeIf { it > 0 }?.let { "${it}p" } ?: facts.quality.label.takeIf { it.isNotBlank() },
            sizeBytes = hints?.videoSize
        )
    }

    private fun getJson(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "FilmrTV/1.0 (AndroidTV)")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code} for $url")
            }
            return response.body?.string() ?: throw IllegalStateException("Empty response body")
        }
    }

    private fun encodeSegment(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
