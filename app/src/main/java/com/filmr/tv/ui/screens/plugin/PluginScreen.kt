package com.filmr.tv.ui.screens.plugin

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filmr.tv.core.plugin.PluginManager
import com.filmr.tv.core.qr.DeviceIpAddress
import com.filmr.tv.core.qr.QrCodeGenerator
import com.filmr.tv.core.qr.RepositoryConfigServer
import com.filmr.tv.domain.model.PluginRepository
import com.filmr.tv.domain.model.ScraperInfo
import com.filmr.tv.ui.components.LoadingIndicator
import com.filmr.tv.ui.theme.FilmrTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PluginUiState(
    val pluginsEnabled: Boolean = true,
    val repositories: List<PluginRepository> = emptyList(),
    val scrapers: List<ScraperInfo> = emptyList(),
    val isAddingRepo: Boolean = false,
    val testingScraperId: String? = null,
    val statusMessage: String? = null,
    val qrBitmap: Bitmap? = null,
    val qrServerUrl: String? = null
)

@HiltViewModel
class PluginViewModel @Inject constructor(
    private val pluginManager: PluginManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(PluginUiState())
    val uiState: StateFlow<PluginUiState> = _uiState.asStateFlow()
    private var configServer: RepositoryConfigServer? = null

    init {
        viewModelScope.launch {
            combine(
                pluginManager.pluginsEnabled,
                pluginManager.repositories,
                pluginManager.scrapers
            ) { enabled, repos, scrapers ->
                Triple(enabled, repos, scrapers)
            }.collect { (enabled, repos, scrapers) ->
                _uiState.update {
                    it.copy(pluginsEnabled = enabled, repositories = repos, scrapers = scrapers)
                }
            }
        }
    }

    fun setPluginsEnabled(enabled: Boolean) {
        viewModelScope.launch { pluginManager.setPluginsEnabled(enabled) }
    }

    fun addRepository(url: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAddingRepo = true, statusMessage = null) }
            pluginManager.addRepository(url).fold(
                onSuccess = { repo ->
                    _uiState.update {
                        it.copy(
                            isAddingRepo = false,
                            statusMessage = "تمت إضافة مستودع ${repo.name} (${repo.scraperCount} مزود)"
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(isAddingRepo = false, statusMessage = "خطأ: ${e.message}")
                    }
                }
            )
        }
    }

    fun refreshRepository(repoId: String) {
        viewModelScope.launch {
            pluginManager.refreshRepository(repoId)
            _uiState.update { it.copy(statusMessage = "تم تحديث المستودع") }
        }
    }

    fun removeRepository(repoId: String) {
        viewModelScope.launch {
            pluginManager.removeRepository(repoId)
            _uiState.update { it.copy(statusMessage = "تم حذف المستودع") }
        }
    }

    fun toggleScraper(scraperId: String, enabled: Boolean) {
        viewModelScope.launch { pluginManager.toggleScraper(scraperId, enabled) }
    }

    fun testScraper(scraperId: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(testingScraperId = scraperId, statusMessage = null) }
            pluginManager.testScraper(scraperId).fold(
                onSuccess = { (results, _) ->
                    _uiState.update {
                        it.copy(
                            testingScraperId = null,
                            statusMessage = "نتيجة الاختبار: تم العثور على ${results.size} رابط"
                        )
                    }
                },
                onFailure = { e ->
                    _uiState.update {
                        it.copy(testingScraperId = null, statusMessage = "فشل الاختبار: ${e.message}")
                    }
                }
            )
        }
    }

    fun startQrMode(ipAddress: String?) {
        if (ipAddress.isNullOrBlank()) {
            _uiState.update { it.copy(statusMessage = "تعذر الحصول على عنوان IP للشبكة المحلية") }
            return
        }
        stopQrMode()
        val server = RepositoryConfigServer.startOnAvailablePort(
            currentRepositoriesProvider = {
                _uiState.value.repositories.map {
                    RepositoryConfigServer.RepositoryInfo(it.url, it.name, it.description)
                }
            },
            onChangeProposed = { pending ->
                pending.proposedUrls.forEach { addRepository(it) }
            }
        ) ?: return
        configServer = server
        val url = "http://$ipAddress:${server.listeningPort}"
        _uiState.update {
            it.copy(qrServerUrl = url, qrBitmap = QrCodeGenerator.generate(url, 420))
        }
    }

    fun stopQrMode() {
        configServer?.stop()
        configServer = null
        _uiState.update { it.copy(qrServerUrl = null, qrBitmap = null) }
    }

    override fun onCleared() {
        stopQrMode()
        super.onCleared()
    }
}

