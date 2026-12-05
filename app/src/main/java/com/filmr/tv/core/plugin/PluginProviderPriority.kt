package com.filmr.tv.core.plugin

import com.filmr.tv.domain.model.scraperIdFromPluginBingeGroup

data class PluginProviderPlayStat(
    val count: Int,
    val latestIndex: Int
)

fun pluginProviderPlayStats(plays: List<String>): Map<String, PluginProviderPlayStat> {
    if (plays.isEmpty()) return emptyMap()
    val stats = LinkedHashMap<String, PluginProviderPlayStat>()
    plays.forEachIndexed { index, raw ->
        val id = raw.trim()
        if (id.isEmpty()) return@forEachIndexed
        val previous = stats[id]
        stats[id] = PluginProviderPlayStat(
            count = (previous?.count ?: 0) + 1,
            latestIndex = index
        )
    }
    return stats
}

fun <T> List<T>.orderForPluginPlayback(
    id: (T) -> String,
    priorityBingeGroup: String?,
    stats: Map<String, PluginProviderPlayStat>
): List<T> {
    if (size < 2) return this
    val priorityId = scraperIdFromPluginBingeGroup(priorityBingeGroup)
        ?.takeIf { scraperId -> any { id(it) == scraperId } }
    val favoriteId = priorityId ?: stats.maxByOrNull { it.value.count }?.key ?: return this
    val favoriteIndex = indexOfFirst { id(it) == favoriteId }
    if (favoriteIndex <= 0) return this
    val ordered = toMutableList()
    ordered.add(0, ordered.removeAt(favoriteIndex))
    return ordered
}
