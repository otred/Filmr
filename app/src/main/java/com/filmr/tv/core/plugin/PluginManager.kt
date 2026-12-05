package com.filmr.tv.core.plugin

import com.filmr.tv.core.streams.StreamBadgeBuilder
import com.filmr.tv.core.streams.StreamRankingFacts
import com.filmr.tv.data.local.PluginDataStore
import com.filmr.tv.domain.model.AddonStreams
import com.filmr.tv.domain.model.LocalScraperResult
import com.filmr.tv.domain.model.PluginRepoType
import com.filmr.tv.domain.model.PluginRepository
import com.filmr.tv.domain.model.ScraperInfo
import com.filmr.tv.domain.model.Stream
import com.filmr.tv.domain.model.StreamBehaviorHints
import com.filmr.tv.domain.model.StreamSourceType
import com.filmr.tv.domain.model.ProxyHeaders
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class PluginManager @Inject constructor(
    private val dataStore: PluginDataStore,
    private val okHttpClient: OkHttpClient,
    private val jsScraperEngine: JsScraperEngine
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val pluginsEnabled: Flow<Boolean> = dataStore.pluginsEnabled
    val groupStreamsByRepository: Flow<Boolean> = dataStore.groupStreamsByRepository
    val repositories: Flow<List<PluginRepository>> = dataStore.repositories
    val scrapers: Flow<List<ScraperInfo>> = dataStore.scrapers

    suspend fun setPluginsEnabled(enabled: Boolean) = dataStore.setPluginsEnabled(enabled)
    suspend fun setGroupStreamsByRepository(enabled: Boolean) = dataStore.setGroupStreamsByRepository(enabled)

    suspend fun toggleScraper(scraperId: String, enabled: Boolean) {
        val updated = dataStore.scrapers.first().map {
            if (it.id == scraperId) it.copy(enabled = enabled) else it
        }
        dataStore.saveScrapers(updated)
    }

    suspend fun toggleAllScrapersForRepo(repoId: String, enabled: Boolean) {
        val updated = dataStore.scrapers.first().map {
            if (it.repositoryId == repoId) it.copy(enabled = enabled) else it
        }
        dataStore.saveScrapers(updated)
    }

    /**
     * Supports both CloudStream repository JSON manifests (`pluginLists` / `plugins`)
     * and Nuvio/Universal provider JSON lists (`scrapers` / `providers`).
     */
    suspend fun addRepository(rawUrl: String): Result<PluginRepository> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = resolveShortcutOrUrl(rawUrl.trim())
            val body = fetchText(cleanUrl)
            val root = json.parseToJsonElement(body).jsonObject

            val repoId = UUID.nameUUIDFromBytes(cleanUrl.toByteArray()).toString()
            val repoName = root["name"]?.jsonPrimitive?.contentOrNull ?: cleanUrl.substringAfterLast('/')
            val repoDesc = root["description"]?.jsonPrimitive?.contentOrNull.orEmpty()

            val isCloudStreamRepo = root.containsKey("pluginLists") || root.containsKey("plugins")
            val repoType = if (isCloudStreamRepo) PluginRepoType.CLOUDSTREAM else PluginRepoType.NUVIO_JS

            val parsedScrapers = mutableListOf<ScraperInfo>()

            // 1. Direct plugins/scrapers array in manifest
            val directArray = root["plugins"]?.jsonArray
                ?: root["scrapers"]?.jsonArray
                ?: root["providers"]?.jsonArray

            if (directArray != null) {
                parsedScrapers += parseScraperArray(directArray, repoId, repoType, cleanUrl)
            }

            // 2. CloudStream `pluginLists` indirection (list of JSON URLs pointing to plugin entries)
            val pluginLists = root["pluginLists"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
            for (listUrl in pluginLists) {
                runCatching {
                    val listBody = fetchText(listUrl)
                    val listArr = json.parseToJsonElement(listBody).jsonArray
                    parsedScrapers += parseScraperArray(listArr, repoId, PluginRepoType.CLOUDSTREAM, listUrl)
                }
            }

            val repo = PluginRepository(
                id = repoId,
                name = repoName,
                url = cleanUrl,
                description = repoDesc,
                scraperCount = parsedScrapers.size,
                lastUpdated = System.currentTimeMillis(),
                repoType = repoType
            )

            val existingRepos = dataStore.repositories.first().filterNot { it.id == repoId }
            val existingScrapers = dataStore.scrapers.first().filterNot { it.repositoryId == repoId }
            dataStore.saveRepositories(existingRepos + repo)
            dataStore.saveScrapers(existingScrapers + parsedScrapers)
            repo
        }
    }

    suspend fun refreshRepository(repoId: String): Result<PluginRepository> {
        val repo = dataStore.repositories.first().firstOrNull { it.id == repoId }
            ?: return Result.failure(IllegalArgumentException("Repository not found"))
        return addRepository(repo.url)
    }

    suspend fun removeRepository(repoId: String) {
        val remainingRepos = dataStore.repositories.first().filterNot { it.id == repoId }
        val remainingScrapers = dataStore.scrapers.first().filterNot { it.repositoryId == repoId }
        dataStore.saveRepositories(remainingRepos)
        dataStore.saveScrapers(remainingScrapers)
    }

    suspend fun testScraper(scraperId: String): Result<Pair<List<LocalScraperResult>, TestDiagnostics>> =
        runCatching {
            val scraper = dataStore.scrapers.first().firstOrNull { it.id == scraperId }
                ?: throw IllegalArgumentException("Scraper not found")
            val diagnostics = TestDiagnostics()
            diagnostics.addStep("Testing provider: ${scraper.name} (${scraper.repoType})")
            val results = jsScraperEngine.executeScraper(
                scraper = scraper,
                title = "The Matrix",
                year = "1999",
                mediaType = "movie",
                season = null,
                episode = null,
                imdbId = "tt0133093",
                diagnostics = diagnostics
            )
            diagnostics.addStep("Completed with ${results.size} stream(s)")
            results to diagnostics
        }

    suspend fun queryEnabledPlugins(
        title: String,
        year: String?,
        mediaType: String,
        videoId: String,
        season: Int?,
        episode: Int?,
        imdbId: String?
    ): List<AddonStreams> = coroutineScope {
        if (!dataStore.pluginsEnabled.first()) return@coroutineScope emptyList()
        val (resolvedSeason, resolvedEpisode) = resolvePluginSeasonEpisode(videoId, season, episode)
        val activeScrapers = dataStore.scrapers.first()
            .filter { it.enabled && it.supportsType(mediaType) }

        activeScrapers.map { scraper ->
            async(Dispatchers.IO) {
                val results = jsScraperEngine.executeScraper(
                    scraper = scraper,
                    title = title,
                    year = year,
                    mediaType = mediaType,
                    season = resolvedSeason,
                    episode = resolvedEpisode,
                    imdbId = imdbId
                )
                if (results.isEmpty()) return@async null

                val streams = results.map { res ->
                    val facts = StreamRankingFacts.parse("${res.title} ${res.quality.orEmpty()}")
                    val badges = StreamBadgeBuilder.buildFromFacts(facts, isTorrent = res.isTorrent)
                    Stream(
                        name = scraper.name,
                        title = res.title,
                        description = res.quality,
                        url = res.url,
                        infoHash = res.infoHash,
                        behaviorHints = StreamBehaviorHints(
                            bingeGroup = "plugin:${scraper.id}",
                            proxyHeaders = if (res.headers.isNotEmpty()) ProxyHeaders(request = res.headers) else null
                        ),
                        subtitles = res.subtitles,
                        addonName = scraper.name,
                        addonLogo = scraper.iconUrl,
                        sourceType = if (res.isTorrent) StreamSourceType.TORRENT_P2P else StreamSourceType.CLOUDSTREAM_PLUGIN,
                        badges = badges,
                        qualityLabel = res.quality ?: facts.resolution.takeIf { it > 0 }?.let { "${it}p" }
                    )
                }

                AddonStreams(
                    addonName = scraper.name,
                    addonLogo = scraper.iconUrl,
                    sourceType = StreamSourceType.CLOUDSTREAM_PLUGIN,
                    streams = streams
                )
            }
        }.awaitAll().filterNotNull()
    }

    private fun parseScraperArray(
        array: JsonArray,
        repoId: String,
        repoType: PluginRepoType,
        baseUrl: String
    ): List<ScraperInfo> {
        val parentBase = baseUrl.substringBeforeLast('/')
        return array.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val rawScript = obj["url"]?.jsonPrimitive?.contentOrNull
                ?: obj["scriptUrl"]?.jsonPrimitive?.contentOrNull
                ?: obj["file"]?.jsonPrimitive?.contentOrNull
                ?: return@mapNotNull null

            val resolvedScriptUrl = if (rawScript.startsWith("http://") || rawScript.startsWith("https://")) {
                rawScript
            } else {
                "$parentBase/${rawScript.trimStart('/')}"
            }
            val internalName = obj["internalName"]?.jsonPrimitive?.contentOrNull ?: name
            val id = "${repoId}_${internalName.lowercase().replace(Regex("[^a-z0-9]"), "_")}"
            val types = obj["tvTypes"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: obj["supportedTypes"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: listOf("movie", "series")

            ScraperInfo(
                id = id,
                repositoryId = repoId,
                name = name,
                version = obj["version"]?.jsonPrimitive?.contentOrNull ?: "1.0.0",
                language = obj["language"]?.jsonPrimitive?.contentOrNull ?: "ar",
                supportedTypes = types,
                scriptUrl = resolvedScriptUrl,
                filename = resolvedScriptUrl.substringAfterLast('/'),
                iconUrl = obj["iconUrl"]?.jsonPrimitive?.contentOrNull,
                enabled = true,
                repoType = repoType
            )
        }
    }

    private fun resolveShortcutOrUrl(input: String): String {
        if (input.startsWith("http://") || input.startsWith("https://")) return input
        // Support CloudStream shortcodes (e.g., `cs-arabic` or GitHub `user/repo`)
        return if (input.contains("/")) {
            "https://raw.githubusercontent.com/$input/main/repo.json"
        } else {
            "https://$input"
        }
    }

    private fun fetchText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "FilmrTV/1.0 CloudStream-Compat")
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code} fetching $url")
            return resp.body?.string().orEmpty()
        }
    }
}
