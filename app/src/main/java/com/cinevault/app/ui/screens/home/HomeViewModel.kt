package com.cinevault.app.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cinevault.app.data.local.UserTasteStore
import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.repository.LibraryRepository
import com.cinevault.app.domain.repository.MovieRepository
import com.cinevault.app.domain.repository.WatchHistoryItem
import com.cinevault.app.domain.repository.WatchlistItem
import com.cinevault.app.ui.components.DayPhase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class HomeFeedFilter(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    SERIES("Series"),
    ANIME("Anime")
}

data class MoodPreset(
    val id: String,
    val label: String,
    val query: String,
    val subtitle: String
)

data class DiscoveryCategory(
    val label: String,
    val query: String
)

data class CatalogRail(
    val id: String,
    val title: String,
    val subtitle: String,
    val query: String,
    val filter: HomeFeedFilter,
    val movies: List<Movie> = emptyList(),
    val isLoading: Boolean = true
)

private data class RecommendationSeed(
    val query: String,
    val heading: String,
    val subheading: String
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val movieRepository: MovieRepository,
    private val libraryRepository: LibraryRepository,
    private val userTasteStore: UserTasteStore
) : ViewModel() {

    val moods: List<MoodPreset> = listOf(
        MoodPreset("for_you", "For You", "", "Tailored to your taste"),
        MoodPreset("mind_bending", "Mind-Bending", "Christopher Nolan", "Twisted narratives & bold cinema"),
        MoodPreset("adrenaline", "Adrenaline", "John Wick", "High-octane action & thrillers"),
        MoodPreset("scifi", "Sci-Fi Worlds", "Dune", "Vast futures & cosmic journeys"),
        MoodPreset("anime", "Anime Nights", "Naruto", "Iconic arcs & vibrant animation"),
        MoodPreset("binge", "Binge Series", "Stranger Things", "Addictive multi-season stories"),
        MoodPreset("crime", "Crime & Mystery", "Breaking Bad", "Sharp tension & dark intrigue")
    )

    val categories: List<DiscoveryCategory> = listOf(
        DiscoveryCategory("Featured", "2025"),
        DiscoveryCategory("Action", "Avengers"),
        DiscoveryCategory("Sci-Fi", "Dune"),
        DiscoveryCategory("Thriller", "Batman"),
        DiscoveryCategory("Series", "Breaking"),
        DiscoveryCategory("Anime", "One Piece"),
        DiscoveryCategory("Adventure", "Avatar"),
        DiscoveryCategory("Crime", "Godfather")
    )

    private val initialRails: List<CatalogRail> = listOf(
        CatalogRail("action", "Blockbuster Action", "High-stakes spectacles", "Avengers", HomeFeedFilter.MOVIES),
        CatalogRail("scifi", "Sci-Fi & Mind-Benders", "Beyond imagination", "Interstellar", HomeFeedFilter.MOVIES),
        CatalogRail("series", "Binge-Worthy Series", "Just one more episode", "Stranger Things", HomeFeedFilter.SERIES),
        CatalogRail("anime", "Popular Anime", "Fan-favorite arcs", "Demon Slayer", HomeFeedFilter.ANIME),
        CatalogRail("crime", "Crime & Thrillers", "Edge-of-your-seat tension", "Batman", HomeFeedFilter.MOVIES),
        CatalogRail("adventure", "Epic Adventures", "Unforgettable worlds", "Avatar", HomeFeedFilter.ALL)
    )

    private val _selectedFilter = MutableStateFlow(HomeFeedFilter.ALL)
    val selectedFilter: StateFlow<HomeFeedFilter> = _selectedFilter.asStateFlow()

    private val _selectedMood = MutableStateFlow(moods.first())
    val selectedMood: StateFlow<MoodPreset> = _selectedMood.asStateFlow()

    private val _selectedCategory = MutableStateFlow(categories.first())
    val selectedCategory: StateFlow<DiscoveryCategory> = _selectedCategory.asStateFlow()

    private val _heroMovies = MutableStateFlow<List<Movie>>(emptyList())
    val heroMovies: StateFlow<List<Movie>> = _heroMovies.asStateFlow()

    private val _topTenMovies = MutableStateFlow<List<Movie>>(emptyList())
    val topTenMovies: StateFlow<List<Movie>> = _topTenMovies.asStateFlow()

    private val _recommendedMovies = MutableStateFlow<List<Movie>>(emptyList())
    val recommendedMovies: StateFlow<List<Movie>> = _recommendedMovies.asStateFlow()

    private val _recommendationHeading = MutableStateFlow("Picked for You")
    val recommendationHeading: StateFlow<String> = _recommendationHeading.asStateFlow()

    private val _recommendationSubheading = MutableStateFlow(DayPhase.current().recommendationSubtitle)
    val recommendationSubheading: StateFlow<String> = _recommendationSubheading.asStateFlow()

    private val _isLoadingRecommendations = MutableStateFlow(true)
    val isLoadingRecommendations: StateFlow<Boolean> = _isLoadingRecommendations.asStateFlow()

    private val _catalogRails = MutableStateFlow(initialRails)
    val catalogRails: StateFlow<List<CatalogRail>> = _catalogRails.asStateFlow()

    private val _isLoadingHero = MutableStateFlow(true)
    val isLoadingHero: StateFlow<Boolean> = _isLoadingHero.asStateFlow()

    private val _isLoadingGrid = MutableStateFlow(true)
    val isLoadingGrid: StateFlow<Boolean> = _isLoadingGrid.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    val movies: StateFlow<List<Movie>> = movieRepository.getMovies()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val watchlist: StateFlow<List<WatchlistItem>> = libraryRepository.observeWatchlist()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val watchlistIds: StateFlow<Set<String>> = watchlist
        .map { items -> items.mapTo(HashSet()) { it.movieId } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptySet()
        )

    val history: StateFlow<List<WatchHistoryItem>> = libraryRepository.observeHistory()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    private var recommendationShuffleStep = 0

    init {
        loadInitialFrontpage()
    }

    private fun loadInitialFrontpage() {
        viewModelScope.launch {
            _isLoadingHero.value = true
            _isLoadingGrid.value = true
            _errorMessage.value = null

            val featuredResult = movieRepository.loadCategory(categories.first().query)
            featuredResult.onSuccess { list ->
                _heroMovies.value = list.take(5)
                _topTenMovies.value = list.take(10)
            }.onFailure { error ->
                _errorMessage.value = error.localizedMessage ?: error::class.simpleName ?: "Unable to load catalog"
            }

            _isLoadingHero.value = false
            _isLoadingGrid.value = false
        }

        viewModelScope.launch {
            loadRecommendations(_selectedMood.value, recommendationShuffleStep)
        }

        viewModelScope.launch {
            loadAllCatalogRails()
        }
    }

    private suspend fun loadAllCatalogRails() = coroutineScope {
        initialRails.map { rail ->
            async {
                val result = movieRepository.fetchRail(rail.query)
                val items = result.getOrDefault(emptyList()).take(12)
                _catalogRails.update { current ->
                    current.map { existing ->
                        if (existing.id == rail.id) {
                            existing.copy(movies = items, isLoading = false)
                        } else {
                            existing
                        }
                    }
                }
            }
        }.awaitAll()
    }

    fun selectFilter(filter: HomeFeedFilter) {
        if (_selectedFilter.value == filter) return
        _selectedFilter.value = filter

        val mappedCategory = when (filter) {
            HomeFeedFilter.ALL -> categories[0]
            HomeFeedFilter.MOVIES -> categories[1]
            HomeFeedFilter.SERIES -> categories[4]
            HomeFeedFilter.ANIME -> categories[5]
        }
        selectCategory(mappedCategory)

        viewModelScope.launch {
            val spotlightQuery = when (filter) {
                HomeFeedFilter.ALL -> "2025"
                HomeFeedFilter.MOVIES -> "Avengers"
                HomeFeedFilter.SERIES -> "Stranger Things"
                HomeFeedFilter.ANIME -> "One Piece"
            }
            movieRepository.fetchRail(spotlightQuery).onSuccess { list ->
                if (list.isNotEmpty()) {
                    _heroMovies.value = list.take(5)
                }
            }
        }
    }

    fun selectMood(mood: MoodPreset) {
        _selectedMood.value = mood
        viewModelScope.launch {
            loadRecommendations(mood, recommendationShuffleStep)
        }
    }

    fun shuffleRecommendations() {
        recommendationShuffleStep += 1
        val currentMood = _selectedMood.value
        if (currentMood.id != "for_you") {
            val currentIdx = moods.indexOfFirst { it.id == currentMood.id }.coerceAtLeast(0)
            val nextMood = moods[(currentIdx + 1) % moods.size]
            _selectedMood.value = nextMood
            viewModelScope.launch {
                loadRecommendations(nextMood, recommendationShuffleStep)
            }
        } else {
            viewModelScope.launch {
                loadRecommendations(currentMood, recommendationShuffleStep)
            }
        }
    }

    fun selectCategory(category: DiscoveryCategory) {
        if (_selectedCategory.value == category && movies.value.isNotEmpty() && _errorMessage.value == null) {
            return
        }
        _selectedCategory.value = category
        loadCategory(category)
    }

    fun toggleWatchlist(movie: Movie) {
        viewModelScope.launch {
            libraryRepository.toggleWatchlist(
                movieId = movie.id,
                title = movie.title,
                posterUrl = movie.posterUrl
            )
        }
    }

    fun onMovieOpened(movie: Movie) {
        userTasteStore.recordTitleInteraction(movie.title)
    }

    fun retry() {
        if (_heroMovies.value.isEmpty()) {
            loadInitialFrontpage()
        } else {
            loadCategory(_selectedCategory.value)
        }
    }

    private fun loadCategory(category: DiscoveryCategory) {
        viewModelScope.launch {
            _isLoadingGrid.value = true
            _errorMessage.value = null
            movieRepository.loadCategory(category.query)
                .onFailure { error ->
                    _errorMessage.value = error.localizedMessage ?: error::class.simpleName ?: "Unable to load catalog"
                }
            _isLoadingGrid.value = false
        }
    }

    private suspend fun loadRecommendations(mood: MoodPreset, shuffleStep: Int) {
        _isLoadingRecommendations.value = true

        if (mood.id != "for_you") {
            _recommendationHeading.value = "${mood.label} Picks"
            _recommendationSubheading.value = mood.subtitle
            val list = movieRepository.fetchRail(mood.query).getOrDefault(emptyList())
            _recommendedMovies.value = if (shuffleStep > 0 && list.size > 3) {
                list.shuffled().take(12)
            } else {
                list.take(12)
            }
            _isLoadingRecommendations.value = false
            return
        }

        val currentHistory = history.value.ifEmpty {
            runCatching { libraryRepository.observeHistory().first() }.getOrDefault(emptyList())
        }
        val currentWatchlist = watchlist.value.ifEmpty {
            runCatching { libraryRepository.observeWatchlist().first() }.getOrDefault(emptyList())
        }

        val seeds = buildPersonalizedSeeds(currentHistory, currentWatchlist)
        val startIndex = shuffleStep % seeds.size
        val watchedIds = currentHistory.mapTo(HashSet()) { it.movieId }

        var chosenSeed = seeds[startIndex]
        var resolvedMovies: List<Movie> = emptyList()

        for (offset in seeds.indices) {
            val candidate = seeds[(startIndex + offset) % seeds.size]
            val fetched = movieRepository.fetchRail(candidate.query).getOrDefault(emptyList())
            if (fetched.isNotEmpty()) {
                chosenSeed = candidate
                val fresh = fetched.filterNot { it.id in watchedIds }
                resolvedMovies = (if (fresh.size >= 4) fresh else fetched).take(12)
                break
            }
        }

        _recommendationHeading.value = chosenSeed.heading
        _recommendationSubheading.value = chosenSeed.subheading
        _recommendedMovies.value = resolvedMovies
        _isLoadingRecommendations.value = false
    }

    private fun buildPersonalizedSeeds(
        historyItems: List<WatchHistoryItem>,
        watchlistItems: List<WatchlistItem>
    ): List<RecommendationSeed> {
        val seeds = mutableListOf<RecommendationSeed>()
        val seenQueries = HashSet<String>()

        fun addSeed(query: String, heading: String, subheading: String) {
            val cleaned = query.trim()
            if (cleaned.length < 2) return
            if (seenQueries.add(cleaned.lowercase())) {
                seeds.add(RecommendationSeed(cleaned, heading, subheading))
            }
        }

        // 1. Live Watch History taste signal
        historyItems.take(3).forEach { entry ->
            val keyword = extractSeedKeyword(entry.title)
            if (keyword.isNotEmpty()) {
                addSeed(
                    query = keyword,
                    heading = "Because You Watched",
                    subheading = "Inspired by ${entry.title}"
                )
            }
        }

        // 2. Live Watchlist taste signal
        watchlistItems.take(3).forEach { entry ->
            val keyword = extractSeedKeyword(entry.title)
            if (keyword.isNotEmpty()) {
                addSeed(
                    query = keyword,
                    heading = "Inspired by Your List",
                    subheading = "More like ${entry.title}"
                )
            }
        }

        // 3. Recent searches & tapped titles from UserTasteStore
        userTasteStore.getRecentSearches().take(3).forEach { searchQuery ->
            addSeed(
                query = searchQuery,
                heading = "Recommended For You",
                subheading = "Based on your search for \"$searchQuery\""
            )
        }

        userTasteStore.getRecentTitles().take(2).forEach { title ->
            val keyword = extractSeedKeyword(title)
            if (keyword.isNotEmpty()) {
                addSeed(
                    query = keyword,
                    heading = "Picked For Your Taste",
                    subheading = "Similar to $title"
                )
            }
        }

        // 4. Time-of-day atmospheric recommendation seed
        val phase = DayPhase.current()
        addSeed(
            query = phase.defaultRecommendationQuery,
            heading = "Picked for ${phase.badgeTitle}",
            subheading = phase.recommendationSubtitle
        )

        // 5. Diverse live fallback discovery seeds so Shuffle always delivers fresh rails
        addSeed("Inception", "Mind-Bending Essentials", "Critically acclaimed cerebral cinema")
        addSeed("Spider-Man", "Crowd Favorites", "High-energy adventures people love")
        addSeed("Attack on Titan", "Top-Rated Anime", "Gripping worlds & iconic moments")
        addSeed("Matrix", "Modern Classics", "Timeless stories worth revisiting")

        return seeds
    }

    private fun extractSeedKeyword(rawTitle: String): String {
        val cleaned = rawTitle
            .replace(Regex("\\(\\d{4}\\)"), "")
            .replace(Regex("[^A-Za-z0-9\\s'-]"), " ")
            .trim()
        if (cleaned.isEmpty() || cleaned.startsWith("Title #", ignoreCase = true)) return ""
        val stopWords = setOf("the", "a", "an", "of", "in", "on", "to", "and", "part", "season", "episode")
        val words = cleaned.split(Regex("\\s+")).filter { it.length >= 2 }
        val meaningful = words.filterNot { it.lowercase() in stopWords }
        return when {
            meaningful.size >= 2 -> "${meaningful[0]} ${meaningful[1]}"
            meaningful.size == 1 -> meaningful[0]
            words.isNotEmpty() -> words.take(2).joinToString(" ")
            else -> ""
        }
    }
}
