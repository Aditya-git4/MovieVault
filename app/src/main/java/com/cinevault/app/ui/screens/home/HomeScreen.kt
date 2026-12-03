package com.cinevault.app.ui.screens.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.repository.WatchHistoryItem
import com.cinevault.app.domain.repository.WatchlistItem
import com.cinevault.app.ui.components.AmbientGlassBackground
import com.cinevault.app.ui.components.AppleGlassButton
import com.cinevault.app.ui.components.ApplePrimaryButton
import com.cinevault.app.ui.components.GlassFilterChip
import com.cinevault.app.ui.components.GlassIconButton
import com.cinevault.app.ui.components.GlassSurface
import com.cinevault.app.ui.components.HomeGreetingHeader
import com.cinevault.app.ui.components.MoviePosterCard
import com.cinevault.app.ui.components.ShimmerGlassBox
import com.cinevault.app.ui.components.springClickable
import com.cinevault.app.ui.theme.AppleBlue
import com.cinevault.app.ui.theme.AppleWhite
import com.cinevault.app.ui.theme.GlassBorderBottom
import com.cinevault.app.ui.theme.GlassBorderTop
import com.cinevault.app.ui.theme.ObsidianSurface
import com.cinevault.app.ui.theme.TextPrimary
import com.cinevault.app.ui.theme.TextSecondary
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    onMovieClick: (String) -> Unit,
    onSearchClick: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val heroMovies by viewModel.heroMovies.collectAsStateWithLifecycle()
    val topTenMovies by viewModel.topTenMovies.collectAsStateWithLifecycle()
    val recommendedMovies by viewModel.recommendedMovies.collectAsStateWithLifecycle()
    val recommendationHeading by viewModel.recommendationHeading.collectAsStateWithLifecycle()
    val recommendationSubheading by viewModel.recommendationSubheading.collectAsStateWithLifecycle()
    val isLoadingRecommendations by viewModel.isLoadingRecommendations.collectAsStateWithLifecycle()
    val catalogRails by viewModel.catalogRails.collectAsStateWithLifecycle()
    val movies by viewModel.movies.collectAsStateWithLifecycle()
    val watchlist by viewModel.watchlist.collectAsStateWithLifecycle()
    val watchlistIds by viewModel.watchlistIds.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedMood by viewModel.selectedMood.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val isLoadingHero by viewModel.isLoadingHero.collectAsStateWithLifecycle()
    val isLoadingGrid by viewModel.isLoadingGrid.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    val openMovie: (Movie) -> Unit = { movie ->
        viewModel.onMovieOpened(movie)
        onMovieClick(movie.id)
    }

    val visibleRails = catalogRails.filter { rail ->
        selectedFilter == HomeFeedFilter.ALL ||
            rail.filter == selectedFilter ||
            rail.filter == HomeFeedFilter.ALL
    }

    AmbientGlassBackground {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // 1. Dynamic Time-of-Day & Date Greeting Header (MovieVault + randomized poetic vibe card)
            item(span = { GridItemSpan(2) }) {
                HomeGreetingHeader(onSearchClick = onSearchClick)
            }

            // 2. Quick Feed Filter Pills (All / Movies / Series / Anime)
            item(span = { GridItemSpan(2) }) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(HomeFeedFilter.entries, key = { it.name }) { filter ->
                        GlassFilterChip(
                            label = filter.label,
                            selected = filter == selectedFilter,
                            onClick = { viewModel.selectFilter(filter) }
                        )
                    }
                }
            }

            // 3. Auto-Advancing Spotlight Hero Carousel (Netflix / Hotstar / Apple TV+ style)
            item(span = { GridItemSpan(2) }) {
                AnimatedContent(
                    targetState = Triple(isLoadingHero, heroMovies, errorMessage),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "heroCarouselTransition"
                ) { (loading, slides, error) ->
                    when {
                        loading && slides.isEmpty() -> {
                            ShimmerGlassBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(290.dp),
                                shape = RoundedCornerShape(28.dp)
                            )
                        }
                        slides.isNotEmpty() -> {
                            HeroSpotlightCarousel(
                                movies = slides,
                                watchlistIds = watchlistIds,
                                onWatchClick = openMovie,
                                onToggleWatchlist = viewModel::toggleWatchlist
                            )
                        }
                        error != null -> {
                            GlassErrorBanner(
                                message = error,
                                onRetry = viewModel::retry
                            )
                        }
                        else -> Spacer(modifier = Modifier.height(1.dp))
                    }
                }
            }

            // 4. Continue Watching Rail (Live Room History)
            if (history.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "Continue Watching",
                            subtitle = "Pick up right where you left off",
                            icon = Icons.Default.History,
                            iconTint = AppleBlue
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(history.take(10), key = { it.movieId }) { entry ->
                                ContinueWatchingGlassCard(
                                    item = entry,
                                    onClick = { onMovieClick(entry.movieId) }
                                )
                            }
                        }
                    }
                }
            }

            // 5. Smart Personalized Recommendations Engine + Mood Chips + Shuffle
            item(span = { GridItemSpan(2) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SectionHeader(
                            title = recommendationHeading,
                            subtitle = recommendationSubheading,
                            icon = Icons.Default.AutoAwesome,
                            iconTint = Color(0xFFFBBF24),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        GlassIconButton(
                            onClick = viewModel::shuffleRecommendations,
                            icon = Icons.Default.Shuffle,
                            contentDescription = "Shuffle recommendations",
                            size = 38.dp,
                            iconSize = 18.dp,
                            darkTint = false
                        )
                    }

                    // Interactive Mood Selector Pills
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(viewModel.moods, key = { it.id }) { mood ->
                            GlassFilterChip(
                                label = mood.label,
                                selected = mood.id == selectedMood.id,
                                onClick = { viewModel.selectMood(mood) }
                            )
                        }
                    }

                    // Recommended Poster Rail
                    if (isLoadingRecommendations && recommendedMovies.isEmpty()) {
                        PosterRailShimmer()
                    } else if (recommendedMovies.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(recommendedMovies, key = { "rec_${it.id}" }) { movie ->
                                RailPosterCard(
                                    movie = movie,
                                    badge = "FOR YOU",
                                    onClick = { openMovie(movie) }
                                )
                            }
                        }
                    }
                }
            }

            // 6. Netflix-Style Top 10 Trending Today Rail
            if (topTenMovies.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "Top 10 Trending Today",
                            subtitle = "Most talked-about titles right now",
                            icon = Icons.Default.LocalFireDepartment,
                            iconTint = Color(0xFFFB7185)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            itemsIndexed(topTenMovies, key = { _, movie -> "top10_${movie.id}" }) { index, movie ->
                                TopTenRankCard(
                                    rank = index + 1,
                                    movie = movie,
                                    onClick = { openMovie(movie) }
                                )
                            }
                        }
                    }
                }
            }

            // 7. My List Rail (Live Room Watchlist)
            if (watchlist.isNotEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(
                            title = "My List",
                            subtitle = "${watchlist.size} saved in your vault",
                            icon = Icons.Default.Bookmark,
                            iconTint = AppleBlue
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(watchlist, key = { "wl_${it.movieId}" }) { entry ->
                                WatchlistGlassCard(
                                    item = entry,
                                    onClick = { onMovieClick(entry.movieId) }
                                )
                            }
                        }
                    }
                }
            }

            // 8. Multi-Genre Live Horizontal Catalog Carousels (Hotstar / Netflix rails)
            visibleRails.forEach { rail ->
                if (rail.isLoading || rail.movies.isNotEmpty()) {
                    item(key = "rail_${rail.id}", span = { GridItemSpan(2) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SectionHeader(
                                title = rail.title,
                                subtitle = rail.subtitle
                            )
                            if (rail.isLoading && rail.movies.isEmpty()) {
                                PosterRailShimmer()
                            } else {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(rail.movies, key = { "${rail.id}_${it.id}" }) { movie ->
                                        RailPosterCard(
                                            movie = movie,
                                            onClick = { openMovie(movie) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 9. Browse Full Catalog Header & Category Filter Chips
            item(span = { GridItemSpan(2) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Browse Catalog",
                        subtitle = "Explore live collections by genre"
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(viewModel.categories, key = { it.label }) { category ->
                            GlassFilterChip(
                                label = category.label,
                                selected = category == selectedCategory,
                                onClick = { viewModel.selectCategory(category) }
                            )
                        }
                    }
                }
            }

            // 10. 2-Column Live Catalog Grid
            if (isLoadingGrid && movies.isEmpty()) {
                items(6) {
                    ShimmerGlassBox(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f),
                        shape = RoundedCornerShape(20.dp)
                    )
                }
            } else if (errorMessage != null && movies.isEmpty()) {
                item(span = { GridItemSpan(2) }) {
                    GlassErrorBanner(
                        message = errorMessage ?: "Unable to reach catalog",
                        onRetry = viewModel::retry
                    )
                }
            } else {
                items(movies, key = { "grid_${it.id}" }) { movie ->
                    MoviePosterCard(
                        movie = movie,
                        onClick = { openMovie(movie) },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroSpotlightCarousel(
    movies: List<Movie>,
    watchlistIds: Set<String>,
    onWatchClick: (Movie) -> Unit,
    onToggleWatchlist: (Movie) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { movies.size })

    LaunchedEffect(movies.size, pagerState.settledPage) {
        if (movies.size <= 1) return@LaunchedEffect
        delay(5_500L)
        val nextPage = (pagerState.currentPage + 1) % movies.size
        pagerState.animateScrollToPage(nextPage)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            pageSpacing = 12.dp,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val movie = movies[page]
            val isSaved = movie.id in watchlistIds
            HeroSpotlightSlide(
                movie = movie,
                slideNumber = page + 1,
                totalSlides = movies.size,
                isSaved = isSaved,
                onWatchClick = { onWatchClick(movie) },
                onToggleWatchlist = { onToggleWatchlist(movie) }
            )
        }

        // Animated Apple-style pill page indicators
        if (movies.size > 1) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(movies.size) { index ->
                    val isSelected = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (isSelected) 22.dp else 6.dp,
                        animationSpec = tween(250),
                        label = "heroIndicatorWidth"
                    )
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) AppleWhite else Color.White.copy(alpha = 0.28f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroSpotlightSlide(
    movie: Movie,
    slideNumber: Int,
    totalSlides: Int,
    isSaved: Boolean,
    onWatchClick: () -> Unit,
    onToggleWatchlist: () -> Unit
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(292.dp)
            .clip(shape)
            .background(ObsidianSurface)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(GlassBorderTop, GlassBorderBottom)),
                shape = shape
            )
            .springClickable(pressedScale = 0.985f, onClick = onWatchClick)
    ) {
        SubcomposeAsyncImage(
            model = movie.posterUrl,
            contentDescription = movie.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = {
                ShimmerGlassBox(modifier = Modifier.fillMaxSize(), shape = shape)
            }
        )

        // Cinematic gradient scrim for crisp legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0x2805060A),
                            Color(0x5A05060A),
                            Color(0xEE05060A)
                        )
                    )
                )
        )

        // Top-left Spotlight glass badge
        GlassSurface(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(14.dp),
            shape = RoundedCornerShape(50),
            darkTint = true
        ) {
            Text(
                text = if (movie.year > 0) "SPOTLIGHT  •  ${movie.year}" else "SPOTLIGHT",
                style = MaterialTheme.typography.labelSmall,
                color = TextPrimary,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        // Top-right slide count badge
        if (totalSlides > 1) {
            GlassSurface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp),
                shape = RoundedCornerShape(50),
                darkTint = true
            ) {
                Text(
                    text = "$slideNumber / $totalSlides",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        // Bottom frosted title & Watch Now / My List CTAs
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = movie.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (movie.genre.isNotBlank()) {
                    Text(
                        text = buildString {
                            append(movie.genre)
                            if (movie.rating > 0.0) {
                                append("  •  ★ ")
                                append(String.format("%.1f", movie.rating))
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ApplePrimaryButton(
                    onClick = onWatchClick,
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 11.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Watch Now",
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                AppleGlassButton(
                    onClick = onToggleWatchlist,
                    darkTint = true,
                    contentPadding = PaddingValues(horizontal = 15.dp, vertical = 11.dp)
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Default.Check else Icons.Default.Add,
                        contentDescription = null,
                        tint = if (isSaved) AppleBlue else TextPrimary,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSaved) "In My List" else "My List",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun TopTenRankCard(
    rank: Int,
    movie: Movie,
    onClick: () -> Unit
) {
    val posterShape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .width(166.dp)
            .height(194.dp)
            .springClickable(pressedScale = 0.95f, onClick = onClick)
    ) {
        // Giant Netflix-style translucent rank number anchored bottom-left
        Text(
            text = rank.toString(),
            style = MaterialTheme.typography.displayLarge.copy(
                fontSize = if (rank >= 10) 76.sp else 94.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-4).sp
            ),
            color = Color.White.copy(alpha = 0.22f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = if (rank >= 10) (-4).dp else 2.dp, y = 10.dp)
        )

        // Crisp frosted poster card layered cleanly over right edge of rank number
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(124.dp)
                .height(186.dp)
                .clip(posterShape)
                .background(ObsidianSurface)
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(listOf(GlassBorderTop, GlassBorderBottom)),
                    shape = posterShape
                )
        ) {
            SubcomposeAsyncImage(
                model = movie.posterUrl,
                contentDescription = movie.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    ShimmerGlassBox(modifier = Modifier.fillMaxSize(), shape = posterShape)
                }
            )

            // Top-left rank pill for instant readability
            GlassSurface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
                shape = RoundedCornerShape(50),
                darkTint = true
            ) {
                Text(
                    text = "#$rank",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = AppleWhite,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xEE05060A))
                        )
                    )
                    .padding(horizontal = 9.dp, vertical = 8.dp)
            ) {
                Text(
                    text = movie.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun RailPosterCard(
    movie: Movie,
    badge: String? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .width(128.dp)
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(ObsidianSurface)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(GlassBorderTop, GlassBorderBottom)),
                shape = shape
            )
            .springClickable(pressedScale = 0.94f, onClick = onClick)
    ) {
        SubcomposeAsyncImage(
            model = movie.posterUrl,
            contentDescription = movie.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = {
                ShimmerGlassBox(modifier = Modifier.fillMaxSize(), shape = shape)
            }
        )

        if (!badge.isNullOrBlank()) {
            GlassSurface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
                shape = RoundedCornerShape(50),
                darkTint = true
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = Color(0xFFFBBF24),
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        } else if (movie.year > 0) {
            GlassSurface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                shape = RoundedCornerShape(50),
                darkTint = true
            ) {
                Text(
                    text = movie.year.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xEE05060A))
                    )
                )
                .padding(10.dp)
        ) {
            Text(
                text = movie.title,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PosterRailShimmer() {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(4) {
            ShimmerGlassBox(
                modifier = Modifier
                    .width(128.dp)
                    .aspectRatio(2f / 3f),
                shape = RoundedCornerShape(18.dp)
            )
        }
    }
}

@Composable
private fun ContinueWatchingGlassCard(
    item: WatchHistoryItem,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .width(214.dp)
            .springClickable(pressedScale = 0.95f, onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        elevated = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = TextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(item.progressFraction.coerceAtLeast(0.06f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(50))
                        .background(AppleBlue)
                )
            }

            Text(
                text = formatHistorySubtitle(item.positionMs, item.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary
            )
        }
    }
}

@Composable
private fun WatchlistGlassCard(
    item: WatchlistItem,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = Modifier
            .width(126.dp)
            .aspectRatio(2f / 3f)
            .clip(shape)
            .background(ObsidianSurface)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(GlassBorderTop, GlassBorderBottom)),
                shape = shape
            )
            .springClickable(pressedScale = 0.94f, onClick = onClick)
    ) {
        SubcomposeAsyncImage(
            model = item.posterUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            loading = {
                ShimmerGlassBox(modifier = Modifier.fillMaxSize(), shape = shape)
            }
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xEC05060A))
                    )
                )
                .padding(10.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelLarge,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = TextSecondary,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GlassErrorBanner(
    message: String,
    onRetry: () -> Unit
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        darkTint = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Unable to load titles",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            AppleGlassButton(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Try Again", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

private fun formatHistorySubtitle(positionMs: Long, durationMs: Long): String {
    val posMin = (positionMs / 60_000L).coerceAtLeast(0L)
    if (durationMs <= 0L) return "${posMin}m watched"
    val remMin = ((durationMs - positionMs).coerceAtLeast(0L) / 60_000L)
    return "${remMin}m left"
}
