package com.filmr.tv.core.streams

import java.util.Locale
import java.util.regex.Pattern as NativePattern

enum class StreamReleaseQuality(val rank: Int, val label: String) {
    REMUX(7, "REMUX"),
    BLURAY(6, "BluRay"),
    WEB_DL(5, "WEB-DL"),
    WEBRIP(4, "WEBRip"),
    HDTV(3, "HDTV"),
    DVD(2, "DVDRip"),
    CAM(1, "CAM"),
    UNKNOWN(0, "")
}

data class StreamRankingFacts(
    val title: String,
    val resolution: Int,
    val quality: StreamReleaseQuality,
    val codec: String,
    val visual: Set<String>,
    val audio: Set<String>,
    val languages: Set<String>,
    val group: String,
    val sizeBytes: Long? = null
) {
    companion object {
        fun parse(title: String, sizeBytes: Long? = null): StreamRankingFacts =
            StreamReleaseParser.parse(title, sizeBytes)
    }
}

private object StreamReleaseParser {
    private fun pattern(value: String) = NativePattern.compile(value, NativePattern.CASE_INSENSITIVE)
    private fun token(value: String) = pattern("(?:^|[^a-z0-9])(?:$value)(?:\\z|[^a-z0-9])")

    private val resolution = pattern("(?:^|[^0-9])(2160|1440|1080|720|576|480|360)p?(?:\\z|[^0-9])")
    private val uhd = token("4k|uhd")
    private val remux = token("remux")
    private val bluray = token("blu[ ._-]?ray|b[dr]rip|bdremux|b[dr]mv")
    private val webDl = token("web[ ._-]?dl|webdl")
    private val webRip = token("web[ ._-]?rip")
    private val hdtv = token("hdtv")
    private val dvd = token("dvd|dvdrip")
    private val cam = token("cam|hdcam|telesync|hdts|ts|tc|scr")
    private val hevc = token("hevc|[xh][ ._-]?265|h265")
    private val avc = token("avc|[xh][ ._-]?264|h264")
    private val av1 = token("av1")
    private val dv = token("dv|dovi|dolby[ ._-]?vision")
    private val hdr = token("hdr|hdr10|hdr10plus|hdr10\\+|hlg")
    private val atmos = token("atmos")
    private val trueHd = token("true[ ._-]?hd")
    private val dtsHd = token("dts[ ._-]?(?:hd|x)")
    private val ddp = token("ddp|e[ ._-]?ac3|dd\\+")
    private val aac = token("aac")
    private val group = pattern("-((?:D-Z0N3)|[a-z0-9][a-z0-9._]{1,31})\\z")
    private val extension = pattern("\\.(?:mkv|mp4|m2ts|ts|avi)\\z")

    private val languagePatterns = linkedMapOf(
        "ar" to token("arabic|ara|ar|مترجم|مدبلج"),
        "en" to token("english|eng|en"),
        "ja" to token("japanese|jpn|ja"),
        "multi" to token("multi|multi[ ._-]?audio"),
        "dual" to token("dual|dual[ ._-]?audio")
    )

    private fun NativePattern.has(text: String) = matcher(text).find()

    fun parse(rawTitle: String, sizeBytes: Long? = null): StreamRankingFacts {
        val text = extension.matcher(rawTitle.take(2048)).replaceFirst("")
        val match = resolution.matcher(text)
        val pixels = if (match.find()) match.group(1)?.toIntOrNull() ?: 0 else if (uhd.has(text)) 2160 else 0
        val quality = when {
            cam.has(text) -> StreamReleaseQuality.CAM
            remux.has(text) -> StreamReleaseQuality.REMUX
            bluray.has(text) -> StreamReleaseQuality.BLURAY
            webRip.has(text) -> StreamReleaseQuality.WEBRIP
            webDl.has(text) -> StreamReleaseQuality.WEB_DL
            hdtv.has(text) -> StreamReleaseQuality.HDTV
            dvd.has(text) -> StreamReleaseQuality.DVD
            else -> StreamReleaseQuality.UNKNOWN
        }
        val visual = buildSet {
            if (dv.has(text)) add("DV")
            if (hdr.has(text)) add("HDR")
        }
        val audio = buildSet {
            if (atmos.has(text)) add("ATMOS")
            if (trueHd.has(text)) add("TRUEHD")
            if (dtsHd.has(text)) add("DTS-HD")
            if (ddp.has(text)) add("DD+")
            if (aac.has(text)) add("AAC")
        }
        val langs = languagePatterns.filterValues { it.has(text) }.keys
        val suffix = group.matcher(text)
        val releaseGroup = if (suffix.find()) suffix.group(1).orEmpty() else ""

        return StreamRankingFacts(
            title = rawTitle,
            resolution = pixels,
            quality = quality,
            codec = when {
                hevc.has(text) -> "HEVC"
                av1.has(text) -> "AV1"
                avc.has(text) -> "AVC"
                else -> ""
            },
            visual = visual,
            audio = audio,
            languages = langs,
            group = releaseGroup,
            sizeBytes = sizeBytes
        )
    }
}

object StreamScorer {
    fun score(facts: StreamRankingFacts, isCached: Boolean = false): Int {
        var total = 0
        total += facts.resolution
        total += facts.quality.rank * 150
        if ("DV" in facts.visual) total += 120
        if ("HDR" in facts.visual) total += 80
        if ("ATMOS" in facts.audio || "TRUEHD" in facts.audio) total += 60
        if ("ar" in facts.languages) total += 250
        if (isCached) total += 400
        return total
    }
}
