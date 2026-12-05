package com.filmr.tv.ui.screens.detail
import androidx.lifecycle.*
import com.filmr.tv.core.plugin.PluginManager
import com.filmr.tv.core.torrent.*
import com.filmr.tv.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URL
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
data class DetailUiState(
    val isLoadingMeta: Boolean = true, val meta: Meta? = null,
    val selectedSeason: Int = 1, val selectedVideoId: String = "",
    val isLoadingStreams: Boolean = false,
    val streamGroups: List<AddonStreams> = emptyList(),
    val activeSourceFilter: String = "ALL",
    val torrentState: TorrentState = TorrentState.Idle,
    val errorMessage: String? = null
)
@HiltViewModel
class DetailViewModel @Inject constructor(
    sh: SavedStateHandle, private val pm: PluginManager, private val ts: TorrentService
) : ViewModel() {
    val contentType: String = sh["type"] ?: "movie"
    val contentId: String = sh["id"] ?: ""
    private val _uiState = MutableStateFlow(DetailUiState())
    val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()
    init {
        viewModelScope.launch { ts.state.collect { t -> _uiState.update { it.copy(torrentState = t) } } }
        loadDetails()
    }
    fun loadDetails() { viewModelScope.launch {
        _uiState.update { it.copy(isLoadingMeta = true, errorMessage = null) }
        val m = fetchRichMeta(contentType, contentId)
        val ep = m.videos.firstOrNull { (it.season ?: 1) >= 1 }
        val vid = ep?.id ?: contentId
        _uiState.update { it.copy(isLoadingMeta = false, meta = m, selectedSeason = ep?.season ?: 1, selectedVideoId = vid) }
        loadStreamsForVideo(vid)
    } }
    fun selectSeason(s: Int) { _uiState.update { it.copy(selectedSeason = s) }; _uiState.value.meta?.videos?.firstOrNull { it.season == s }?.id?.let { selectEpisode(it) } }
    fun selectEpisode(id: String) { _uiState.update { it.copy(selectedVideoId = id) }; loadStreamsForVideo(id) }
    fun setSourceFilter(f: String) { _uiState.update { it.copy(activeSourceFilter = f) } }
    fun stopTorrent() = ts.stopStream()
    suspend fun resolveStreamPlaybackUrl(stream: Stream): Result<String> = runCatching {
        if (stream.isTorrent) {
            val target = stream.infoHash?.takeIf { it.isNotBlank() } ?: stream.url?.takeIf { it.startsWith("magnet:", true) } ?: error("رابط غير صالح")
            val tr = stream.sources.filter { it.startsWith("tracker:") }.map { it.drop(8) }
            ts.startStream(infoHashOrMagnet = target, fileIdx = stream.fileIdx, trackers = tr)
        } else stream.url?.takeIf { it.isNotBlank() } ?: error("رابط غير متوفر")
    }
    private fun loadStreamsForVideo(vid: String) { viewModelScope.launch {
        _uiState.update { it.copy(isLoadingStreams = true, streamGroups = emptyList()) }
        val meta = _uiState.value.meta; val title = meta?.name?.takeIf { !it.startsWith("tt") } ?: vid; val ep = meta?.videos?.firstOrNull { it.id == vid }
        val defs = listOf("https://webstreamr.hayd.uk/manifest.json", "https://torrentio.strem.fun/manifest.json", "https://mediafusion.elfhosted.com/manifest.json")
        val groups = withContext(Dispatchers.IO) {
            val res = mutableListOf<AddonStreams>()
            defs.map { url -> async { runCatching {
                val b = url.removeSuffix("/manifest.json"); val lbl = b.substringAfter("//").substringBefore(".")
                val arr = JSONObject(URL("$b/stream/$contentType/$vid.json").readText()).optJSONArray("streams") ?: return@runCatching
                val list = (0 until arr.length()).map { arr.getJSONObject(it) }.map { s ->
                    val h = s.optString("infoHash").ifEmpty { null }; val u = s.optString("url").ifEmpty { null }
                    val tor = h != null || (u?.startsWith("magnet:", true) == true)
                    val src = mutableListOf<String>(); s.optJSONArray("sources")?.let { sa -> for (j in 0 until sa.length()) src.add(sa.getString(j)) }
                    Stream(name = s.optString("name").ifEmpty { null }, title = s.optString("title").ifEmpty { null }, description = s.optString("description").ifEmpty { null }, url = u, infoHash = h, fileIdx = if (s.has("fileIdx")) s.optInt("fileIdx") else null, sources = src, addonName = lbl, sourceType = if (tor) StreamSourceType.TORRENT_P2P else StreamSourceType.STREMIO_HTTP)
                }
    private suspend fun fetchRichMeta(type: String, id: String): Meta = withContext(Dispatchers.IO) {
        for (u in listOf("https://v3-cinemeta.strem.io/meta/$type/$id.json", "https://cinemeta-live.strem.io/meta/$type/$id.json")) {
            runCatching {
                val o = JSONObject(URL(u).readText()).getJSONObject("meta")
                val vids = mutableListOf<Video>()
                o.optJSONArray("videos")?.let { a -> for (i in 0 until a.length()) { val v = a.getJSONObject(i)
                    vids.add(Video(id = v.optString("id"), title = v.optString("title", "الحلقة ${v.optInt("episode", i + 1)}"), season = v.optInt("season", 1), episode = v.optInt("episode", i + 1)))
                } }
                return@withContext Meta(id = id, type = type, name = o.optString("name", id), poster = o.optString("poster").ifEmpty { null }, background = o.optString("background").ifEmpty { null }, logo = o.optString("logo").ifEmpty { null }, description = o.optString("description").ifEmpty { null }, releaseInfo = o.optString("releaseInfo").ifEmpty { null }, imdbRating = o.optString("imdbRating").ifEmpty { null }, runtime = o.optString("runtime").ifEmpty { null }, videos = vids)
            }
        }
        Meta(id = id, type = type, name = id)
    }
    private fun loadStreamsForVideo(vid: String) { viewModelScope.launch {
        _uiState.update { it.copy(isLoadingStreams = true, streamGroups = emptyList()) }
        val meta = _uiState.value.meta; val title = meta?.name?.takeIf { !it.startsWith("tt") } ?: vid; val ep = meta?.videos?.firstOrNull { it.id == vid }
        val defs = listOf("https://webstreamr.hayd.uk/manifest.json", "https://torrentio.strem.fun/manifest.json", "https://mediafusion.elfhosted.com/manifest.json")
        val groups = withContext(Dispatchers.IO) {
            val res = mutableListOf<AddonStreams>()
            defs.map { url -> async { runCatching {
                val b = url.removeSuffix("/manifest.json"); val lbl = b.substringAfter("//").substringBefore(".")
                val arr = JSONObject(URL("$b/stream/$contentType/$vid.json").readText()).optJSONArray("streams") ?: return@runCatching
                val list = (0 until arr.length()).map { arr.getJSONObject(it) }.map { s ->
                    val h = s.optString("infoHash").ifEmpty { null }; val u = s.optString("url").ifEmpty { null }
                    val tor = h != null || (u?.startsWith("magnet:", true) == true)
                    val src = mutableListOf<String>(); s.optJSONArray("sources")?.let { sa -> for (j in 0 until sa.length()) src.add(sa.getString(j)) }
                    Stream(name = s.optString("name").ifEmpty { null }, title = s.optString("title").ifEmpty { null }, description = s.optString("description").ifEmpty { null }, url = u, infoHash = h, fileIdx = if (s.has("fileIdx")) s.optInt("fileIdx") else null, sources = src, addonName = lbl, sourceType = if (tor) StreamSourceType.TORRENT_P2P else StreamSourceType.STREMIO_HTTP)
                }
                if (list.isNotEmpty()) synchronized(res) { res.add(AddonStreams(addonName = lbl, addonLogo = null, sourceType = if (list.any { it.isTorrent }) StreamSourceType.TORRENT_P2P else StreamSourceType.STREMIO_HTTP, streams = list)) }
            } } }.awaitAll()
            runCatching { val pg = pm.queryEnabledPlugins(title = title, year = meta?.releaseInfo?.take(4), mediaType = contentType, videoId = vid, season = ep?.season, episode = ep?.episode, imdbId = contentId.takeIf { it.startsWith("tt") }); if (pg.isNotEmpty()) res.addAll(pg) }
            res
        }
        _uiState.update { it.copy(isLoadingStreams = false, streamGroups = groups) }
    } }
}
    private suspend fun fetchRichMeta(type: String, id: String): Meta = withContext(Dispatchers.IO) {
        for (u in listOf("https://v3-cinemeta.strem.io/meta/$type/$id.json", "https://cinemeta-live.strem.io/meta/$type/$id.json")) {
            runCatching {
                val o = JSONObject(URL(u).readText()).getJSONObject("meta")
                val vids = mutableListOf<Video>()
                o.optJSONArray("videos")?.let { a -> for (i in 0 until a.length()) { val v = a.getJSONObject(i)
                    vids.add(Video(id = v.optString("id"), title = v.optString("title", "الحلقة ${v.optInt("episode", i + 1)}"), season = v.optInt("season", 1), episode = v.optInt("episode", i + 1)))
                } }
                return@withContext Meta(id = id, type = type, name = o.optString("name", id), poster = o.optString("poster").ifEmpty { null }, background = o.optString("background").ifEmpty { null }, logo = o.optString("logo").ifEmpty { null }, description = o.optString("description").ifEmpty { null }, releaseInfo = o.optString("releaseInfo").ifEmpty { null }, imdbRating = o.optString("imdbRating").ifEmpty { null }, runtime = o.optString("runtime").ifEmpty { null }, videos = vids)
            }
        }
        Meta(id = id, type = type, name = id)
    }
    private fun loadStreamsForVideo(vid: String) { viewModelScope.launch {
        _uiState.update { it.copy(isLoadingStreams = true, streamGroups = emptyList()) }
        val meta = _uiState.value.meta; val title = meta?.name?.takeIf { !it.startsWith("tt") } ?: vid; val ep = meta?.videos?.firstOrNull { it.id == vid }
        val defs = listOf("https://webstreamr.hayd.uk/manifest.json", "https://torrentio.strem.fun/manifest.json", "https://mediafusion.elfhosted.com/manifest.json")
        val groups = withContext(Dispatchers.IO) {
            val res = mutableListOf<AddonStreams>()
            defs.map { url -> async { runCatching {
                val b = url.removeSuffix("/manifest.json"); val lbl = b.substringAfter("//").substringBefore(".")
                val arr = JSONObject(URL("$b/stream/$contentType/$vid.json").readText()).optJSONArray("streams") ?: return@runCatching
                val list = (0 until arr.length()).map { arr.getJSONObject(it) }.map { s ->
                    val h = s.optString("infoHash").ifEmpty { null }; val u = s.optString("url").ifEmpty { null }
                    val tor = h != null || (u?.startsWith("magnet:", true) == true)
                    val src = mutableListOf<String>(); s.optJSONArray("sources")?.let { sa -> for (j in 0 until sa.length()) src.add(sa.getString(j)) }
                    Stream(name = s.optString("name").ifEmpty { null }, title = s.optString("title").ifEmpty { null }, description = s.optString("description").ifEmpty { null }, url = u, infoHash = h, fileIdx = if (s.has("fileIdx")) s.optInt("fileIdx") else null, sources = src, addonName = lbl, sourceType = if (tor) StreamSourceType.TORRENT_P2P else StreamSourceType.STREMIO_HTTP)
                }
                if (list.isNotEmpty()) synchronized(res) { res.add(AddonStreams(addonName = lbl, addonLogo = null, sourceType = if (list.any { it.isTorrent }) StreamSourceType.TORRENT_P2P else StreamSourceType.STREMIO_HTTP, streams = list)) }
            } } }.awaitAll()
            runCatching { val pg = pm.queryEnabledPlugins(title = title, year = meta?.releaseInfo?.take(4), mediaType = contentType, videoId = vid, season = ep?.season, episode = ep?.episode, imdbId = contentId.takeIf { it.startsWith("tt") }); if (pg.isNotEmpty()) res.addAll(pg) }
            res
        }
        _uiState.update { it.copy(isLoadingStreams = false, streamGroups = groups) }
    } }
}
