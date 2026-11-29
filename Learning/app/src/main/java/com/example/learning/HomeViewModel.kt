package com.example.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.learning.departures.departuresFrom
import com.example.learning.filters.FilterSelection
import com.example.learning.filters.TransitFilterOptions
import com.example.learning.home.HomeStore
import com.example.learning.navigation.LatchedNavigationEvents
import com.example.learning.realtime.StopTimesRecordWithRealtime
import com.example.learning.realtime.effectiveDepartureTime
import com.example.learning.realtime.mergeRealtime
import com.example.learning.stops.GlobbedStopRecord
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate

/** One-shot navigation intents emitted by [HomeViewModel]. The composable collects these and drives
 *  the NavController, so the *decision* to navigate lives (and is tested) in the ViewModel. */
sealed interface HomeNavEvent {
    data object OpenPickStop : HomeNavEvent
    data object OpenFilters : HomeNavEvent
    data class OpenTrip(val tripId: String, val stopId: String, val date: String) : HomeNavEvent
}

/** What the button pinned left of the filter row does. */
enum class FilterRowButton {
    /** Nothing selected: open the full FilterPage. */
    OpenFilters,
    /** Something selected: clear it, which brings OpenFilters back. */
    ResetFilters,
}

/** How a departure's time reads on its card. */
enum class DepartureTimeDisplay {
    /** No realtime yet: the timetabled time is all there is. */
    TimetableOnly,
    /** Realtime agrees with the timetable to the displayed minute: just the predicted time. */
    OnTime,
    /** Realtime moved it by at least a displayed minute: the prediction, with the timetabled time it replaces. */
    Moved,
    /** Realtime cancelled the trip: the timetabled time, marked as not running. */
    Cancelled,
    /** The trip runs, but realtime says it won't stop here: the timetabled time, marked as skipped. */
    Skipped,
}

val StopTimesRecordWithRealtime.timeDisplay: DepartureTimeDisplay
    get() {
        val delay = realtimeStopTimesRecord?.stopTimeDelay
        return when {
            cancelled -> DepartureTimeDisplay.Cancelled
            realtimeStopTimesRecord?.skipped == true -> DepartureTimeDisplay.Skipped
            realtimeStopTimesRecord == null -> DepartureTimeDisplay.TimetableOnly
            delay != null && delay.toMinutes() != 0L -> DepartureTimeDisplay.Moved
            else -> DepartureTimeDisplay.OnTime
        }
    }

