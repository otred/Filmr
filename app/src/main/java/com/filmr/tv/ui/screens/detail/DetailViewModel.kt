package com.filmr.tv.ui.screens.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filmr.tv.core.addon.StremioAddonService
import com.filmr.tv.core.plugin.PluginManager
import com.filmr.tv.core.torrent.TorrentService
import com.filmr.tv.core.torrent.TorrentState
import com.filmr.tv.data.local.AddonDataStore
import com.filmr.tv.domain.model.AddonStreams
import com.filmr.tv.domain.model.Meta
import com.filmr.tv.domain.model.MetaPreview
import com.filmr.tv.domain.model.Stream
import com.filmr.tv.domain.model.Video
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailUiState(
    val isLoadingMeta: Boolean = true,
    val meta: Meta? = null,
    val selectedSeason: Int = 1,
    val selectedVideoId: String = "",
    val isLoadingStreams: Boolean = false,
    val streamGroups: List<AddonStreams> = emptyList(),
    val activeSourceFilter: String = "ALL",
    val torrentState: TorrentState = TorrentState.Idle,
    val errorMessage: String? = null
)

@HiltViewModel
class DetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val addonDataStore: AddonDataStore,
    private val stremioAddonService: StremioAddonService,
    private val pluginManager: PluginManager,
    private val torrentService: TorrentService
) : ViewModel() {

    val contentType: String = savedStateHandle["type"] ?: "movie"
    val contentId: String = savedStateHandle["id"] ?: ""

    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()

    init {
        observeTorrentState()
        loadDetails()
    }

    private fun observeTorrentState() {
        viewModelScope.launch {
            torrentService.state.collect { tState ->
                _uiState.update { it.copy(torrentState = tState) }
            }
        }
    }

    private fun loadDetails() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingMeta = true) }
            val addons = addonDataStore.addons.first()
            val meta = stremioAddonService.fetchMeta(addons, contentType, contentId)
                ?: Meta(id = contentId, type = contentType, name = contentId)

            val seasons = meta.videos.mapNotNull { it.season }.filter { it > 0 }.distinct().sorted()
            val initialSeason = seasons.firstOrNull() ?: 1
            val initialVideo = if (contentType.equals("movie", ignoreCase = true)) {
                contentId
            } else {
                meta.videos.firstOrNull { (it.season ?: 1) == initialSeason }?.id ?: contentId
            }

            _uiState.update {
                it.copy(
                    isLoadingMeta = false,
                    meta = meta,
                    selectedSeason = initialSeason,
                    selectedVideoId = initialVideo
                )
            }
            loadStreamsForVideo(initialVideo)
        }
    }

    fun selectSeason(season: Int) {
        val meta = _uiState.value.meta ?: return
        val firstEp = meta.videos.firstOrNull { it.season == season }
        _uiState.update {
            it.copy(
                selectedSeason = season,
                selectedVideoId = firstEp?.id ?: it.selectedVideoId
            )
        }
        if (firstEp != null) {
            loadStreamsForVideo(firstEp.id)
        }
    }

    fun selectEpisode(video: Video) {
        _uiState.update { it.copy(selectedVideoId = video.id) }
        loadStreamsForVideo(video.id)
    }

    fun setSourceFilter(filter: String) {
        _uiState.update { it.copy(activeSourceFilter = filter) }
    }

    fun loadStreamsForVideo(videoId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingStreams = true, streamGroups = emptyList(), errorMessage = null) }
            val meta = _uiState.value.meta
            val episodeObj = meta?.videos?.firstOrNull { it.id == videoId }
            val addons = addonDataStore.addons.first()

            val stremioDeferred = async {
                stremioAddonService.fetchStreamsFromAllAddons(addons, contentType, videoId)
            }
            val pluginsDeferred = async {
                pluginManager.queryEnabledPlugins(
                    title = meta?.name ?: contentId,
                    year = meta?.releaseInfo?.take(4),
                    mediaType = contentType,
                    videoId = videoId,
                    season = episodeObj?.season,
                    episode = episodeObj?.episode,
                    imdbId = contentId.takeIf { it.startsWith("tt") }
                )
            }

            val combined = stremioDeferred.await() + pluginsDeferred.await()
            _uiState.update {
                it.copy(
                    isLoadingStreams = false,
                    streamGroups = combined
                )
            }
        }
    }

    suspend fun resolveStreamPlaybackUrl(stream: Stream): Result<String> = runCatching {
        if (stream.isTorrent) {
            val hashOrMagnet = stream.infoHash ?: stream.url
                ?: throw IllegalArgumentException("Torrent stream has no infoHash or magnet link")
            torrentService.startStream(
                infoHashOrMagnet = hashOrMagnet,
                fileIdx = stream.fileIdx,
                trackers = stream.sources.filter { it.startsWith("tracker:") }.map { it.removePrefix("tracker:") }
            )
        } else {
            stream.url ?: stream.externalUrl
                ?: throw IllegalArgumentException("No playable URL in stream")
        }
    }
}
