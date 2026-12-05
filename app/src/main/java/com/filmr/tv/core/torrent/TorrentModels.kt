package com.filmr.tv.core.torrent

import androidx.compose.runtime.Immutable

@Immutable
sealed class TorrentState {
    data object Idle : TorrentState()

    data class Connecting(
        val phase: String = "connecting_peers",
        val downloadSpeed: Long = 0L,
        val uploadSpeed: Long = 0L,
        val peers: Int = 0,
        val seeds: Int = 0
    ) : TorrentState()

    data class Streaming(
        val localUrl: String,
        val downloadSpeed: Long = 0L,
        val uploadSpeed: Long = 0L,
        val peers: Int = 0,
        val seeds: Int = 0,
        val bufferProgress: Float = 0f,
        val totalProgress: Float = 0f,
        val downloadedBytes: Long = 0L
    ) : TorrentState()

    data class Error(val message: String) : TorrentState()
}

@Immutable
data class TorrentCacheState(
    val usedBytes: Long = 0L,
    val isClearing: Boolean = false
)

enum class TorrentProfile { SOFT, BALANCED, FAST }

enum class TorrentCacheSize(val bytes: Long) {
    GB_2(2L * 1024L * 1024L * 1024L),
    GB_5(5L * 1024L * 1024L * 1024L),
    GB_10(10L * 1024L * 1024L * 1024L)
}

data class TorrentSettingsData(
    val p2pEnabled: Boolean = true,
    val enableUpload: Boolean = true,
    val hideTorrentStats: Boolean = false,
    val torrentProfile: TorrentProfile = TorrentProfile.BALANCED,
    val cacheSize: TorrentCacheSize = TorrentCacheSize.GB_2
)
