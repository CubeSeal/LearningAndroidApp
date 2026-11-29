package com.example.learning.savedstops

import com.example.learning.filters.TransitFilterOptions
import com.example.learning.stops.GlobbedStopRecord
import kotlinx.coroutines.flow.StateFlow

/**
 * What the saved-stops screen reads and changes. Declared here, implemented above: resolving a saved
 * stop needs the static database and storing one needs the settings, both slices above this one.
 */
interface SavedStopsStore {
    val savedStops: StateFlow<List<SavedStop>>

    /** Remove a single saved filter combo from a stop (the stop itself stays saved). */
    suspend fun removeSavedCombo(stopId: String, combo: Set<TransitFilterOptions>)

    /** Clear-all: remove the whole saved stop, combos included. */
    suspend fun removeSavedStop(globbedBusStopRecord: GlobbedStopRecord)

    /** Focus [stop] and apply the saved [combo] (empty = the naked stop, so clear). */
    suspend fun selectSavedStop(stop: GlobbedStopRecord, combo: Set<TransitFilterOptions>)
}
