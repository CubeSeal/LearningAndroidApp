package com.example.learning

import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.toRoute
import com.example.learning.filters.FilterViewModel
import com.example.learning.home.HomeViewModel
import com.example.learning.savedstops.SavedStopsViewModel
import com.example.learning.stops.PickStopViewModel
import com.example.learning.trips.TripsViewModel
import java.time.LocalDate

object AppViewModelProvider {
    val Factory = viewModelFactory {

        initializer {
            val app = (this[APPLICATION_KEY] as LearningApplication)
            homeViewModel(app.repos.transitInfo)
        }
        initializer {
            val app = (this[APPLICATION_KEY] as LearningApplication)
            val args: Trips = createSavedStateHandle().toRoute()
            TripsViewModel(args.tripId, args.stopId, LocalDate.parse(args.date), app.repos.transitInfo)
        }
        initializer {
            val app = (this[APPLICATION_KEY] as LearningApplication)
            filterViewModel(app.repos.transitInfo)
        }
        initializer {
            val app = (this[APPLICATION_KEY] as LearningApplication)
            PickStopViewModel(app.repos.transitInfo)
        }
        initializer {
            val app = (this[APPLICATION_KEY] as LearningApplication)
            SavedStopsViewModel(app.repos.transitInfo)
        }
    }
}

// The one place a FilterViewModel is built over the app's state, so the factory and the tests wire it
// the same way.
fun filterViewModel(transitInfo: TransitInfo) =
    FilterViewModel(transitInfo.filterSelection, transitInfo.filtersForBusStop)

fun homeViewModel(transitInfo: TransitInfo) = HomeViewModel(transitInfo, transitInfo.filterSelection)
