package com.filmr.tv.core.torrent

internal val DefaultTorrentTrackers = listOf(
    "udp://tracker.opentrackr.org:1337/announce",
    "udp://open.demonii.com:1337/announce",
    "udp://open.stealth.si:80/announce",
    "udp://tracker.torrent.eu.org:451/announce",
    "udp://tracker.nyaa.vc:6969/announce",
    "udp://tracker.qu.ax:6969/announce",
    "udp://tracker.theoks.net:6969/announce",
    "http://tracker.renfei.net:8080/announce"
)

internal fun canonicalInfoHash(infoHash: String): String {
    val canonical = infoHash.trim().lowercase()
    require(
        (canonical.length == 40 || canonical.length == 64) &&
            canonical.all { it in '0'..'9' || it in 'a'..'f' }
    ) {
        "Torrent infoHash must be 40 or 64 hex chars"
    }
    return canonical
}

internal fun buildMagnetUri(infoHash: String, trackers: List<String> = emptyList()): String {
    val canonicalHash = canonicalInfoHash(infoHash)
    val topic = if (canonicalHash.length == 40) "urn:btih:$canonicalHash" else "urn:btmh:1220$canonicalHash"
    val allTrackers = (DefaultTorrentTrackers + trackers).filter(String::isNotBlank).distinct()
    val trackerParams = allTrackers.joinToString("") { "&tr=${encodeQueryValue(it)}" }
    return "magnet:?xt=$topic$trackerParams"
}

private fun encodeQueryValue(value: String): String = buildString {
    for (byte in value.encodeToByteArray()) {
        val v = byte.toInt() and 0xff
        if ((v in 'a'.code..'z'.code) || (v in 'A'.code..'Z'.code) ||
            (v in '0'.code..'9'.code) || v == '-'.code || v == '.'.code || v == '_'.code || v == '~'.code
        ) {
            append(v.toChar())
        } else {
            append('%')
            append("0123456789ABCDEF"[v ushr 4])
            append("0123456789ABCDEF"[v and 0x0f])
        }
    }
}
