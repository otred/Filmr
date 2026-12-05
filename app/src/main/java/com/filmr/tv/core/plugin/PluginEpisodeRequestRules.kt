package com.filmr.tv.core.plugin

import java.util.Locale

internal val ANIME_ID_PREFIXES = setOf("kitsu", "mal", "anilist", "anidb")

fun absoluteAnimeEpisodeNumber(videoId: String): Int? {
    val parts = videoId.trim().split(':')
    if (parts.size != 3) return null
    val prefix = parts[0].lowercase(Locale.US)
    if (prefix !in ANIME_ID_PREFIXES) return null
    if (parts[1].isBlank() || parts[1].toLongOrNull() == null) return null
    return parts[2].toIntOrNull()
}

fun resolvePluginSeasonEpisode(
    videoId: String,
    season: Int?,
    episode: Int?
): Pair<Int?, Int?> {
    val absolute = absoluteAnimeEpisodeNumber(videoId)
    return if (absolute != null) {
        null to absolute
    } else {
        season to episode
    }
}

fun matchPluginEpisodeIndex(
    entries: List<Pair<Int?, Int?>>,
    season: Int?,
    episode: Int?
): Int? {
    if (entries.isEmpty() || episode == null) return null
    if (season != null) {
        val exact = entries.indexOfFirst { (s, e) -> s == season && e == episode }
        return exact.takeIf { it >= 0 }
    }
    val absolute = entries.indexOfFirst { (s, e) -> e == episode && s == null }
    if (absolute >= 0) return absolute
    val anyEpisode = entries.indexOfFirst { (_, e) -> e == episode }
    return anyEpisode.takeIf { it >= 0 }
}
