package com.example.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.learning.navigation.LatchedNavigationEvents
import com.example.learning.stops.GlobbedStopRecord
import com.example.learning.stops.PickStopStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface PickStopNavEvent {
    data object PopBack : PickStopNavEvent
}

class PickStopViewModel(
    private val store: PickStopStore,
) : ViewModel() {
    val closestBusStops = store.closestBusStops
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query
    val filteredBusStops: StateFlow<List<GlobbedStopRecord>> = _query
        .map { query -> if (query.isBlank()) emptyList() else store.searchStops(query) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _searchExpanded = MutableStateFlow(false)
    val searchExpanded: StateFlow<Boolean> = _searchExpanded.asStateFlow()

    private val navigation = LatchedNavigationEvents<PickStopNavEvent>()
    val navEvents: Flow<PickStopNavEvent> = navigation.events
    fun onScreenResumed() = navigation.onScreenResumed()

    fun onQueryChange(q: String) { _query.value = q }
    fun onSearchExpandedChange(expanded: Boolean) { _searchExpanded.value = expanded }

    // The keyboard's search key: take the top result for the current query, if there is one. Searches
    // afresh rather than reading filteredBusStops, which only runs while the screen collects it.
    fun onSearchSubmitted() {
        _searchExpanded.value = false
        val query = _query.value
        if (query.isBlank()) return
        viewModelScope.launch {
            store.searchStops(query).firstOrNull()?.let { onStopSelected(it) }
        }
    }

    fun onStopSelected(stop: GlobbedStopRecord) {
        _searchExpanded.value = false
        navigation.navigateAfter(viewModelScope) {
            store.updateFocusedBusStop(stop)
            PickStopNavEvent.PopBack
        }
    }

    fun onBackClicked() = navigation.navigate(PickStopNavEvent.PopBack)
}
