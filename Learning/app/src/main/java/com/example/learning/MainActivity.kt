package com.example.learning

// The main navigation components

// Helper for finding the start destination in the graph

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.learning.designsystem.LoadingScreen
import com.example.learning.designsystem.TfNSWTheme
import com.example.learning.designsystem.WonderHeader
import com.example.learning.filters.FilterNavEvent
import com.example.learning.filters.FilterScreen
import com.example.learning.home.HOMEScreen
import com.example.learning.home.HomeNavEvent
import com.example.learning.savedstops.SavedNavEvent
import com.example.learning.savedstops.SavedStopsScreen
import com.example.learning.stops.PickStopNavEvent
import com.example.learning.stops.PickStopScreen
import com.example.learning.trips.TripsNavEvent
import com.example.learning.trips.TripsScreen
import kotlinx.serialization.Serializable

@Serializable
data object Home

@Serializable
data class Trips(val tripId: String, val stopId: String, val date: String)

@Serializable
data object PickStop

@Serializable
data object Filter

@Serializable
data object Saved

fun NavController.resetTo(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            inclusive = true
            saveState = false
        }
        launchSingleTop = true
        restoreState = false
    }
}

class MainActivity : ComponentActivity() {
    // Without location the app still works: the user searches for a stop instead of following one.
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        (application as LearningApplication).repos.startup.start(locationGranted = permissions.values.any { it })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LearningApplication

        val locationPermissions = arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        val granted = locationPermissions.any {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
        if (granted) app.repos.startup.start(locationGranted = true)
        else requestPermissionLauncher.launch(locationPermissions)

        enableEdgeToEdge()
        setContent {
            TfNSWTheme {
                val loadError by app.repos.startup.loadError.collectAsStateWithLifecycle()
                if (loadError != null) {
                    LoadingScreen("Transit data unavailable.\n\nThe schedule database could not be loaded. Please reinstall the app or wait for an automatic data update.\n\nDetail: $loadError")
                    return@TfNSWTheme
                }

                val loaded by app.repos.startup.loaded.collectAsStateWithLifecycle()
                if (!loaded) {
                    LoadingScreen("Loading...")
                    return@TfNSWTheme
                }

                val navController = rememberNavController()
                val backStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = backStackEntry?.destination

                Scaffold(
                    topBar = {WonderHeader()},
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.Home, "Home") },
                                label = { Text("Home") },
                                selected = currentDestination?.hasRoute<Home>() == true,
                                onClick = { navController.resetTo(Home) },
                            )
                            NavigationBarItem(
                                icon = { Icon(Icons.Default.Bookmark, "Saved") },
                                label = { Text("Saved") },
                                selected = currentDestination?.hasRoute<Saved>() == true,
                                onClick = { navController.resetTo(Saved) },
                            )
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.background,
                            contentWindowInsets = WindowInsets.statusBars, // top only
                ) { padding ->
                    HomeNavHost(
                        navController = navController,
                        modifier = Modifier.padding(padding)
                    )
                }
            }
        }
    }
}


@Composable
fun HomeNavHost(
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    Log.d("INIT", "Home screen loaded.")
    val slideDuration = 300
    val blinkDuration = 150
    NavHost(
        navController = navController,
        startDestination = Home,
        modifier = modifier,
        enterTransition = { fadeIn(tween(blinkDuration)) },
//        exitTransition = { fadeOut(tween(blinkDuration)) },
//        popEnterTransition = { fadeIn(tween(blinkDuration)) },
//        popExitTransition = { fadeOut(tween(blinkDuration)) }
    ) {
        composable<Home>(
            exitTransition = { fadeOut(tween(slideDuration)) },
            popEnterTransition = { fadeIn(tween(slideDuration)) },
        ) {
            HOMEScreen(viewModel(factory = AppViewModelProvider.Factory)) { event ->
                when (event) {
                    HomeNavEvent.OpenPickStop -> navController.navigate(PickStop)
                    HomeNavEvent.OpenFilters -> navController.navigate(Filter)
                    is HomeNavEvent.OpenTrip -> navController.navigate(Trips(event.tripId, event.stopId, event.date))
                }
            }
        }

        composable<Saved>(
            enterTransition = { fadeIn(tween(blinkDuration)) },
            exitTransition = { fadeOut(tween(blinkDuration)) },
        ) {
            SavedStopsScreen(viewModel(factory = AppViewModelProvider.Factory)) { event ->
                when (event) {
                    SavedNavEvent.NavigateToHome -> navController.resetTo(Home)
                }
            }
        }

        composable<Trips>(
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Start,
                    tween(slideDuration)
                )
            },
            exitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.Start,
                    tween(slideDuration)
                )
            },
            popEnterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.End,
                    tween(slideDuration)
                )
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.End,
                    tween(slideDuration)
                )
            }
        ) {
            TripsScreen(viewModel(factory = AppViewModelProvider.Factory)) { event ->
                when (event) {
                    TripsNavEvent.PopBack -> navController.popBackStack()
                }
            }
        }

        composable<PickStop>(
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Start,
                    tween(slideDuration)
                )
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.End,
                    tween(slideDuration)
                )
            }
        ) {
            PickStopScreen(viewModel(factory = AppViewModelProvider.Factory)) { event ->
                when (event) {
                    PickStopNavEvent.PopBack -> navController.popBackStack()
                }
            }
        }

        composable<Filter>(
            enterTransition = {
                slideIntoContainer(
                    AnimatedContentTransitionScope.SlideDirection.Start,
                    tween(slideDuration)
                )
            },
            popExitTransition = {
                slideOutOfContainer(
                    AnimatedContentTransitionScope.SlideDirection.End,
                    tween(slideDuration)
                )
            }
        ) {
            FilterScreen(viewModel(factory = AppViewModelProvider.Factory)) { event ->
                when (event) {
                    FilterNavEvent.PopBack -> navController.popBackStack()
                }
            }
        }
    }

}


