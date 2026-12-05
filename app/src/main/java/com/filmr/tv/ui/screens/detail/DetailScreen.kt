package com.filmr.tv.ui.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.filmr.tv.core.player.ExternalPlaybackMetadata
import com.filmr.tv.core.player.ExternalPlaybackTracker
import com.filmr.tv.core.player.SubtitleInput
import com.filmr.tv.core.torrent.TorrentState
import com.filmr.tv.domain.model.Stream
import com.filmr.tv.domain.model.StreamSourceType
import com.filmr.tv.ui.components.LoadingIndicator
import com.filmr.tv.ui.theme.FilmrTheme
import java.net.URLEncoder
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(
    viewModel: DetailViewModel = hiltViewModel(),
    externalPlaybackTracker: ExternalPlaybackTracker,
    onBack: () -> Unit,
    onPlayInInternalPlayer: (encodedUrl: String, encodedTitle: String, isTorrent: Boolean) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var resolvingStreamError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmrTheme.colors.Background)
    ) {
        val meta = state.meta
        if (state.isLoadingMeta || meta == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator(modifier = Modifier.size(40.dp))
            }
            return@Box
        }

        val seasons = meta.videos.mapNotNull { it.season }.filter { it > 0 }.distinct().sorted()
        val episodes = meta.videos.filter { (it.season ?: 1) == state.selectedSeason }

        val filteredGroups = state.streamGroups.mapNotNull { group ->
            val filtered = group.streams.filter { s ->
                when (state.activeSourceFilter) {
                    "STREMIO" -> s.sourceType == StreamSourceType.STREMIO_HTTP
                    "CLOUDSTREAM" -> s.sourceType == StreamSourceType.CLOUDSTREAM_PLUGIN
                    "TORRENT" -> s.isTorrent
                    else -> true
                }
            }
            if (filtered.isEmpty()) null else group.copy(streams = filtered)
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Backdrop Header
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp)
                ) {
                    AsyncImage(
                        model = meta.background ?: meta.poster,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to FilmrTheme.colors.Background.copy(alpha = 0.5f),
                                    1.0f to FilmrTheme.colors.Background
                                )
                            )
                    )
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 24.dp)
                    ) {
                        Text(
                            text = meta.name,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = FilmrTheme.colors.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = listOfNotNull(meta.releaseInfo, meta.runtime, meta.imdbRating?.let { "IMDb $it" })
                                .joinToString("  •  "),
                            style = MaterialTheme.typography.bodySmall,
                            color = FilmrTheme.colors.Primary
                        )
                    }
                }
            }

            // Description
            meta.description?.takeIf { it.isNotBlank() }?.let { desc ->
                item {
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = FilmrTheme.colors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 24.dp),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Seasons & Episodes Selector (for Series / Anime)
            if (seasons.isNotEmpty()) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(seasons) { s ->
                            FilterChip(
                                selected = state.selectedSeason == s,
                                onClick = { viewModel.selectSeason(s) },
                                label = { Text("الموسم $s") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = FilmrTheme.colors.Primary,
                                    selectedLabelColor = FilmrTheme.colors.OnSecondary
                                )
                            )
                        }
                    }
                }

                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(episodes, key = { it.id }) { ep ->
                            val isSelected = ep.id == state.selectedVideoId
                            Box(
                                modifier = Modifier
                                    .width(190.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) FilmrTheme.colors.FocusBackground
                                        else FilmrTheme.colors.BackgroundCard
                                    )
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) FilmrTheme.colors.Primary else FilmrTheme.colors.Border,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { viewModel.selectEpisode(ep) }
                                    .padding(12.dp)
                            ) {
                                Column {
                                    Text(
                                        text = "الحلقة ${ep.episode ?: ""}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = FilmrTheme.colors.Primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = ep.title.ifBlank { "Episode ${ep.episode}" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FilmrTheme.colors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Source Filter Tabs (All / Stremio / CloudStream / Torrent)
            item {
                Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                    Text(
                        text = "المصادر المتاحة",
                        style = MaterialTheme.typography.titleMedium,
                        color = FilmrTheme.colors.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "ALL" to "الكل",
                            "STREMIO" to "Stremio",
                            "CLOUDSTREAM" to "CloudStream",
                            "TORRENT" to "Torrent P2P"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = state.activeSourceFilter == key,
                                onClick = { viewModel.setSourceFilter(key) },
                                label = { Text(label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = FilmrTheme.colors.Primary,
                                    selectedLabelColor = FilmrTheme.colors.OnSecondary
                                )
                            )
                        }
                    }
                }
            }

            // Active Torrent Connection Banner
            if (state.torrentState is TorrentState.Connecting) {
                val tConn = state.torrentState as TorrentState.Connecting
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .background(FilmrTheme.colors.BackgroundElevated, RoundedCornerShape(12.dp))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LoadingIndicator(modifier = Modifier.size(22.dp))
                        Text(
                            text = "جاري الاتصال بأقران التورنت (${tConn.phase}) • Seeds: ${tConn.seeds}",
                            style = MaterialTheme.typography.bodySmall,
                            color = FilmrTheme.colors.Primary
                        )
                    }
                }
            }

            resolvingStreamError?.let { err ->
                item {
                    Text(
                        text = err,
                        color = FilmrTheme.colors.Error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }

            if (state.isLoadingStreams) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LoadingIndicator()
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("جاري جلب الروابط من إضافات Stremio و CloudStream...", color = FilmrTheme.colors.TextSecondary)
                    }
                }
            } else if (filteredGroups.isEmpty()) {
                item {
                    Text(
                        text = "لا توجد روابط مطابقة لهذا الفلتر حالياً.",
                        color = FilmrTheme.colors.TextSecondary,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            } else {
                filteredGroups.forEach { group ->
                    items(group.streams) { stream ->
                        StreamItemCard(
                            stream = stream,
                            modifier = Modifier.padding(horizontal = 24.dp),
                            onPlayInternal = {
                                scope.launch {
                                    resolvingStreamError = null
                                    viewModel.resolveStreamPlaybackUrl(stream).fold(
                                        onSuccess = { resolvedUrl ->
                                            val encUrl = URLEncoder.encode(resolvedUrl, "UTF-8")
                                            val encTitle = URLEncoder.encode(meta.name, "UTF-8")
                                            onPlayInInternalPlayer(encUrl, encTitle, stream.isTorrent)
                                        },
                                        onFailure = { e ->
                                            resolvingStreamError = e.message ?: "تعذر تشغيل الرابط"
                                        }
                                    )
                                }
                            },
                            onPlayExternal = {
                                scope.launch {
                                    resolvingStreamError = null
                                    viewModel.resolveStreamPlaybackUrl(stream).fold(
                                        onSuccess = { resolvedUrl ->
                                            val ep = meta.videos.firstOrNull { it.id == state.selectedVideoId }
                                            externalPlaybackTracker.launch(
                                                context = context,
                                                metadata = ExternalPlaybackMetadata(
                                                    contentId = meta.id,
                                                    contentType = meta.type,
                                                    contentName = meta.name,
                                                    poster = meta.poster,
                                                    backdrop = meta.background,
                                                    videoId = state.selectedVideoId,
                                                    season = ep?.season,
                                                    episode = ep?.episode,
                                                    episodeTitle = ep?.title
                                                ),
                                                url = resolvedUrl,
                                                title = meta.name,
                                                headers = stream.resolvedHeaders(),
                                                subtitles = stream.subtitles.map {
                                                    SubtitleInput(it.url, it.label ?: it.lang, it.lang)
                                                },
                                                ownsTorrentStream = stream.isTorrent
                                            )
                                        },
                                        onFailure = { e ->
                                            resolvingStreamError = e.message ?: "تعذر فتح المشغل الخارجي"
                                        }
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamItemCard(
    stream: Stream,
    onPlayInternal: () -> Unit,
    onPlayExternal: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(FilmrTheme.colors.BackgroundCard)
            .border(1.dp, FilmrTheme.colors.Border, RoundedCornerShape(14.dp))
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stream.addonName,
                style = MaterialTheme.typography.labelLarge,
                color = FilmrTheme.colors.Primary,
                fontWeight = FontWeight.Bold
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                stream.badges.take(4).forEach { badge ->
                    Box(
                        modifier = Modifier
                            .background(Color(0xFF1E293B), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badge.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = FilmrTheme.colors.Secondary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stream.displayTitle,
            style = MaterialTheme.typography.bodyMedium,
            color = FilmrTheme.colors.TextPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onPlayInternal,
                colors = ButtonDefaults.buttonColors(
                    containerColor = FilmrTheme.colors.Primary,
                    contentColor = FilmrTheme.colors.OnSecondary
                ),
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("تشغيل داخلي", fontWeight = FontWeight.Bold)
            }

            OutlinedButton(
                onClick = onPlayExternal,
                shape = RoundedCornerShape(50)
            ) {
                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("مشغل خارجي (VLC / MX)", color = FilmrTheme.colors.TextPrimary)
            }
        }
    }
}
