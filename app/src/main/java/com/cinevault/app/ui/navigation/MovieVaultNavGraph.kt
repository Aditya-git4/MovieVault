package com.cinevault.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
    val transitionSpec = tween<androidx.compose.ui.unit.IntOffset>(
        durationMillis = 320,
        easing = FastOutSlowInEasing
    )
    val fadeSpec = tween<Float>(durationMillis = 260, easing = FastOutSlowInEasing)

    NavHost(
        navController = navController,
        startDestination = Routes.HOME,
        enterTransition = {
            slideInHorizontally(animationSpec = transitionSpec) { it / 4 } + fadeIn(fadeSpec)
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = transitionSpec) { -it / 8 } + fadeOut(fadeSpec)
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = transitionSpec) { -it / 8 } + fadeIn(fadeSpec)
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = transitionSpec) { it / 4 } + fadeOut(fadeSpec)
        }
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
            arguments = listOf(navArgument("movieId") { type = NavType.StringType }),
            enterTransition = { scaleIn(initialScale = 0.94f, animationSpec = fadeSpec) + fadeIn(fadeSpec) },
            exitTransition = { scaleOut(targetScale = 0.94f, animationSpec = fadeSpec) + fadeOut(fadeSpec) },
            popEnterTransition = { fadeIn(fadeSpec) },
            popExitTransition = { scaleOut(targetScale = 0.94f, animationSpec = fadeSpec) + fadeOut(fadeSpec) }
        ) {
            PlayerScreen(
                onExitFullscreen = { navController.popBackStack() }
            )
        }
    }
}
