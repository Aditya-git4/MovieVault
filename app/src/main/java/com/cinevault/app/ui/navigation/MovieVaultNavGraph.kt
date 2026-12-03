package com.cinevault.app.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.cinevault.app.ui.screens.detail.DetailScreen
import com.cinevault.app.ui.screens.home.HomeScreen
import com.cinevault.app.ui.screens.player.PlayerScreen
import com.cinevault.app.ui.screens.search.SearchScreen

object Routes {
    const val HOME = "home"
    const val SEARCH = "search"
    const val DETAIL = "detail/{movieId}"
    const val PLAYER = "player/{movieId}"

    fun detail(movieId: String) = "detail/${Uri.encode(movieId)}"
    fun player(movieId: String) = "player/${Uri.encode(movieId)}"
}

@Composable
fun MovieVaultNavGraph() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.HOME
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onMovieClick = { movieId ->
                    navController.navigate(Routes.detail(movieId))
                },
                onSearchClick = {
                    navController.navigate(Routes.SEARCH)
                }
            )
        }

        composable(Routes.SEARCH) {
            SearchScreen(
                onBackClick = { navController.popBackStack() },
                onMovieClick = { movieId ->
                    navController.navigate(Routes.detail(movieId))
                }
            )
        }

        composable(
            route = Routes.DETAIL,
            arguments = listOf(navArgument("movieId") { type = NavType.StringType })
        ) {
            DetailScreen(
                onBackClick = { navController.popBackStack() },
                onPlayClick = { movieId ->
                    navController.navigate(Routes.player(movieId))
                }
            )
        }

        composable(
            route = Routes.PLAYER,
            arguments = listOf(navArgument("movieId") { type = NavType.StringType })
        ) {
            PlayerScreen(
                onExitFullscreen = { navController.popBackStack() }
            )
        }
    }
}
