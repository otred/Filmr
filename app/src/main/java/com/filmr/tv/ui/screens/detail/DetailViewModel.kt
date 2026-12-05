package com.filmr.tv.ui.screens.detail
import androidx.lifecycle.*
import com.filmr.tv.core.addon.StremioAddonService
import com.filmr.tv.core.plugin.PluginManager
import com.filmr.tv.core.torrent.*
import com.filmr.tv.data.local.AddonDataStore
import com.filmr.tv.domain.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.net.URL
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
data class DetailUiState(
 val isLoadingMeta: Boolean = true, val meta: Meta? = null, val selectedSeason: Int = 1,
 val selectedVideoId: String = "", val isLoadingStreams: Boolean = false,
 val streamGroups: List<AddonStreams> = emptyList(), val activeSourceFilter: String = "ALL",
 val torrentState: TorrentState = TorrentState.Idle, val errorMessage: String? = null
)
@HiltViewModel
class DetailViewModel @Inject constructor(
 sh: SavedStateHandle, private val ds: AddonDataStore,
 private val stremio: StremioAddonService, private val pm: PluginManager,
 private val ts: TorrentService
) : ViewModel() {
 val contentType: String = sh["type"] ?: "movie"
 val contentId: String = sh["id"] ?: ""
 private val _uiState = MutableStateFlow(DetailUiState())
 val uiState: StateFlow<DetailUiState> = _uiState.asStateFlow()
 init {
  viewModelScope.launch { ts.state.collect { t -> _uiState.update { it.copy(torrentState = t) } } }
  loadDetails()
 }
  loadDetails()
 }
 fun loadDetails() {
  viewModelScope.launch {
   _uiState.update { it.copy(isLoadingMeta = true) }
   val m = fetchRichMeta(contentType, contentId)
   val vid = m.videos.firstOrNull { (it.season ?: 1) >= 1 }?.id ?: contentId
   _uiState.update { it.copy(isLoadingMeta = false, meta = m, selectedVideoId = vid) }
   loadStreamsForVideo(vid)
  }
 }
 fun selectSeason(s: Int) {
  _uiState.update { it.copy(selectedSeason = s) }
  _uiState.value.meta?.videos?.firstOrNull { it.season == s }?.id?.let { selectEpisode(it) }
 }
 fun selectEpisode(id: String) { _uiState.update { it.copy(selectedVideoId = id) }; loadStreamsForVideo(id) }
 fun setSourceFilter(f: String) { _uiState.update { it.copy(activeSourceFilter = f) } }
 fun playTorrent(u: String, t: String, idx: Int? = null) = ts.startStream(u, t, idx)
 fun stopTorrent() = ts.stopStream()
 private suspend fun fetchRichMeta(type: String, id: String): Meta = withContext(Dispatchers.IO) {
  for (u in listOf("https://v3-cinemeta.strem.io/meta/$type/$id.json", "https://cinemeta-live.strem.io/meta/$type/$id.json")) {
   runCatching {
    val o = JSONObject(URL(u).readText()).getJSONObject("meta")
    val vids = mutableListOf<Video>()
    o.optJSONArray("videos")?.let { a ->
     for (i in 0 until a.length()) {
      val v = a.getJSONObject(i)
      vids.add(Video(v.optString("id"), v.optString("title", "الحلقة ${v.optInt("episode", i + 1)}"),
       v.optInt("season", 1), v.optInt("episode", i + 1), v.optString("released"), v.optString("overview"), v.optString("thumbnail")))
     }
    }
    return@withContext Meta(id, type, o.optString("name", id), o.optString("poster"), o.optString("background"),
     o.optString("logo"), o.optString("description"), o.optString("releaseInfo"), o.optString("imdbRating"),
     o.optString("runtime"), videos = vids)
   }
  }
  Meta(id, type, id)
 }
 private fun loadStreamsForVideo(vid: String) {
  viewModelScope.launch {
   _uiState.update { it.copy(isLoadingStreams = true, streamGroups = emptyList()) }
   val title = _uiState.value.meta?.name?.takeIf { !it.startsWith("tt") } ?: vid
   val defs = listOf("https://webstreamr.hayd.uk/manifest.json", "https://torrentio.strem.fun/manifest.json", "https://mediafusion.elfhosted.com/manifest.json")
   val saved = runCatching { ds.addonsFlow.first().map { it.transportUrl } }.getOrDefault(emptyList())
   val groups = withContext(Dispatchers.IO) {
    val res = mutableListOf<AddonStreams>()
    (saved + defs).distinct().map { url -> async { runCatching {
     val b = url.removeSuffix("/manifest.json")
     val arr = JSONObject(URL("$b/stream/$contentType/$vid.json").readText()).optJSONArray("streams") ?: return@runCatching
     val list = (0 until arr.length()).map { arr.getJSONObject(it) }.map { s ->
      Stream(name = s.optString("name", "Stream"), title = s.optString("title", title),
       url = s.optString("url").ifEmpty { null }, infoHash = s.optString("infoHash").ifEmpty { null })
     }
     if (list.isNotEmpty()) synchronized(res) { res.add(AddonStreams(b.substringAfter("//").substringBefore("/"), list)) }
    } } }.awaitAll()
    runCatching { val cs = pm.searchAndLoadStreams(title, contentType); if (cs.isNotEmpty()) res.add(AddonStreams("CloudStream", cs)) }
    res
   }
   _uiState.update { it.copy(isLoadingStreams = false, streamGroups = groups) }
  }
 }
}
