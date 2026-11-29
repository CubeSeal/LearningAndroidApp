package com.example.learning.filters

import com.example.learning.departures.ScheduledStopTime
import com.example.learning.departures.TransitMode
import com.example.learning.platform.LatLon
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration

/**
 * [TransitFilterOptions] is [Comparable], so `sorted()` is the single ordering rule behind both the
 * Home filter row and the FilterPage's chips. Asserted here at its own API.
 */
class TransitFilterOptionsTest {
    private fun scheduled(
        tripId: String,
        routeShortName: String? = "370",
        tripHeadsign: String? = "Coogee",
        stopName: String = "Stand A",
        routeType: TransitMode = TransitMode.BUS,
    ) = ScheduledStopTime(
        tripId = tripId,
        departureOffset = Duration.ofHours(9),
        arrivalOffset = Duration.ofHours(9),
        sequence = 1,
        routeId = "R-$routeShortName",
        serviceId = "svc",
        tripHeadsign = tripHeadsign,
        routeShortName = routeShortName,
        routeLongName = "Route $routeShortName",
        routeType = routeType,
        globbedStopId = "G1",
        globbedStopName = "Central",
        stopId = "S-$stopName",
        stopName = stopName,
        stopLoc = LatLon(-33.8688, 151.2093),
        wheelchairBoarding = false,
    )

    @Test
    fun `sorts by type tier, then train before bus, then label`() {
        val busRoute370 = TransitFilterOptions.RouteShortName("370", TransitMode.BUS)
        val trainLineT1 = TransitFilterOptions.RouteShortName("T1", TransitMode.TRAIN)
        val busStand = TransitFilterOptions.StopStand("Stand A", TransitMode.BUS)
        val trainPlatform = TransitFilterOptions.StopStand("Platform 1", TransitMode.TRAIN)
        val busMode = TransitFilterOptions.TransportMode(TransitMode.BUS)
        val trainMode = TransitFilterOptions.TransportMode(TransitMode.TRAIN)
        val headsign = TransitFilterOptions.TripHeadsign("Central")

        assertEquals(
            // mode -> stand/platform -> route/line -> destination, trains ahead of buses in each tier
            listOf(trainMode, busMode, trainPlatform, busStand, trainLineT1, busRoute370, headsign),
            listOf(headsign, busRoute370, busStand, trainMode, busMode, trainLineT1, trainPlatform).sorted(),
        )
    }

    @Test
    fun `sorts labels numerically, with non-numeric labels after the numbers`() {
        val routes = listOf("370", "L90", "9", "100")
            .map { TransitFilterOptions.RouteShortName(it, TransitMode.BUS) }

        assertEquals(
            listOf("9", "100", "370", "L90"),
            routes.sorted().map { it.filterLabel },
        )
    }

    @Test
    fun `indexes each departure under every filter option that applies to it`() {
        val bus370 = scheduled("t1", routeShortName = "370", tripHeadsign = "Coogee", stopName = "Stand A", routeType = TransitMode.BUS)
        val trainT1 = scheduled("t2", routeShortName = "T1", tripHeadsign = "City", stopName = "Platform 1", routeType = TransitMode.TRAIN)

        val index = listOf(bus370, trainT1).indexByFilter()

        assertEquals(
            mapOf(
                TransitFilterOptions.RouteShortName("370", TransitMode.BUS) to listOf(bus370),
                TransitFilterOptions.TripHeadsign("Coogee") to listOf(bus370),
                TransitFilterOptions.StopStand("Stand A", TransitMode.BUS) to listOf(bus370),
                TransitFilterOptions.TransportMode(TransitMode.BUS) to listOf(bus370),
                TransitFilterOptions.RouteShortName("T1", TransitMode.TRAIN) to listOf(trainT1),
                TransitFilterOptions.TripHeadsign("City") to listOf(trainT1),
                TransitFilterOptions.StopStand("Platform 1", TransitMode.TRAIN) to listOf(trainT1),
                TransitFilterOptions.TransportMode(TransitMode.TRAIN) to listOf(trainT1),
            ),
            index,
        )
    }

    @Test
    fun `drops options carried by every departure and keeps ones that distinguish trips`() {
        val trips = listOf(
            scheduled("t1", routeShortName = "370", tripHeadsign = "Coogee", stopName = "Stand A", routeType = TransitMode.BUS),
            scheduled("t2", routeShortName = "372", tripHeadsign = "City", stopName = "Stand A", routeType = TransitMode.BUS),
        )

        val offered = trips.indexByFilter().distinguishingFilters(trips.size)

        // All trips are BUS from Stand A, so mode and stand filter nothing and are dropped.
        assertEquals(
            setOf(
                TransitFilterOptions.RouteShortName("370", TransitMode.BUS),
                TransitFilterOptions.RouteShortName("372", TransitMode.BUS),
                TransitFilterOptions.TripHeadsign("Coogee"),
                TransitFilterOptions.TripHeadsign("City"),
            ),
            offered,
        )
    }
}
