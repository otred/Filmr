package com.filmr.tv.core.streams

import com.filmr.tv.domain.model.StreamBadge

object StreamBadgeBuilder {
    fun buildFromFacts(facts: StreamRankingFacts, isTorrent: Boolean): List<StreamBadge> {
        val list = mutableListOf<StreamBadge>()
        if (facts.resolution >= 2160) {
            list += StreamBadge("4K UHD", tagColor = "#3B1D5E", textColor = "#E879F9")
        } else if (facts.resolution == 1080) {
            list += StreamBadge("1080p", tagColor = "#13314A", textColor = "#38BDF8")
        } else if (facts.resolution == 720) {
            list += StreamBadge("720p", tagColor = "#1E293B", textColor = "#94A3B8")
        }

        if (facts.quality.label.isNotBlank()) {
            list += StreamBadge(facts.quality.label, tagColor = "#1E293B", textColor = "#CBD5E1")
        }
        if ("DV" in facts.visual) {
            list += StreamBadge("Dolby Vision", tagColor = "#311042", textColor = "#F0ABFC")
        }
        if ("HDR" in facts.visual) {
            list += StreamBadge("HDR10", tagColor = "#3A250A", textColor = "#FBBF24")
        }
        if ("ATMOS" in facts.audio) {
            list += StreamBadge("Atmos", tagColor = "#0F2E3D", textColor = "#22D3EE")
        }
        if ("ar" in facts.languages) {
            list += StreamBadge("عربي", tagColor = "#064E3B", textColor = "#34D399")
        }
        if (isTorrent) {
            list += StreamBadge("P2P Torrent", tagColor = "#3F1D1D", textColor = "#F87171")
        }
        return list
    }
}
