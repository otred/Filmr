package com.filmr.tv.ui.screens.home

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
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.filmr.tv.domain.model.MetaPreview
import com.filmr.tv.ui.components.LoadingIndicator
import com.filmr.tv.ui.components.NuvioMediaCard
import com.filmr.tv.ui.theme.FilmrTheme

@Composable
fun HomeScreen(
    viewModel: HomeViewModel = hiltViewModel(),
    onOpenDetail: (type: String, id: String) -> Unit,
    onOpenAddons: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenTorrentDirect: () -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    var showSearchBar by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmrTheme.colors.Background)
    ) {
        if (state.isLoading && state.catalogRows.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator(modifier = Modifier.size(42.dp))
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                // Top Nuvio-style Navigation Bar + Hero Banner
                item {
                    HeroBannerSection(
                        featured = state.featuredItem,
                        showSearchBar = showSearchBar,
                        searchQuery = state.searchQuery,
                        onSearchQueryChange = viewModel::search,
                        onToggleSearch = { showSearchBar = !showSearchBar },
                        onPlayFeatured = { item -> onOpenDetail(item.type, item.id) },
                        onOpenAddons = onOpenAddons,
                        onOpenPlugins = onOpenPlugins,
                        onOpenTorrentDirect = onOpenTorrentDirect
                    )
                }

                // Search Results Row
                if (showSearchBar && state.searchQuery.isNotBlank()) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                            Text(
                                text = "نتائج البحث (${state.searchResults.size})",
                                style = MaterialTheme.typography.titleMedium,
                                color = FilmrTheme.colors.Primary,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            if (state.isSearching) {
                                LoadingIndicator()
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    items(state.searchResults, key = { it.id }) { item ->
                                        NuvioMediaCard(
                                            item = item,
                                            onClick = { onOpenDetail(item.type, item.id) },
                                            onFocused = { viewModel.onItemFocused(item) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Continue Watching Row
                if (state.continueWatching.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                            Text(
                                text = "متابعة المشاهدة",
                                style = MaterialTheme.typography.titleMedium,
                                color = FilmrTheme.colors.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(state.continueWatching, key = { it.videoId }) { wp ->
                                    NuvioMediaCard(
                                        item = MetaPreview(
                                            id = wp.contentId,
                                            type = wp.contentType,
                                            name = wp.name,
                                            poster = wp.poster,
                                            releaseInfo = if (wp.season != null && wp.episode != null) {
                                                "S${wp.season} E${wp.episode}"
                                            } else null
                                        ),
                                        onClick = { onOpenDetail(wp.contentType, wp.contentId) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Catalog Rows (Cinemeta + Installed Stremio Addons)
                items(state.catalogRows, key = { it.id }) { row ->
                    Column(modifier = Modifier.padding(horizontal = 24.dp)) {
                        Text(
                            text = row.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = FilmrTheme.colors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(row.items, key = { "${row.id}_${it.id}" }) { item ->
                                NuvioMediaCard(
                                    item = item,
                                    onClick = { onOpenDetail(item.type, item.id) },
                                    onFocused = { viewModel.onItemFocused(item) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroBannerSection(
    featured: MetaPreview?,
    showSearchBar: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    onToggleSearch: () -> Unit,
    onPlayFeatured: (MetaPreview) -> Unit,
    onOpenAddons: () -> Unit,
    onOpenPlugins: () -> Unit,
    onOpenTorrentDirect: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp)
    ) {
        AsyncImage(
            model = featured?.background ?: featured?.poster,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to FilmrTheme.colors.Background.copy(alpha = 0.65f),
                        0.45f to FilmrTheme.colors.Background.copy(alpha = 0.35f),
                        1.0f to FilmrTheme.colors.Background
                    )
                )
        )

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
FilmrLogoImage()
FilmrLogoImage()
                Text(
FilmrLogoImage()
                    text = "",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    color = FilmrTheme.colors.Primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = FilmrTheme.colors.TextSecondary
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                TopNavChip(label = "Stremio", onClick = onOpenAddons)
                TopNavChip(label = "CloudStream", onClick = onOpenPlugins)
                TopNavChip(label = "Torrent Magnet", onClick = onOpenTorrentDirect)
                IconButton(onClick = onToggleSearch) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "بحث",
                        tint = FilmrTheme.colors.TextPrimary
                    )
                }
            }
        }

        if (showSearchBar) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
                placeholder = { Text("ابحث عن فيلم أو مسلسل أو أنمي...", color = FilmrTheme.colors.TextTertiary) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = FilmrTheme.colors.Primary,
                    unfocusedBorderColor = FilmrTheme.colors.Border,
                    focusedTextColor = FilmrTheme.colors.TextPrimary,
                    unfocusedTextColor = FilmrTheme.colors.TextPrimary,
                    focusedContainerColor = FilmrTheme.colors.BackgroundCard.copy(alpha = 0.92f),
                    unfocusedContainerColor = FilmrTheme.colors.BackgroundCard.copy(alpha = 0.92f)
                ),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 72.dp, start = 24.dp, end = 24.dp)
                    .fillMaxWidth()
            )
        }

        // Featured Hero Metadata & CTA
        if (featured != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .fillMaxWidth(0.75f)
            ) {
                Text(
                    text = featured.name,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = FilmrTheme.colors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                featured.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = FilmrTheme.colors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                Button(
                    onClick = { onPlayFeatured(featured) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FilmrTheme.colors.Primary,
                        contentColor = FilmrTheme.colors.OnSecondary
                    ),
                    shape = RoundedCornerShape(50)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("عرض الروابط والمشاهدة", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun TopNavChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(FilmrTheme.colors.BackgroundCard.copy(alpha = 0.85f))
            .border(1.dp, FilmrTheme.colors.Border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = FilmrTheme.colors.TextPrimary,
            fontWeight = FontWeight.SemiBold
        )
    }
}
