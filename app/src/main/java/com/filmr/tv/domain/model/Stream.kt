package com.filmr.tv.domain.model

import kotlinx.serialization.Serializable

enum class StreamSourceType {
    STREMIO_HTTP,
    TORRENT_P2P,
    CLOUDSTREAM_PLUGIN,
    EXTERNAL_URL
}

@Serializable
data class Stream(
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val url: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val sources: List<String> = emptyList(),
    val externalUrl: String? = null,
    val ytId: String? = null,
    val behaviorHints: StreamBehaviorHints? = null,
    val subtitles: List<StreamSubtitle> = emptyList(),
    val addonName: String = "",
    val addonLogo: String? = null,
    val sourceType: StreamSourceType = StreamSourceType.STREMIO_HTTP,
    val badges: List<StreamBadge> = emptyList(),
    val qualityLabel: String? = null,
    val sizeBytes: Long? = null
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() }
            ?: description?.takeIf { it.isNotBlank() }
            ?: name?.takeIf { it.isNotBlank() }
            ?: "Stream"

    val isTorrent: Boolean
        get() = !infoHash.isNullOrBlank() ||
            url?.startsWith("magnet:", ignoreCase = true) == true ||
            sourceType == StreamSourceType.TORRENT_P2P

    fun resolvedHeaders(): Map<String, String> =
        behaviorHints?.proxyHeaders?.request.orEmpty()
}

@Serializable
data class StreamBehaviorHints(
    val bingeGroup: String? = null,
    val filename: String? = null,
    val videoSize: Long? = null,
    val notWebReady: Boolean? = null,
    val proxyHeaders: ProxyHeaders? = null
)

@Serializable
data class ProxyHeaders(
    val request: Map<String, String> = emptyMap(),
    val response: Map<String, String> = emptyMap()
)

@Serializable
data class StreamSubtitle(
    val id: String = "",
    val url: String,
    val lang: String = "ar",
    val label: String? = null
)

@Serializable
data class StreamBadge(
    val name: String,
    val imageURL: String = "",
    val tagColor: String = "#1E293B",
    val textColor: String = "#38BDF8"
)

data class AddonStreams(
    val addonName: String,
    val addonLogo: String? = null,
    val sourceType: StreamSourceType = StreamSourceType.STREMIO_HTTP,
    val streams: List<Stream>
)

fun scraperIdFromPluginBingeGroup(bingeGroup: String?): String? {
    if (bingeGroup.isNullOrBlank()) return null
    return if (bingeGroup.startsWith("plugin:")) {
        bingeGroup.removePrefix("plugin:").substringBefore(':').takeIf { it.isNotBlank() }
    } else null
}
