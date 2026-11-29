package com.example.learning.stops

import kotlinx.coroutines.flow.StateFlow

/**
 * What the stop picker reads and changes. Declared here, implemented above: finding stops reads the
 * static database, and focusing one writes the settings, both slices above this one.
 */
interface PickStopStore {
    val closestBusStops: StateFlow<List<GlobbedStopRecord>>

    suspend fun searchStops(globbedStopName: String): List<GlobbedStopRecord>

    /** A manual stop pick, which turns off following the user's location. */
    suspend fun updateFocusedBusStop(globbedBusStopRecord: GlobbedStopRecord)
}
