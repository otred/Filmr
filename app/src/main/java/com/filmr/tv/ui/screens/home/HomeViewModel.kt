package com.filmr.tv.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filmr.tv.core.addon.StremioAddonService
import com.filmr.tv.data.local.AddonDataStore
import com.filmr.tv.data.local.WatchProgressStore
import com.filmr.tv.domain.model.MetaPreview
import com.filmr.tv.domain.model.WatchProgress
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CatalogRow(
    val id: String,
    val title: String,
    val items: List<MetaPreview>
)

data class HomeUiState(
    val isLoading: Boolean = true,
    val featuredItem: MetaPreview? = null,
    val catalogRows: List<CatalogRow> = emptyList(),
    val continueWatching: List<WatchProgress> = emptyList(),
    val searchQuery: String = "",
    val searchResults: List<MetaPreview> = emptyList(),
    val isSearching: Boolean = false
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val addonDataStore: AddonDataStore,
    private val stremioAddonService: StremioAddonService,
    private val watchProgressStore: WatchProgressStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        loadCatalogs()
        observeContinueWatching()
    }

    private fun observeContinueWatching() {
        viewModelScope.launch {
            watchProgressStore.allProgress.collect { list ->
                _uiState.update { it.copy(continueWatching = list.filterNot { wp -> wp.isCompleted() }) }
            }
        }
    }

    fun loadCatalogs() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val addons = addonDataStore.addons.first().filter { it.enabled }
            val rows = mutableListOf<CatalogRow>()

            // Fetch standard Cinemeta / Addon catalogs in parallel
            val targets = listOf(
                Triple("movie", "top", "أفلام رائجة الآن"),
                Triple("series", "top", "مسلسلات رائجة الآن"),
                Triple("movie", "imdbRating", "الأعلى تقييماً")
            )

            val fetchedRows = coroutineScope {
                targets.map { (type, catId, title) ->
                    async {
                        for (addon in addons) {
                            val items = stremioAddonService.fetchCatalog(addon, type, catId)
                            if (items.isNotEmpty()) {
                                return@async CatalogRow("${type}_$catId", title, items.take(20))
                            }
                        }
                        null
                    }
                }.awaitAll().filterNotNull()
            }

            rows.addAll(fetchedRows)

            // Also load custom catalogs exposed by user-installed Stremio addons
            for (addon in addons) {
                for (catalog in addon.catalogs.take(3)) {
                    if (catalog.extra.any { it.isRequired }) continue
                    val key = "${addon.id}_${catalog.type}_${catalog.id}"
                    if (rows.any { it.id == key }) continue
                    val items = stremioAddonService.fetchCatalog(addon, catalog.type, catalog.id)
                    if (items.isNotEmpty()) {
                        rows += CatalogRow(key, "${catalog.name} • ${addon.name}", items.take(20))
                    }
                }
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    catalogRows = rows,
                    featuredItem = it.featuredItem ?: rows.firstOrNull()?.items?.firstOrNull()
                )
            }
        }
    }

    fun onItemFocused(item: MetaPreview) {
        _uiState.update { it.copy(featuredItem = item) }
    }

    fun search(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            val addons = addonDataStore.addons.first().filter { it.enabled }
            val results = coroutineScope {
                listOf("movie", "series").flatMap { type ->
                    addons.map { addon ->
                        async { stremioAddonService.fetchCatalog(addon, type, "top", searchQuery = query) }
                    }
                }.awaitAll().flatten().distinctBy { it.id }
            }
            _uiState.update { it.copy(isSearching = false, searchResults = results) }
        }
    }
}