@Composable
fun PluginScreen(
    viewModel: PluginViewModel = hiltViewModel(),
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var repoUrl by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose { viewModel.stopQrMode() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmrTheme.colors.Background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = FilmrTheme.colors.TextPrimary)
                        }
                        Text(
                            text = "إضافات CloudStream والمستودعات",
                            style = MaterialTheme.typography.headlineSmall,
                            color = FilmrTheme.colors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(onClick = { viewModel.startQrMode(DeviceIpAddress.get(context)) }) {
                        Icon(Icons.Default.QrCode2, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إدارة من الجوال (QR)")
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = repoUrl,
                        onValueChange = { repoUrl = it },
                        placeholder = { Text("رابط مستودع CloudStream repo.json أو user/repo") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            viewModel.addRepository(repoUrl)
                            repoUrl = ""
                        },
                        enabled = !state.isAddingRepo && repoUrl.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = FilmrTheme.colors.Primary,
                            contentColor = FilmrTheme.colors.OnSecondary
                        )
                    ) {
                        if (state.isAddingRepo) LoadingIndicator(modifier = Modifier.size(18.dp))
                        else Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("إضافة مستودع", fontWeight = FontWeight.Bold)
                    }
                }
            }

            state.statusMessage?.let { msg ->
                item {
                    Text(msg, color = FilmrTheme.colors.Primary, style = MaterialTheme.typography.bodySmall)
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(FilmrTheme.colors.BackgroundCard)
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("تفعيل محرك الإضافات (CloudStream / JS)", color = FilmrTheme.colors.TextPrimary)
                    Switch(checked = state.pluginsEnabled, onCheckedChange = viewModel::setPluginsEnabled)
                }
            }

            items(state.repositories, key = { it.id }) { repo ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(FilmrTheme.colors.BackgroundCard)
                        .border(1.dp, FilmrTheme.colors.Border, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(repo.name, style = MaterialTheme.typography.titleMedium, color = FilmrTheme.colors.TextPrimary)
                        Text("${repo.scraperCount} مزود • ${repo.repoType.name}", style = MaterialTheme.typography.bodySmall, color = FilmrTheme.colors.TextSecondary)
                    }
                    Row {
                        IconButton(onClick = { viewModel.refreshRepository(repo.id) }) {
                            Icon(Icons.Default.Refresh, contentDescription = "تحديث", tint = FilmrTheme.colors.Primary)
                        }
                        IconButton(onClick = { viewModel.removeRepository(repo.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "حذف", tint = FilmrTheme.colors.Error)
                        }
                    }
                }
            }

            items(state.scrapers, key = { it.id }) { scraper ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(FilmrTheme.colors.BackgroundCard)
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(scraper.name, style = MaterialTheme.typography.titleSmall, color = FilmrTheme.colors.TextPrimary)
                        Text("اللغة: ${scraper.language} • الإصدار: ${scraper.version}", style = MaterialTheme.typography.labelSmall, color = FilmrTheme.colors.TextSecondary)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { viewModel.testScraper(scraper.id) },
                            enabled = state.testingScraperId != scraper.id && scraper.enabled
                        ) {
                            if (state.testingScraperId == scraper.id) LoadingIndicator(modifier = Modifier.size(16.dp))
                            else Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("اختبار")
                        }
                        Switch(checked = scraper.enabled, onCheckedChange = { viewModel.toggleScraper(scraper.id, it) })
                    }
                }
            }
        }

        // QR Code Overlay Modal
        if (state.qrBitmap != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("امسح الرمز بكاميرا الجوال لإضافة روابط المستودعات", color = Color.White)
                    Spacer(modifier = Modifier.height(16.dp))
                    Image(
                        bitmap = state.qrBitmap!!.asImageBitmap(),
                        contentDescription = "QR",
                        modifier = Modifier.size(220.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(state.qrServerUrl.orEmpty(), color = FilmrTheme.colors.Primary)
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(onClick = viewModel::stopQrMode) {
                        Text("إغلاق")
                    }
                }
            }
        }
    }
}
