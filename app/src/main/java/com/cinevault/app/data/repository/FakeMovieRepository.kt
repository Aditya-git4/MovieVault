package com.cinevault.app.data.repository

import com.cinevault.app.domain.model.Movie
import com.cinevault.app.domain.model.StreamInfo
import com.cinevault.app.domain.repository.MovieRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeMovieRepository @Inject constructor() : MovieRepository {

    private val cachedSearchMovies = ConcurrentHashMap<String, Movie>()

    private val movies = listOf(
        Movie(
            id = "1",
            title = "Big Buck Bunny",
            year = 2008,
            posterUrl = "https://picsum.photos/seed/movie1/400/600",
            overview = "A giant rabbit with a heart bigger than himself takes on three bullying rodents in a sunny forest.",
            genre = "Animation • Comedy",
            durationMinutes = 10,
            rating = 8.4
        ),
        Movie(
            id = "2",
            title = "Neon Horizon",
            year = 2024,
            posterUrl = "https://picsum.photos/seed/movie2/400/600",
            overview = "In a rain-soaked cyberpunk metropolis, a rogue archivist uncovers a lost broadcast that could rewrite history.",
            genre = "Sci-Fi • Thriller",
            durationMinutes = 128,
            rating = 8.1
        ),
        Movie(
            id = "3",
            title = "The Last Lighthouse",
            year = 2023,
            posterUrl = "https://picsum.photos/seed/movie3/400/600",
            overview = "Two keepers stranded on a remote Atlantic rock confront isolation and an approaching winter storm.",
            genre = "Drama • Mystery",
            durationMinutes = 114,
            rating = 7.8
        ),
        Movie(
            id = "4",
            title = "Midnight Expressline",
            year = 2022,
            posterUrl = "https://picsum.photos/seed/movie4/400/600",
            overview = "A sleeper train crossing the Alps becomes the stage for an intricate heist with no stops until dawn.",
            genre = "Action • Crime",
            durationMinutes = 136,
            rating = 7.9
        ),
        Movie(
            id = "5",
            title = "Paper Satellites",
            year = 2021,
            posterUrl = "https://picsum.photos/seed/movie5/400/600",
            overview = "Teenage amateur radio enthusiasts accidentally intercept a signal from an abandoned orbital station.",
            genre = "Adventure • Sci-Fi",
            durationMinutes = 105,
            rating = 8.2
        ),
        Movie(
            id = "6",
            title = "Crimson Canyon",
            year = 2020,
            posterUrl = "https://picsum.photos/seed/movie6/400/600",
            overview = "A seasoned tracker guides a geological survey team deep into uncharted desert canyons.",
            genre = "Western • Drama",
            durationMinutes = 122,
            rating = 7.5
        ),
        Movie(
            id = "7",
            title = "Echoes of Glass",
            year = 2024,
            posterUrl = "https://picsum.photos/seed/movie7/400/600",
            overview = "A concert violinist recovering from hearing loss discovers a new way to compose through resonance.",
            genre = "Music • Drama",
            durationMinutes = 110,
            rating = 8.6
        ),
        Movie(
            id = "8",
            title = "Frostbite Protocol",
            year = 2023,
            posterUrl = "https://picsum.photos/seed/movie8/400/600",
            overview = "When communications fail at an Arctic research outpost, the crew races to restore power before polar night.",
            genre = "Thriller • Survival",
            durationMinutes = 118,
            rating = 7.7
        )
    )

    override fun getMovies(): Flow<List<Movie>> = flowOf(movies)

    override fun searchMovies(query: String): Flow<List<Movie>> =
        getMovies().map { list ->
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                list
            } else {
                list.filter { movie ->
                    movie.title.contains(trimmed, ignoreCase = true) ||
                        movie.genre.contains(trimmed, ignoreCase = true) ||
                        movie.year.toString().contains(trimmed)
                }
            }
        }

    override fun cacheMovies(movies: List<Movie>) {
        movies.forEach { movie ->
            cachedSearchMovies[movie.id] = movie
        }
    }

    override suspend fun getMovieById(id: String): Movie? =
        cachedSearchMovies[id] ?: movies.find { it.id == id }

    override suspend fun getStreamInfo(movieId: String): StreamInfo = StreamInfo(
        streamUrl = DEFAULT_TEST_STREAM_URL,
        streamType = "mp4",
        cookies = "",
        headers = emptyMap()
    )

    companion object {
        const val DEFAULT_TEST_STREAM_URL =
            "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
    }
}
