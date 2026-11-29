package com.example.learning.trips

import com.example.learning.departures.StopTimesRecord
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

/**
 * What the trip screen reads and changes. Declared here, implemented above: a trip's stops come from
 * the static database, and focusing a stop writes the settings.
 */
interface TripsStore {
    // The day times are labelled against ("Tomorrow 1:30 AM").
    val today: StateFlow<LocalDate>

    /** The timetable stop-time rows for [tripId] on its service day [date] (unordered, unfiltered). */
    suspend fun getByTrip(tripId: String, date: LocalDate): List<StopTimesRecord>

    /** Focus the stop with [stopId], as a manual pick. */
    suspend fun updateFocusedBusStopByStopId(stopId: String)
}
