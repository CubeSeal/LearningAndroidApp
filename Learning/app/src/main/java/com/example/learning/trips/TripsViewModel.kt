package com.example.learning.trips

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.learning.departures.StopTimesRecord
import com.example.learning.navigation.LatchedNavigationEvents
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/** Where the departure list should scroll to, computed by the ViewModel; the composable just applies
 *  it to its [androidx.compose.foundation.lazy.LazyListState]. */
data class ScrollTarget(val index: Int, val offset: Int)

/** The Trips screen's static header text, derived in the ViewModel so the composable stays a dumb
 *  renderer. Null until the trip loads. */
data class TripHeader(val routeShortName: String, val routeLongName: String)

sealed interface TripsNavEvent {
    data object PopBack : TripsNavEvent
}

class TripsViewModel(
    val tripId: String,
    val stopId: String,
    val date: LocalDate,
    private val store: TripsStore,
) : ViewModel() {
    // Null until the trip loads, so a trip with no stops reads as empty rather than still loading.
    // The query leaves rows unordered and includes stations the train runs straight through (no
    // pickup, no drop-off), so keep only the stops it calls at and put them in sequence order.
    val stopTimesRecord: StateFlow<List<StopTimesRecord>?> = flow {
        val result = store.getByTrip(tripId, date)
            .filter { it.pickupAllowed || it.dropOffAllowed }
            .sortedBy { it.sequence }
        emit(result)
        Log.d("VM", result.toString())
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val today: StateFlow<LocalDate> = store.today

    // The static header (route names), taken off the trip's first stop. Null until the trip loads.
    val tripHeader: StateFlow<TripHeader?> = stopTimesRecord
        .map { list -> list?.firstOrNull()?.let { TripHeader(it.routeShortName.orEmpty(), it.routeLongName) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // The focused stop's position in the trip: the row that's highlighted and scrolled to. Null until
    // the trip loads / when the focused stop isn't in this trip.
    val focusedIndex: StateFlow<Int?> = stopTimesRecord
        .map { list -> list.orEmpty().indexOfFirst { it.stopId == stopId }.takeIf { it >= 0 } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // Where to scroll so the focused stop's row is in view (nudged down 24px so it isn't flush at the
    // top). The route header is a static element outside the list, so the row's list index is just
    // its position in the trip.
    val scrollTarget: StateFlow<ScrollTarget?> = focusedIndex
        .map { index -> index?.let { ScrollTarget(it, -24) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val navigation = LatchedNavigationEvents<TripsNavEvent>()
    val navEvents: Flow<TripsNavEvent> = navigation.events
    fun onScreenResumed() = navigation.onScreenResumed()

    fun onBackClicked() = navigation.navigate(TripsNavEvent.PopBack)
    // Focus the *globbed* stop (the station) tapped in the trip, then return to Home.
    fun onStopClicked(globbedStopId: String) = navigation.navigateAfter(viewModelScope) {
        store.updateFocusedBusStopByStopId(globbedStopId)
        TripsNavEvent.PopBack
    }
}
