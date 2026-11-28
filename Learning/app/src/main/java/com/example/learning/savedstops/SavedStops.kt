package com.example.learning.savedstops

import kotlinx.serialization.Serializable
import androidx.compose.runtime.Immutable
import com.example.learning.filters.TransitFilterOptions
import com.example.learning.stops.GlobbedStopRecord

/**
 * A saved stop as persisted: the stop id plus the filter **combos** saved against it. Each combo is
 * a set of filters (stored as a `List` for stable serialization). An entry with no combos is a
 * "naked" saved stop. See [SettingsSource]. [SavedStop] is the hydrated, UI-facing projection.
 */
@Serializable
data class SavedStopEntry(val stopId: String, val combos: List<List<TransitFilterOptions>> = emptyList())

/** Hydrated saved stop for the UI: the resolved [GlobbedStopRecord] plus its saved filter combos. */
@Immutable
data class SavedStop(val stop: GlobbedStopRecord, val combos: List<Set<TransitFilterOptions>>)