class HomeViewModel(
    private val store: HomeStore,
    private val filterSelection: FilterSelection,
) : ViewModel() {
    val focusedBusStop = store.focusedBusStop

    val availableFiltersForBusStop = store.filtersForBusStop
    // If empty then we don't filter anything, but if not empty we only include what in the set.
    val selectedFiltersForBusStop = filterSelection.selected

    // The Home row shows a base slice of the available filters, plus any "pinned" extras promoted
    // from the FilterPage so they remain visible (and quickly re-toggleable) even after deselection.
    val rowFilters: StateFlow<List<TransitFilterOptions>> =
        combine(availableFiltersForBusStop, filterSelection.pinned) { available, pinned ->
            // Sort before capping, so the row keeps the highest-priority tiers rather than whichever
            // filters happened to be discovered first. Pinned extras are folded in and re-sorted so
            // they slot into place.
            (available.sorted().take(ROW_FILTER_CAP) + pinned.filter { it in available })
                .distinct()
                .sorted()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val hasMoreFilters: StateFlow<Boolean> = availableFiltersForBusStop
        .map { it.size > ROW_FILTER_CAP }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    // Null when there's no filter row to pin it to.
    val filterRowButton: StateFlow<FilterRowButton?> =
        combine(rowFilters, selectedFiltersForBusStop) { row, selected ->
            when {
                row.isEmpty() -> null
                selected.isEmpty() -> FilterRowButton.OpenFilters
                else -> FilterRowButton.ResetFilters
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // How many departures the list shows; grows a page at a time as the user scrolls (onScrolledTo).
    private val pageSize = MutableStateFlow(PAGE_SIZE)

    // The timetable rows the list is stitched from. No filter selected: the whole stop. With filters
    // selected: only the matching rows, pulled from the inverted index (a row can match more than one
    // selected filter, so dedup) — so a rare route's departures days out cost no more than the next few.
    private val candidateRows = combine(
        store.schedule,
        store.filterIndex,
        selectedFiltersForBusStop,
    ) { schedule, filterIndex, selectedFilters ->
        val rows =
            if (selectedFilters.isEmpty()) schedule?.stopTimes
            else selectedFilters.flatMap { filterIndex[it].orEmpty() }.distinct()
        rows?.let { schedule?.copy(stopTimes = it) }
    }

    // Distinct from an empty list: a loaded stop can have no departures left.
    val loadingDepartures: StateFlow<Boolean> = store.schedule
        .map { it == null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    // Eagerly, not WhileSubscribed: onScrolledTo reads the current page off .value.
    val associatedStopTimes = combine(
        candidateRows,
        store.currentMinute,
        store.realtime,
        pageSize,
    ) { schedule, currentMinute, realtime, pageSize ->
        if (schedule == null) return@combine emptyList()
        val pastBuffer = Duration.ofMinutes(2)
        // Stitch from further back than is shown, so a departure running late past its scheduled
        // time is still picked up by its realtime-adjusted time.
        schedule.stopTimes.departuresFrom(currentMinute - REALTIME_LOOKBACK, schedule.calendar)
            .mergeRealtime(realtime)
            .filter { it.effectiveDepartureTime > currentMinute - pastBuffer }
            .take(pageSize)
            .sortedBy { it.effectiveDepartureTime }
            .map { (it.effectiveDepartureTime >= currentMinute) to it }
            .toList()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())


    private val _isRefreshing = MutableStateFlow(true)
    val isRefreshing = _isRefreshing.asStateFlow()

    private val _locating = MutableStateFlow(false)
    val locating = _locating.asStateFlow()

    // One-shot effects. The list resets to the top when it becomes a different list (new stop or
    // filter selection), and saving a stop surfaces a snackbar — both emitted here so the composable
    // is a dumb collector.
    private val _scrollToTop = Channel<Unit>(Channel.CONFLATED)
    val scrollToTop: Flow<Unit> = _scrollToTop.receiveAsFlow()
    private val _snackbarMessages = Channel<String>(Channel.BUFFERED)
    val snackbarMessages: Flow<String> = _snackbarMessages.receiveAsFlow()

    private val navigation = LatchedNavigationEvents<HomeNavEvent>()
    val navEvents: Flow<HomeNavEvent> = navigation.events
    fun onScreenResumed() = navigation.onScreenResumed()
    private fun navigate(event: HomeNavEvent) = navigation.navigate(event)

    // Whether the focused stop keeps following the user's current location. Owned by the store
    // (survives independently of which screen is on the stack); this just re-exposes it.
    val followLocation: StateFlow<Boolean> = store.followLocation

    val today: StateFlow<LocalDate> = store.today

    init {
        load()
        // A new stop or filter selection starts over: one page, from the top. Loading more pages and
        // the minute tick only extend or trim the current list, so they leave the scroll alone.
        combine(focusedBusStop.filterNotNull(), selectedFiltersForBusStop) { stop, filters ->
            stop.globbedStopId to filters
        }
            .distinctUntilChanged()
            .onEach {
                pageSize.value = PAGE_SIZE
                _scrollToTop.trySend(Unit)
            }
            .launchIn(viewModelScope)
    }

    // Turning follow-location ON re-fetches a fresh fix (see the store's setFollowLocation), so the
    // location button loads while that's in flight: following is a choice of stop, not a refresh of
    // the list. Turning it off is instant (no location fetch).
    fun toggleFollowLocation() = viewModelScope.launch {
        val enabling = !store.followLocation.value
        if (!enabling) {
            store.setFollowLocation(false)
            return@launch
        }
        _locating.update { true }
        try {
            store.setFollowLocation(true)
        } finally {
            _locating.update { false }
        }
    }

    // Neither a pull-to-refresh nor a new Home clears the selected filters: they live in
    // FilterSelection, which outlives this ViewModel, and a saved-stop combo commits them *before*
    // navigating to a freshly-created Home (resetTo pops the start destination inclusively, so that
    // Home really is a new instance).
    fun refresh() {
        load()
    }

    private fun load() = viewModelScope.launch {
        _isRefreshing.update { true }
        try {
            store.refresh()
        } finally {
            _isRefreshing.update { false }
        }
    }

    // Save the stop along with whatever filters are currently active (an empty set saves it "naked").
    fun addSavedStop(globbedBusStopRecord: GlobbedStopRecord) = viewModelScope.launch {
        val filters = selectedFiltersForBusStop.value
        store.saveStop(globbedBusStopRecord, filters)
        val suffix = if (filters.isEmpty()) "" else " with filters"
        _snackbarMessages.trySend("Saved ${globbedBusStopRecord.globbedStopName}$suffix")
    }

    fun toggleFilterForBusStops(busStopFilterOptions: TransitFilterOptions) =
        filterSelection.toggle(busStopFilterOptions)

    // Reset filtering back to "show everything": clear the active selection and any pinned extras so
    // the row falls back to its base slice.
    fun clearFilters() = filterSelection.clear()

    fun onFilterRowButtonClicked() = when (filterRowButton.value) {
        FilterRowButton.OpenFilters -> onOpenFilters()
        FilterRowButton.ResetFilters -> clearFilters()
        null -> Unit
    }

    // --- Navigation actions (called by the composable) ---
    fun onEditStopClicked() = navigate(HomeNavEvent.OpenPickStop)
    fun onOpenFilters() = navigate(HomeNavEvent.OpenFilters)
    fun onDepartureClicked(record: StopTimesRecordWithRealtime) {
        val r = record.stopTimesRecord
        navigate(HomeNavEvent.OpenTrip(r.tripId, r.stopId, r.serviceDate.toString()))
    }

    // Forwarded from the list's scroll position. Only a full page grows: a shorter list has already
    // run out of timetable.
    fun onScrolledTo(lastVisibleIndex: Int) {
        val shown = associatedStopTimes.value.size
        if (shown == pageSize.value && lastVisibleIndex >= shown - PAGE_PREFETCH) pageSize.update { it + PAGE_SIZE }
    }

    companion object {
        const val ROW_FILTER_CAP = 10
        const val PAGE_SIZE = 50
        private const val PAGE_PREFETCH = 10
        private val REALTIME_LOOKBACK: Duration = Duration.ofHours(1)
    }
}
