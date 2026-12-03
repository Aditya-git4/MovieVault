package com.cinevault.app.ui.screens.detail

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.cinevault.app.ui.components.AmbientGlassBackground
import com.cinevault.app.ui.components.AppleGlassButton
import com.cinevault.app.ui.components.ApplePrimaryButton
import com.cinevault.app.ui.components.GlassFilterChip
import com.cinevault.app.ui.components.GlassIconButton
import com.cinevault.app.ui.components.GlassSurface
import com.cinevault.app.ui.components.ShimmerGlassBox
import com.cinevault.app.ui.components.springClickable
import com.cinevault.app.ui.theme.AppleBlue
import com.cinevault.app.ui.theme.AppleWhite
import com.cinevault.app.ui.theme.ObsidianBackground
import com.cinevault.app.ui.theme.TextPrimary
import com.cinevault.app.ui.theme.TextSecondary

@Composable
fun DetailScreen(
    onBackClick: () -> Unit,
    onPlayClick: (String) -> Unit,
    viewModel: DetailViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val movie by viewModel.movie.collectAsStateWithLifecycle()
    val isInWatchlist by viewModel.isInWatchlist.collectAsStateWithLifecycle()
    val isResolvingStream by viewModel.isResolvingStream.collectAsStateWithLifecycle()
    val resolvingLabel by viewModel.resolvingLabel.collectAsStateWithLifecycle()
    val selectedQuality by viewModel.selectedQuality.collectAsStateWithLifecycle()
    val isSeriesMode by viewModel.isSeriesMode.collectAsStateWithLifecycle()
    val season by viewModel.season.collectAsStateWithLifecycle()
    val seasonCount by viewModel.seasonCount.collectAsStateWithLifecycle()
    val seriesProgress by viewModel.seriesProgress.collectAsStateWithLifecycle()
    val episodesForSeason by viewModel.episodesForSeason.collectAsStateWithLifecycle()
    val lastPositionMs by viewModel.lastPositionMs.collectAsStateWithLifecycle()

    // Refresh episode progress whenever returning from PlayerScreen
    LaunchedEffect(Unit) {
        viewModel.refreshProgress()
    }

    LaunchedEffect(Unit) {
        viewModel.errorEvents.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    AmbientGlassBackground {
        val currentMovie = movie
        if (currentMovie == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = TextPrimary)
            }
        } else {
            val upNextSeason = seriesProgress.currentSeason
            val upNextEpisode = if (seriesProgress.isWatched(seriesProgress.currentSeason, seriesProgress.currentEpisode)) {
                seriesProgress.currentEpisode + 1
            } else {
                seriesProgress.currentEpisode
            }

            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                ) {
                    // Full-bleed Apple TV+ Hero Poster Backdrop
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(410.dp)
                    ) {
                        if (currentMovie.posterUrl.isNotBlank()) {
                            SubcomposeAsyncImage(
                                model = currentMovie.posterUrl,
                                contentDescription = currentMovie.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                loading = {
                                    ShimmerGlassBox(
                                        modifier = Modifier.fillMaxSize(),
                                        shape = RoundedCornerShape(0.dp)
                                    )
                                }
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color(0x8805060A),
                                            0.35f to Color.Transparent,
                                            0.72f to Color(0xCC05060A),
                                            1.0f to ObsidianBackground
                                        )
                                    )
                                )
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomStart)
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val metadataLine = buildList {
                                if (isSeriesMode) add("SERIES / ANIME")
                                if (currentMovie.year > 0) add(currentMovie.year.toString())
                                if (currentMovie.genre.isNotBlank()) add(currentMovie.genre)
                                if (currentMovie.durationMinutes > 0) add("${currentMovie.durationMinutes} min")
                                if (currentMovie.rating > 0.0) add("★ ${currentMovie.rating}")
                                add(selectedQuality)
                            }.joinToString("  •  ")

                            if (metadataLine.isNotEmpty()) {
                                GlassSurface(
                                    shape = RoundedCornerShape(50),
                                    darkTint = true
                                ) {
                                    Text(
                                        text = metadataLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Text(
                                text = currentMovie.title,
                                style = MaterialTheme.typography.displaySmall,
                                color = TextPrimary
                            )
                        }
                    }

                    // Frosted Glass Content Sheet
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Primary Play / Up Next & Watchlist Actions
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ApplePrimaryButton(
                                onClick = { viewModel.resolveAndPlay(onPlayClick) },
                                enabled = !isResolvingStream,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 15.dp, horizontal = 20.dp)
                            ) {
                                if (isResolvingStream) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = ObsidianBackground
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = resolvingLabel ?: "Resolving...",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val playLabel = when {
                                        isSeriesMode -> "Play S${upNextSeason} E${upNextEpisode}"
                                        lastPositionMs > 5_000L -> "Resume  •  ${formatMinutes(lastPositionMs)}"
                                        else -> "Play HD"
                                    }
                                    Text(playLabel, style = MaterialTheme.typography.labelLarge)
                                }
                            }

                            AppleGlassButton(
                                onClick = viewModel::toggleWatchlist,
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 15.dp)
                            ) {
                                Icon(
                                    imageVector = if (isInWatchlist) {
                                        Icons.Default.Bookmark
                                    } else {
                                        Icons.Default.BookmarkBorder
                                    },
                                    contentDescription = if (isInWatchlist) "Saved" else "Watchlist",
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isInWatchlist) "Saved" else "Save",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        // Up Next / Next Episode Hero Card for Series & Anime
                        AnimatedVisibility(
                            visible = isSeriesMode,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            GlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                elevated = true
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "UP NEXT  •  SEASON ${seriesProgress.nextEpisodeSeason}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = AppleBlue
                                        )
                                        Text(
                                            text = "Episode ${seriesProgress.nextEpisodeNumber}",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = "Current: S${seriesProgress.currentSeason} E${seriesProgress.currentEpisode}  •  ${seriesProgress.watchedEpisodes.size} watched",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = TextSecondary
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(12.dp))

                                    AppleGlassButton(
                                        onClick = { viewModel.resolveAndPlayNextEpisode(onPlayClick) },
                                        enabled = !isResolvingStream,
                                        darkTint = true,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SkipNext,
                                            contentDescription = "Next Episode",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(5.dp))
                                        Text(
                                            text = "Next Ep",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    }
                                }
                            }
                        }

                        // Playback Options Glass Panel (Quality + Movie / Series Mode)
                        GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Stream Quality (HD Preferred)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextSecondary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        viewModel.availableQualities.forEach { quality ->
                                            GlassFilterChip(
                                                label = if (quality == "1080p") "1080p HD" else quality,
                                                selected = quality == selectedQuality,
                                                onClick = { viewModel.selectQuality(quality) }
                                            )
                                        }
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "Title Format",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextSecondary
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        GlassFilterChip(
                                            label = "Movie",
                                            selected = !isSeriesMode,
                                            onClick = { viewModel.setSeriesMode(false) }
                                        )
                                        GlassFilterChip(
                                            label = "Series / Anime",
                                            selected = isSeriesMode,
                                            onClick = { viewModel.setSeriesMode(true) }
                                        )
                                    }
                                }
                            }
                        }

                        // Complete Episode Guide Section (Series / Anime)
                        AnimatedVisibility(
                            visible = isSeriesMode,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Episodes",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Season $season  •  ${episodesForSeason.size} shown",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                }

                                // Season Selector Pills
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(seasonCount) { idx ->
                                        val sNum = idx + 1
                                        GlassFilterChip(
                                            label = "Season $sNum",
                                            selected = sNum == season,
                                            onClick = { viewModel.selectSeason(sNum) }
                                        )
                                    }
                                    item {
                                        GlassIconButton(
                                            onClick = viewModel::addSeasonTab,
                                            icon = Icons.Default.Add,
                                            contentDescription = "More seasons",
                                            size = 38.dp,
                                            iconSize = 18.dp,
                                            darkTint = false
                                        )
                                    }
                                }

                                // Episode List Cards
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    episodesForSeason.forEach { epItem ->
                                        EpisodeGlassRow(
                                            item = epItem,
                                            enabled = !isResolvingStream,
                                            onClick = {
                                                viewModel.resolveAndPlayEpisode(
                                                    seasonNum = epItem.season,
                                                    episodeNum = epItem.episode,
                                                    onResolved = onPlayClick
                                                )
                                            }
                                        )
                                    }
                                }

                                // Load More Episodes button (great for long anime!)
                                AppleGlassButton(
                                    onClick = viewModel::loadMoreEpisodes,
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(vertical = 12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Load More Episodes",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }

                        if (currentMovie.overview.isNotBlank()) {
                            GlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Overview",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = currentMovie.overview,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }

                // Floating Frosted Top Navigation Overlay
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIconButton(
                        onClick = onBackClick,
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                    GlassIconButton(
                        onClick = viewModel::toggleWatchlist,
                        icon = if (isInWatchlist) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                        contentDescription = "Toggle watchlist"
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeGlassRow(
    item: EpisodeUiItem,
    enabled: Boolean,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .springClickable(enabled = enabled, pressedScale = 0.97f, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        elevated = item.isUpNext,
        darkTint = !item.isUpNext
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (item.isUpNext) AppleWhite else Color.White.copy(alpha = 0.14f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${item.episode}",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (item.isUpNext) ObsidianBackground else TextPrimary
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Episode ${item.episode}",
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        if (item.isUpNext) {
                            Text(
                                text = "UP NEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppleBlue
                            )
                        }
                    }

                    val subtitle = when {
                        item.isWatched -> "Season ${item.season}  •  Watched"
                        item.positionMs > 5_000L -> "Season ${item.season}  •  Resume at ${formatMinutes(item.positionMs)}"
                        else -> "Season ${item.season}  •  Episode ${item.episode}"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary
                    )
                }

                if (item.isWatched) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Watched",
                        tint = AppleBlue,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Play Episode ${item.episode}",
                        tint = AppleWhite,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (item.progressFraction > 0.02f && !item.isWatched) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.progressFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(AppleBlue)
                    )
                }
            }
        }
    }
}

private fun formatMinutes(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSeconds / 60L
    val secs = totalSeconds % 60L
    return if (mins > 0L) "${mins}m ${secs}s" else "${secs}s"
}
