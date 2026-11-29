package com.example.learning.filters

import kotlinx.serialization.Serializable
import com.example.learning.departures.ScheduledStopTime
import com.example.learning.departures.TransitMode
import kotlinx.serialization.SerialName

// Saved combos are stored by serial name, so each variant pins the name it was first saved under:
// the class can then move or be renamed without losing what users have saved (SavedStopsFormatTest).
@Serializable
sealed interface TransitFilterOptions: Comparable<TransitFilterOptions> {
    // Mandatory rank params
    val typeRank: Int
    val modeRank: Int
    val filterLabel: String

    override fun compareTo(other: TransitFilterOptions): Int =
        compareValuesBy(this, other,
            { it.typeRank },
            { it.modeRank },
            // Labels are compared numerically first so bus routes read as numbers ("9" before "370" before
            // "412"), with non-numeric labels ("L90") falling after them.
            { it.filterLabel.toIntOrNull() ?: Int.MAX_VALUE },
            { it.filterLabel })

    @Serializable
    @SerialName("com.example.learning.TransitFilterOptions.TransportMode")
    data class TransportMode(val mode: TransitMode): TransitFilterOptions {
        override val typeRank = 0
        override val modeRank = mode.rank
        override val filterLabel = this.mode.label
    }

    @Serializable
    @SerialName("com.example.learning.TransitFilterOptions.StopStand")
    data class StopStand(val stopStand: String, val mode: TransitMode): TransitFilterOptions {
        override val typeRank = 1
        override val modeRank = mode.rank
        override val filterLabel = shortStandName(this.stopStand)
        init { require(stopStand.isNotBlank()) }
    }

    @Serializable
    @SerialName("com.example.learning.TransitFilterOptions.RouteShortName")
    data class RouteShortName(val routeShortName: String, val mode: TransitMode): TransitFilterOptions {
        override val typeRank = 2
        override val modeRank = mode.rank
        override val filterLabel = this.routeShortName
        init { require(routeShortName.isNotBlank()) }
    }

    @Serializable
    @SerialName("com.example.learning.TransitFilterOptions.TripHeadsign")
    data class TripHeadsign(val tripHeadsign: String): TransitFilterOptions {
        override val typeRank = 3
        override val modeRank = 0
        override val filterLabel = this.tripHeadsign
        init { require(tripHeadsign.isNotBlank()) }
    }
}

/**
 * Short name for a platform/stand, without the place its globbed stop is already named after. GTFS
 * supplies the full form — "<Station> Platform 3" for platforms, "<Place>, <street>, Stand A" for
 * stands — so we strip the leading place (up to the first comma) or "<…> Station" (with a trailing
 * space or ", ") to leave "Platform 3" / "<street>, Stand A". Falls back to the full name if the
 * expected shape isn't found.
 */
fun shortStandName(fullName: String): String {
    val rest = if (fullName.count { it == ',' } >= 2) {
        fullName.substringAfter(',').trimStart()
    } else {
        val marker = " Station"
        val stationEnd = fullName.indexOf(marker)
        if (stationEnd < 0) return fullName
        fullName.substring(stationEnd + marker.length).removePrefix(",").trimStart()
    }
    return rest.ifBlank { fullName }
}

// Set of filters that apply to this departure.
val ScheduledStopTime.applicableFilters: Set<TransitFilterOptions>
    get() = setOfNotNull(
        routeShortName?.takeIf { it.isNotBlank() }?.let { TransitFilterOptions.RouteShortName(it, routeType) },
        tripHeadsign?.takeIf { it.isNotBlank() }?.let { TransitFilterOptions.TripHeadsign(it) },
        stopName.takeIf { it.isNotBlank() }?.let { TransitFilterOptions.StopStand(it, routeType) },
        TransitFilterOptions.TransportMode(routeType),
    )

fun List<ScheduledStopTime>.indexByFilter(): Map<TransitFilterOptions, List<ScheduledStopTime>> =
    buildMap<TransitFilterOptions, MutableList<ScheduledStopTime>> {
        for (row in this@indexByFilter)
            for (filter in row.applicableFilters)
                getOrPut(filter) { mutableListOf() }.add(row)
    }

// An option every departure carries filters nothing, so only options matching fewer than all
// departures are offered to the user.
fun Map<TransitFilterOptions, List<ScheduledStopTime>>.distinguishingFilters(totalTrips: Int): Set<TransitFilterOptions> =
    filterValues { it.size < totalTrips }.keys
