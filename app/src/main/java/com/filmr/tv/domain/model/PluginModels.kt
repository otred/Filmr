package com.filmr.tv.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class PluginRepository(
    val id: String,
    val name: String,
    val url: String,
    val description: String = "",
    val scraperCount: Int = 0,
    val lastUpdated: Long = System.currentTimeMillis(),
    val repoType: PluginRepoType = PluginRepoType.UNIVERSAL
)

@Serializable
enum class PluginRepoType {
    UNIVERSAL,
    CLOUDSTREAM,
    NUVIO_JS
}

@Serializable
data class ScraperInfo(
    val id: String,
    val repositoryId: String,
    val name: String,
    val version: String = "1.0.0",
    val language: String = "ar",
    val supportedTypes: List<String> = listOf("movie", "series"),
    val scriptUrl: String,
    val filename: String = "",
    val iconUrl: String? = null,
    val enabled: Boolean = true,
    val repoType: PluginRepoType = PluginRepoType.CLOUDSTREAM
) {
    fun supportsType(type: String): Boolean {
        if (supportedTypes.isEmpty()) return true
        val normalized = if (type.equals("tv", ignoreCase = true)) "series" else type
        return supportedTypes.any {
            it.equals(normalized, ignoreCase = true) || it.equals(type, ignoreCase = true)
        }
    }
}

@Serializable
data class LocalScraperResult(
    val title: String,
    val url: String,
    val quality: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<StreamSubtitle> = emptyList(),
    val isTorrent: Boolean = false,
    val infoHash: String? = null
)

@Serializable
data class WatchProgress(
    val contentId: String,
    val contentType: String,
    val name: String,
    val poster: String? = null,
    val backdrop: String? = null,
    val logo: String? = null,
    val videoId: String,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val position: Long = 0L,
    val duration: Long = 0L,
    val lastWatched: Long = System.currentTimeMillis()
) {
    companion object {
        const val COMPLETED_THRESHOLD = 0.90f
    }

    val progressFraction: Float
        get() = if (duration > 0L) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f

    fun isCompleted(): Boolean = progressFraction >= COMPLETED_THRESHOLD
}
