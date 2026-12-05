package com.filmr.tv.core.player

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import com.filmr.tv.R
import com.filmr.tv.core.torrent.TorrentService
import com.filmr.tv.data.local.WatchProgressStore
import com.filmr.tv.domain.model.WatchProgress
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

data class SubtitleInput(
    val url: String,
    val name: String,
    val lang: String
)

data class ExternalPlayerInput(
    val url: String,
    val title: String? = null,
    val headers: Map<String, String>? = null,
    val resumePositionMs: Long = 0L,
    val subtitles: List<SubtitleInput>? = null
)

data class ExternalPlayerResult(
    val positionMs: Long,
    val durationMs: Long?,
    val endedByUser: Boolean = true
)

data class ExternalPlaybackMetadata(
    val contentId: String,
    val contentType: String,
    val contentName: String,
    val poster: String?,
    val backdrop: String?,
    val videoId: String,
    val season: Int?,
    val episode: Int?,
    val episodeTitle: String?
)

class ExternalPlayerResultContract : ActivityResultContract<ExternalPlayerInput, ExternalPlayerResult?>() {
    override fun createIntent(context: Context, input: ExternalPlayerInput): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(input.url), "video/*")
            input.title?.let {
                putExtra("title", it)
                putExtra(Intent.EXTRA_TITLE, it)
                putExtra("forcename", it)
            }
            input.headers?.takeIf { it.isNotEmpty() }?.let { hdrs ->
                putExtra("headers", hdrs.entries.map { "${it.key}: ${it.value}" }.toTypedArray())
            }
            if (input.resumePositionMs > 0L) {
                putExtra("position", input.resumePositionMs.toInt())
                putExtra("extra_position", input.resumePositionMs)
                putExtra("startfrom", input.resumePositionMs.toInt())
                putExtra("forceresume", true)
            }
            putExtra("return_result", true)

            val subs = input.subtitles
            if (!subs.isNullOrEmpty()) {
                val uris = subs.map { Uri.parse(it.url) }.toTypedArray()
                val names = subs.map { it.name }.toTypedArray()
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val clip = ClipData("subtitles", arrayOf("application/x-subrip", "text/vtt"), ClipData.Item(uris.first()))
                uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                setClipData(clip)
                putExtra("subs", uris)
                putExtra("subs.name", names)
                putExtra("subtitle_uri", uris)
                putExtra("subtitles_location", uris.first())
                putExtra("forcedsrt", subs.first().url)
            }
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): ExternalPlayerResult? {
        val data = intent ?: return null
        val position = firstPositiveExtra(data, "extra_position", "position")
        val duration = firstPositiveExtra(data, "extra_duration", "duration")
        val endBy = data.getStringExtra("end_by")
        val completed = endBy == "playback_completion"
        if (position == null && !completed) return null
        return ExternalPlayerResult(
            positionMs = position ?: duration ?: 0L,
            durationMs = duration,
            endedByUser = !completed
        )
    }

    private fun firstPositiveExtra(data: Intent, vararg keys: String): Long? {
        for (key in keys) {
            val l = data.getLongExtra(key, -1L)
            if (l > 0L) return l
            val i = data.getIntExtra(key, -1)
            if (i > 0) return i.toLong()
        }
        return null
    }
}

@Singleton
class ExternalPlaybackTracker @Inject constructor(
    private val watchProgressStore: WatchProgressStore,
    private val torrentService: TorrentService
) {
    var activityLauncher: ActivityResultLauncher<ExternalPlayerInput>? = null
    private var pendingMetadata: ExternalPlaybackMetadata? = null
    private var ownsTorrent = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun launch(
        context: Context,
        metadata: ExternalPlaybackMetadata,
        url: String,
        title: String?,
        headers: Map<String, String>?,
        resumePositionMs: Long = 0L,
        subtitles: List<SubtitleInput>? = null,
        ownsTorrentStream: Boolean = false
    ): Boolean {
        pendingMetadata = metadata
        ownsTorrent = ownsTorrentStream
        val input = ExternalPlayerInput(url, title, headers, resumePositionMs, subtitles)
        val launcher = activityLauncher
        if (launcher != null) {
            runCatching {
                launcher.launch(input)
                return true
            }
        }
        return try {
            val intent = ExternalPlayerResultContract().createIntent(context, input).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.player_no_external_player), Toast.LENGTH_LONG).show()
            false
        }
    }

    fun onActivityResult(result: ExternalPlayerResult?) {
        val meta = pendingMetadata
        pendingMetadata = null
        if (ownsTorrent) {
            ownsTorrent = false
            torrentService.stopStream()
        }
        if (meta != null && result != null && result.positionMs > 0L) {
            scope.launch {
                watchProgressStore.saveProgress(
                    WatchProgress(
                        contentId = meta.contentId,
                        contentType = meta.contentType,
                        name = meta.contentName,
                        poster = meta.poster,
                        backdrop = meta.backdrop,
                        videoId = meta.videoId,
                        season = meta.season,
                        episode = meta.episode,
                        episodeTitle = meta.episodeTitle,
                        position = result.positionMs,
                        duration = result.durationMs ?: 0L,
                        lastWatched = System.currentTimeMillis()
                    )
                )
            }
        }
    }
}
