package com.example.learning.home

import com.example.learning.departures.ScheduledStopTime
import com.example.learning.departures.StopSchedule
import com.example.learning.filters.TransitFilterOptions
import com.example.learning.realtime.RealtimeTripInfo
import com.example.learning.stops.GlobbedStopRecord
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * What Home reads and changes. Declared here, implemented above: the focused stop and its timetable
 * come from the static database and the settings, and following location drives the location seam.
 */
interface HomeStore {
    val currentMinute: StateFlow<LocalDateTime>
    // The day times are labelled against ("Tomorrow 1:30 AM").
    val today: StateFlow<LocalDate>

    val focusedBusStop: StateFlow<GlobbedStopRecord?>
    // Null while the focused stop's timetable loads.
    val schedule: StateFlow<StopSchedule?>
    val filtersForBusStop: StateFlow<Set<TransitFilterOptions>>
    // Each filter option's matching timetable rows, so a selection stitches only its own.
    val filterIndex: StateFlow<Map<TransitFilterOptions, List<ScheduledStopTime>>>
    // The latest feed's trips by trip id.
    val realtime: StateFlow<Map<String, RealtimeTripInfo>>

    val followLocation: StateFlow<Boolean>
    suspend fun setFollowLocation(enabled: Boolean)

    /** Fresh static data, a fresh location fix and fresh realtime. */
    suspend fun refresh()

    /** Save [stop]; if [filters] is non-empty, also save it as a filter combo under that stop. */
    suspend fun saveStop(stop: GlobbedStopRecord, filters: Set<TransitFilterOptions>)
}
