package com.filmr.tv.core.torrent

import android.content.Context
import android.util.Log
import com.github.se_bastiaan.torrentstream.StreamStatus
import com.github.se_bastiaan.torrentstream.Torrent
import com.github.se_bastiaan.torrentstream.TorrentOptions
import com.github.se_bastiaan.torrentstream.TorrentStream
import com.github.se_bastiaan.torrentstream.listeners.TorrentListener
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

@Singleton
class TorrentService @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "FilmrTorrentService"
        private const val STREAM_READY_TIMEOUT_MS = 45_000L
    }

    private val _state = MutableStateFlow<TorrentState>(TorrentState.Idle)
    val state: StateFlow<TorrentState> = _state.asStateFlow()

    private val _cacheState = MutableStateFlow(TorrentCacheState())
    val cacheState: StateFlow<TorrentCacheState> = _cacheState.asStateFlow()

    private val startMutex = Mutex()
    private var torrentStream: TorrentStream? = null

    init {
        refreshCacheSize()
    }

    private fun getOrInitStream(): TorrentStream {
        torrentStream?.let { return it }
        val saveDir = File(context.cacheDir, "filmr-torrents").apply { mkdirs() }
        val options = TorrentOptions.Builder()
            .saveLocation(saveDir)
            .removeFilesAfterStop(false)
            .maxConnections(120)
            .maxDownloadSpeed(0)
            .maxUploadSpeed(0)
            .build()
        return TorrentStream.init(options).also { torrentStream = it }
    }

    suspend fun startStream(
        infoHashOrMagnet: String,
        fileIdx: Int? = null,
        trackers: List<String> = emptyList()
    ): String = withContext(Dispatchers.IO) {
        startMutex.withLock {
            stopStreamInternal()
            _state.value = TorrentState.Connecting(phase = "connecting_dht_trackers")

            val magnetUri = if (infoHashOrMagnet.startsWith("magnet:", ignoreCase = true)) {
                infoHashOrMagnet
            } else {
                buildMagnetUri(infoHashOrMagnet, trackers)
            }

            val readyDeferred = CompletableDeferred<String>()
            val engine = getOrInitStream()

            val listener = object : TorrentListener {
                override fun onStreamPrepared(torrent: Torrent) {
                    Log.d(TAG, "Torrent metadata prepared: ${torrent.saveLocation}")
                    if (fileIdx != null && fileIdx >= 0) {
                        runCatching { torrent.setSelectedFileIndex(fileIdx) }
                    }
                    _state.value = TorrentState.Connecting(phase = "buffering_pieces")
                    torrent.startDownload()
                }

                override fun onStreamStarted(torrent: Torrent) {
                    Log.d(TAG, "Torrent stream started")
                }

                override fun onStreamError(torrent: Torrent?, e: Exception) {
                    Log.e(TAG, "Torrent stream error", e)
                    val msg = e.message ?: "Torrent playback failed"
                    _state.value = TorrentState.Error(msg)
                    if (!readyDeferred.isCompleted) {
                        readyDeferred.completeExceptionally(e)
                    }
                }

                override fun onStreamReady(torrent: Torrent) {
                    val localUrl = torrent.videoFile?.toURI()?.toString()
                        ?: "http://127.0.0.1:8888/stream"
                    Log.i(TAG, "Torrent stream ready at $localUrl")
                    _state.value = TorrentState.Streaming(
                        localUrl = localUrl,
                        bufferProgress = 1f
                    )
                    if (!readyDeferred.isCompleted) {
                        readyDeferred.complete(localUrl)
                    }
                }

                override fun onStreamProgress(torrent: Torrent, status: StreamStatus) {
                    val current = _state.value
                    if (current is TorrentState.Streaming) {
                        _state.value = current.copy(
                            downloadSpeed = status.downloadSpeed.toLong(),
                            peers = status.seeds,
                            seeds = status.seeds,
                            bufferProgress = (status.bufferProgress / 100f).coerceIn(0f, 1f),
                            totalProgress = (status.progress / 100f).coerceIn(0f, 1f)
                        )
                    } else if (current is TorrentState.Connecting) {
                        _state.value = current.copy(
                            phase = "buffering_${status.bufferProgress}%",
                            downloadSpeed = status.downloadSpeed.toLong(),
                            seeds = status.seeds,
                            peers = status.seeds
                        )
                    }
                }

                override fun onStreamStopped() {
                    Log.d(TAG, "Torrent stream stopped")
                }
            }

            engine.addListener(listener)
            engine.startStream(magnetUri)

            withTimeout(STREAM_READY_TIMEOUT_MS) {
                readyDeferred.await()
            }
        }
    }

    fun stopStream() {
        stopStreamInternal()
        refreshCacheSize()
    }

    private fun stopStreamInternal() {
        runCatching {
            if (torrentStream?.isStreaming == true) {
                torrentStream?.stopStream()
            }
        }
        _state.value = TorrentState.Idle
    }

    fun clearCache() {
        stopStreamInternal()
        _cacheState.value = _cacheState.value.copy(isClearing = true)
        val saveDir = File(context.cacheDir, "filmr-torrents")
        runCatching { saveDir.deleteRecursively() }
        saveDir.mkdirs()
        _cacheState.value = TorrentCacheState(usedBytes = 0L, isClearing = false)
    }

    private fun refreshCacheSize() {
        val saveDir = File(context.cacheDir, "filmr-torrents")
        val bytes = saveDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        _cacheState.value = _cacheState.value.copy(usedBytes = bytes)
    }
}
