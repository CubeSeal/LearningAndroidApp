package com.example.learning.stops

import androidx.compose.runtime.Immutable
import com.example.learning.platform.LatLon

@Immutable
data class GlobbedStopRecord(
    val globbedStopId: String,
    val globbedStopName: String,
    val stopRecords: List<StopRecord>
)

@Immutable
data class StopRecord(
    val stopId: String,
    val stopName: String,
    val stopLoc: LatLon,
    val wheelchairBoarding: Boolean
)

/**
 * The globbed stops of the [physicalStops] physical stops nearest [location], nearest first. Counted in
 * physical stops, so where several platforms share a station fewer globbed stops come back. The real
 * repository and the fake both rank through this, so they can't drift apart.
 */
fun List<GlobbedStopRecord>.closestTo(location: LatLon, physicalStops: Int): List<GlobbedStopRecord> =
    flatMap { glob -> glob.stopRecords.map { stop -> stop to glob } }
        .sortedBy { (stop, _) -> location.squaredDistanceInLatitudeDegreesTo(stop.stopLoc) }
        .take(physicalStops)
        .groupBy({ (_, glob) -> glob.globbedStopId to glob.globbedStopName }, { (stop, _) -> stop })
        .map { (glob, stops) -> GlobbedStopRecord(glob.first, glob.second, stops) }
