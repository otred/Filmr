package com.filmr.tv.ui.screens.torrent

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.filmr.tv.core.torrent.TorrentService
import com.filmr.tv.core.torrent.TorrentState
import com.filmr.tv.ui.components.LoadingIndicator
import com.filmr.tv.ui.theme.FilmrTheme
import java.net.URLEncoder
import kotlinx.coroutines.launch

@Composable
fun DirectTorrentScreen(
    torrentService: TorrentService,
    onBack: () -> Unit,
    onPlayStream: (encodedUrl: String, encodedTitle: String) -> Unit
) {
    val torrentState by torrentService.state.collectAsState()
    val cacheState by torrentService.cacheState.collectAsState()
    val scope = rememberCoroutineScope()
    var magnetInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmrTheme.colors.Background)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = FilmrTheme.colors.TextPrimary)
            }
            Text(
                text = "مشغل التورنت المباشر (P2P Torrent)",
                style = MaterialTheme.typography.headlineSmall,
                color = FilmrTheme.colors.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }

        OutlinedTextField(
            value = magnetInput,
            onValueChange = { magnetInput = it },
            placeholder = { Text("الصق رابط magnet:?xt=urn:btih:... أو InfoHash") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        errorMsg = null
                        runCatching {
                            torrentService.startStream(magnetInput.trim())
                        }.fold(
                            onSuccess = { localUrl ->
                                val encUrl = URLEncoder.encode(localUrl, "UTF-8")
                                val encTitle = URLEncoder.encode("Torrent Stream", "UTF-8")
                                onPlayStream(encUrl, encTitle)
                            },
                            onFailure = { e ->
                                errorMsg = e.message ?: "فشل تشغيل التورنت"
                            }
                        )
                    }
                },
                enabled = magnetInput.isNotBlank() && torrentState !is TorrentState.Connecting,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FilmrTheme.colors.Primary,
                    contentColor = FilmrTheme.colors.OnSecondary
                ),
                shape = RoundedCornerShape(50)
            ) {
                if (torrentState is TorrentState.Connecting) {
                    LoadingIndicator(modifier = Modifier.size(18.dp))
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text("بدء البث الفوري", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(onClick = { torrentService.clearCache() }, shape = RoundedCornerShape(50)) {
                Icon(Icons.Default.DeleteSweep, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                val mb = cacheState.usedBytes / (1024 * 1024)
                Text("مسح الكاش (${mb} MB)", color = FilmrTheme.colors.TextPrimary)
            }
        }

        when (val st = torrentState) {
            is TorrentState.Connecting -> Text(
                text = "جاري الاتصال بالأقران (${st.phase}) • Seeds: ${st.seeds}",
                color = FilmrTheme.colors.Primary
            )
            is TorrentState.Streaming -> Text(
                text = "البث نشط • السرعة: ${st.downloadSpeed / 1024} KB/s • Seeds: ${st.seeds}",
                color = FilmrTheme.colors.Success
            )
            is TorrentState.Error -> Text(text = st.message, color = FilmrTheme.colors.Error)
            TorrentState.Idle -> Unit
        }

        errorMsg?.let {
            Text(text = it, color = FilmrTheme.colors.Error)
        }
    }
}
