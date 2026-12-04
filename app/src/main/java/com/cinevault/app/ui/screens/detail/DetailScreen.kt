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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Language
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
import androidx.compose.ui.text.style.TextOverflow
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
import java.util.Locale

@Composable
fun DetailScreen(
    onBackClick: () -> Unit,
    onPlayClick: (String) -> Unit,
    viewModel: DetailViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val movie by viewModel.movie.collectAsStateWithLifecycle()
    val isLoadingDetails by viewModel.isLoadingDetails.collectAsStateWithLifecycle()
    val isInWatchlist by viewModel.isInWatchlist.collectAsStateWithLifecycle()
    val isResolvingStream by viewModel.isResolvingStream.collectAsStateWithLifecycle()
    val resolvingLabel by viewModel.resolvingLabel.collectAsStateWithLifecycle()
    val selectedQuality by viewModel.selectedQuality.collectAsStateWithLifecycle()
    val availableDubs by viewModel.availableDubs.collectAsStateWithLifecycle()
    val selectedDub by viewModel.selectedDub.collectAsStateWithLifecycle()
    val isSeriesMode by viewModel.isSeriesMode.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val season by viewModel.season.collectAsStateWithLifecycle()
    val seriesProgress by viewModel.seriesProgress.collectAsStateWithLifecycle()
    val episodesForSeason by viewModel.episodesForSeason.collectAsStateWithLifecycle()
    val lastPositionMs by viewModel.lastPositionMs.collectAsStateWithLifecycle()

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
            val (upNextSeason, upNextEpisode) = viewModel.upNextTarget()
            val nextEpTarget = viewModel.nextEpisodeAfterCurrent()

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
                                if (isSeriesMode) {
                                    add(if (seasons.size > 1) "SERIES • ${seasons.size} SEASONS" else "SERIES")
                                } else {
                                    add("MOVIE")
                                }
                                if (currentMovie.year > 0) add(currentMovie.year.toString())
                                if (currentMovie.durationMinutes > 0) add("${currentMovie.durationMinutes} min")
                                if (currentMovie.rating > 0.0) {
                                    add("★ ${String.format(Locale.US, "%.1f", currentMovie.rating)}")
                                }
                                selectedDub?.label?.let { add(it) }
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
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                    )
                                }
                            }

                            Text(
                                text = currentMovie.title,
                                style = MaterialTheme.typography.displaySmall,
                                color = TextPrimary
                            )

                            if (currentMovie.genre.isNotBlank()) {
                                Text(
                                    text = currentMovie.genre,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Frosted Glass Content Sheet
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // Primary Play / Resume & Watchlist Actions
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
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    val dubBadge = selectedDub?.takeIf { !it.isOriginal }?.label
                                    val playLabel = when {
                                        isSeriesMode -> buildString {
                                            append("Play S${upNextSeason} E${upNextEpisode}")
                                            if (dubBadge != null) append(" • $dubBadge")
                                        }
                                        lastPositionMs > 5_000L -> "Resume • ${formatMinutes(lastPositionMs)}"
                                        dubBadge != null -> "Play $dubBadge HD"
                                        else -> "Play HD"
                                    }
                                    Text(
                                        text = playLabel,
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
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

                        // Up Next / Next Episode Card (ONLY for real Series / Anime)
                        AnimatedVisibility(
                            visible = isSeriesMode && seasons.isNotEmpty() && nextEpTarget != null,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            nextEpTarget?.let { (nextS, nextE) ->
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
                                                text = "UP NEXT  •  SEASON $nextS",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AppleBlue
                                            )
                                            Text(
                                                text = "Episode $nextE",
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
                        }

                        // Playback Options Glass Panel (Audio Dubs + HD Quality — no fake Movie/Series toggle!)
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
                                // Audio / Localized Dubs Selector (Hindi, Tamil, Telugu, Original, etc.)
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Language,
                                            contentDescription = null,
                                            tint = AppleBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = if (isLoadingDetails && availableDubs.isEmpty()) {
                                                "Checking Audio & Dubs..."
                                            } else {
                                                "Audio & Dubbed Languages"
                                            },
                                            style = MaterialTheme.typography.labelLarge,
                                            color = TextSecondary
                                        )
                                    }

                                    if (isLoadingDetails && availableDubs.isEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            ShimmerGlassBox(
                                                modifier = Modifier
                                                    .width(96.dp)
                                                    .height(34.dp),
                                                shape = RoundedCornerShape(50)
                                            )
                                            ShimmerGlassBox(
                                                modifier = Modifier
                                                    .width(80.dp)
                                                    .height(34.dp),
                                                shape = RoundedCornerShape(50)
                                            )
                                        }
                                    } else if (availableDubs.isNotEmpty()) {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            items(availableDubs, key = { it.subjectId }) { dub ->
                                                GlassFilterChip(
                                                    label = dub.label,
                                                    selected = dub.subjectId == selectedDub?.subjectId,
                                                    onClick = { viewModel.selectDub(dub) }
                                                )
                                            }
                                        }
                                    }
                                }

                                // Stream Quality Selector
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
                            }
                        }

                        // Real Episode Guide Section (Shown ONLY when real seasons/episodes exist!)
                        AnimatedVisibility(
                            visible = isSeriesMode && seasons.isNotEmpty(),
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
                                        text = "Season $season  •  ${episodesForSeason.size} Episodes",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = TextSecondary
                                    )
                                }

                                // Real Season Selector Pills
                                if (seasons.size > 1) {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(seasons, key = { it.seasonNumber }) { sInfo ->
                                            GlassFilterChip(
                                                label = "Season ${sInfo.seasonNumber}",
                                                selected = sInfo.seasonNumber == season,
                                                onClick = { viewModel.selectSeason(sInfo.seasonNumber) }
                                            )
                                        }
                                    }
                                }

                                // Real Episode List Cards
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
                            text = item.title.ifBlank { "Episode ${item.episode}" },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.isUpNext) {
                            Text(
                                text = "UP NEXT",
                                style = MaterialTheme.typography.labelSmall,
                                color = AppleBlue
                            )
                        }
                    }

                    val subtitle = buildList {
                        add("Season ${item.season} • Ep ${item.episode}")
                        if (item.durationSeconds >= 60) add("${item.durationSeconds / 60}m")
                        when {
                            item.isWatched -> add("Watched")
                            item.positionMs > 5_000L -> add("Resume ${formatMinutes(item.positionMs)}")
                        }
                    }.joinToString("  •  ")

                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
