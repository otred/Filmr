package com.filmr.tv.ui.screens.addons

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.filmr.tv.core.addon.StremioAddonService
import com.filmr.tv.data.local.AddonDataStore
import com.filmr.tv.domain.model.Addon
import com.filmr.tv.ui.components.LoadingIndicator
import com.filmr.tv.ui.theme.FilmrTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class AddonsViewModel @Inject constructor(
    private val addonDataStore: AddonDataStore,
    private val stremioAddonService: StremioAddonService
) : ViewModel() {

    val addons = addonDataStore.addons
    private val _isAdding = MutableStateFlow(false)
    val isAdding: StateFlow<Boolean> = _isAdding.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun addAddon(url: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            _isAdding.update { true }
            _message.update { null }
            stremioAddonService.fetchManifest(url).fold(
                onSuccess = { addon ->
                    val current = addonDataStore.addons.first().filterNot { it.id == addon.id }
                    addonDataStore.saveAddons(current + addon)
                    _message.update { "تم تثبيت إضافة: ${addon.name}" }
                },
                onFailure = { e ->
                    _message.update { "فشل تثبيت الإضافة: ${e.message}" }
                }
            )
            _isAdding.update { false }
        }
    }

    fun toggleAddon(id: String, enabled: Boolean) {
        viewModelScope.launch {
            val updated = addonDataStore.addons.first().map {
                if (it.id == id) it.copy(enabled = enabled) else it
            }
            addonDataStore.saveAddons(updated)
        }
    }

    fun removeAddon(id: String) {
        viewModelScope.launch {
            val updated = addonDataStore.addons.first().filterNot { it.id == id }
            addonDataStore.saveAddons(updated)
        }
    }
}

@Composable
fun AddonsScreen(
    viewModel: AddonsViewModel = hiltViewModel(),
    onBack: () -> Unit
) {
    val addons by viewModel.addons.collectAsState(initial = emptyList())
    val isAdding by viewModel.isAdding.collectAsState()
    val message by viewModel.message.collectAsState()
    var urlInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmrTheme.colors.Background)
            .padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = FilmrTheme.colors.TextPrimary)
            }
            Text(
                text = "إضافات Stremio",
                style = MaterialTheme.typography.headlineSmall,
                color = FilmrTheme.colors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                placeholder = { Text("الصق رابط manifest.json أو stremio:// ...") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    viewModel.addAddon(urlInput)
                    urlInput = ""
                },
                enabled = !isAdding && urlInput.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FilmrTheme.colors.Primary,
                    contentColor = FilmrTheme.colors.OnSecondary
                )
            ) {
                if (isAdding) LoadingIndicator(modifier = Modifier.size(18.dp))
                else Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("تثبيت", fontWeight = FontWeight.Bold)
            }
        }

        message?.let {
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = it, color = FilmrTheme.colors.Primary, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(modifier = Modifier.height(20.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(addons, key = { it.id }) { addon ->
                AddonCard(
                    addon = addon,
                    onToggle = { viewModel.toggleAddon(addon.id, it) },
                    onRemove = { viewModel.removeAddon(addon.id) }
                )
            }
        }
    }
}

@Composable
private fun AddonCard(addon: Addon, onToggle: (Boolean) -> Unit, onRemove: () -> Unit) {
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
            Text(addon.name, style = MaterialTheme.typography.titleMedium, color = FilmrTheme.colors.TextPrimary)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                addon.description.ifBlank { addon.transportUrl },
                style = MaterialTheme.typography.bodySmall,
                color = FilmrTheme.colors.TextSecondary
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(checked = addon.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Delete, contentDescription = "حذف", tint = FilmrTheme.colors.Error)
            }
        }
    }
}
