package com.filmr.tv.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.filmr.tv.domain.model.Addon
import com.filmr.tv.domain.model.PluginRepository
import com.filmr.tv.domain.model.ScraperInfo
import com.filmr.tv.domain.model.WatchProgress
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.filmrDataStore by preferencesDataStore(name = "filmr_tv_prefs")

@Singleton
class AddonDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val KEY_ADDONS = stringPreferencesKey("installed_addons_json")

    val addons: Flow<List<Addon>> = context.filmrDataStore.data.map { prefs ->
        val raw = prefs[KEY_ADDONS]
        if (raw.isNullOrBlank()) {
            defaultAddons()
        } else {
            runCatching { json.decodeFromString<List<Addon>>(raw) }.getOrDefault(defaultAddons())
        }
    }

    suspend fun saveAddons(list: List<Addon>) {
        context.filmrDataStore.edit { prefs ->
            prefs[KEY_ADDONS] = json.encodeToString(list)
        }
    }

    private fun defaultAddons(): List<Addon> = listOf(
        Addon(
            id = "com.linvo.cinemeta",
            name = "Cinemeta (Official Catalog)",
            version = "3.0.13",
            description = "الأفلام والمسلسلات الرائجة والبحث الرسمي",
            transportUrl = "https://v3-cinemeta.strem.io/manifest.json",
            enabled = true
        ),
        Addon(
            id = "org.stremio.torrentio.lite",
            name = "Torrentio (P2P & Debrid)",
            version = "0.0.15",
            description = "مصادر تورنت عالية الجودة (4K / 1080p)",
            transportUrl = "https://torrentio.strem.fun/manifest.json",
            enabled = true
        )
    )
}

@Singleton
class PluginDataStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val KEY_ENABLED = booleanPreferencesKey("plugins_enabled")
    private val KEY_GROUP_BY_REPO = booleanPreferencesKey("plugins_group_by_repo")
    private val KEY_REPOS = stringPreferencesKey("plugin_repos_json")
    private val KEY_SCRAPERS = stringPreferencesKey("plugin_scrapers_json")

    val pluginsEnabled: Flow<Boolean> = context.filmrDataStore.data.map { it[KEY_ENABLED] ?: true }
    val groupStreamsByRepository: Flow<Boolean> = context.filmrDataStore.data.map { it[KEY_GROUP_BY_REPO] ?: false }

    val repositories: Flow<List<PluginRepository>> = context.filmrDataStore.data.map { prefs ->
        prefs[KEY_REPOS]?.let {
            runCatching { json.decodeFromString<List<PluginRepository>>(it) }.getOrNull()
        }.orEmpty()
    }

    val scrapers: Flow<List<ScraperInfo>> = context.filmrDataStore.data.map { prefs ->
        prefs[KEY_SCRAPERS]?.let {
            runCatching { json.decodeFromString<List<ScraperInfo>>(it) }.getOrNull()
        }.orEmpty()
    }

    suspend fun setPluginsEnabled(enabled: Boolean) {
        context.filmrDataStore.edit { it[KEY_ENABLED] = enabled }
    }

    suspend fun setGroupStreamsByRepository(enabled: Boolean) {
        context.filmrDataStore.edit { it[KEY_GROUP_BY_REPO] = enabled }
    }

    suspend fun saveRepositories(list: List<PluginRepository>) {
        context.filmrDataStore.edit { it[KEY_REPOS] = json.encodeToString(list) }
    }

    suspend fun saveScrapers(list: List<ScraperInfo>) {
        context.filmrDataStore.edit { it[KEY_SCRAPERS] = json.encodeToString(list) }
    }
}

@Singleton
class WatchProgressStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val KEY_PROGRESS = stringPreferencesKey("watch_progress_map")

    val allProgress: Flow<List<WatchProgress>> = context.filmrDataStore.data.map { prefs ->
        val raw = prefs[KEY_PROGRESS] ?: return@map emptyList()
        runCatching {
            json.decodeFromString<Map<String, WatchProgress>>(raw)
                .values
                .sortedByDescending { it.lastWatched }
        }.getOrDefault(emptyList())
    }

    suspend fun saveProgress(entry: WatchProgress) {
        context.filmrDataStore.edit { prefs ->
            val current = prefs[KEY_PROGRESS]
                ?.let { runCatching { json.decodeFromString<Map<String, WatchProgress>>(it) }.getOrNull() }
                ?.toMutableMap()
                ?: mutableMapOf()
            current[entry.videoId] = entry
            prefs[KEY_PROGRESS] = json.encodeToString(current)
        }
    }
}
