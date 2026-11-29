package com.example.learning.trips

import app.cash.turbine.test
import com.example.learning.MainDispatcherRule
import com.example.learning.buildTransitInfo
import com.example.learning.departures.ScheduledStopTime
import com.example.learning.departures.StopTimesRecord
import com.example.learning.departures.TransitMode
import com.example.learning.gtfsdb.FakeStaticGtfsSource
import com.example.learning.platform.ClockSource
import com.example.learning.platform.FakeClockSource
import com.example.learning.platform.LatLon
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

class TripsViewModelTest {
    @get:Rule val rule = MainDispatcherRule()

    private val stopLoc = LatLon(-33.8688, 151.2093)
    private val date = LocalDate.of(2026, 7, 19)
    private val baseOffset = Duration.ofHours(9)
    private fun stop(id: String, seq: Int) = ScheduledStopTime(
        tripId = "T1",
        departureOffset = baseOffset.plusMinutes(seq * 5L),
        arrivalOffset = baseOffset,
        sequence = seq,
        routeId = "R1",
        serviceId = "svc",
        tripHeadsign = "City",
        routeShortName = "100",
        routeLongName = "Route 100",
        routeType = TransitMode.OTHER,
        globbedStopId = id,
        globbedStopName = "Stop $id",
        stopId = id,
        stopName = "Stop $id",
        stopLoc = stopLoc, wheelchairBoarding = false,
    )

    private val tripStops = listOf(stop("S1", 1), stop("S2", 2), stop("S3", 3))

    private fun TestScope.buildVm(focusedStopId: String = "S2"): TripsViewModel {
        val transitInfo = buildTransitInfo(gtfsStaticRepository = FakeStaticGtfsSource(scheduledStopTimes = tripStops))
        return TripsViewModel("T1", focusedStopId, date, transitInfo)
    }

    // The query that reads a trip doesn't order its rows, so the world here holds them out of order too.
    @Test
    fun `a trip lists its stops in the order it calls at them`() = runTest(rule.dispatcher) {
        val shuffled = listOf(stop("S3", 3), stop("S1", 1), stop("S2", 2))
        val vm = TripsViewModel("T1", "S1", date, buildTransitInfo(FakeStaticGtfsSource(scheduledStopTimes = shuffled)))

        assertEquals(listOf("S1", "S2", "S3"), vm.stopTimesRecord.value?.map { it.stopId })
    }

    // A station the train runs straight through isn't one of its stops; one it only sets down at is.
    @Test
    fun `a trip lists the stops it stops at, not the ones it passes through`() = runTest(rule.dispatcher) {
        val stops = listOf(
            stop("S1", 1),
            stop("S2", 2).copy(pickupAllowed = false, dropOffAllowed = false),
            stop("S3", 3).copy(pickupAllowed = false),
        )
        val vm = TripsViewModel("T1", "S1", date, buildTransitInfo(FakeStaticGtfsSource(scheduledStopTimes = stops)))

        assertEquals(listOf("S1", "S3"), vm.stopTimesRecord.value?.map { it.stopId })
    }

    // The static header's route text is derived in the ViewModel (not the composable) so it's
    // testable: it comes off the trip's first stop-time.
    @Test
    fun `a trip's header shows its route names`() = runTest(rule.dispatcher) {
        val vm = buildVm()
        assertEquals(TripHeader("100", "Route 100"), vm.tripHeader.value)
    }

    @Test
    fun `a trip with no stops has no header`() = runTest(rule.dispatcher) {
        val vm = TripsViewModel("T1", "S2", date, buildTransitInfo())
        assertNull(vm.tripHeader.value)
    }

    @Test
    fun `a trip with no stops finishes loading with an empty list`() = runTest(rule.dispatcher) {
        val vm = TripsViewModel("T1", "S2", date, buildTransitInfo())

        assertEquals(emptyList<StopTimesRecord>(), vm.stopTimesRecord.value)
    }

    @Test
    fun `today moves on when the clock passes midnight`() = runTest(rule.dispatcher) {
        val clock = FakeClockSource(LocalDateTime.of(2026, 7, 19, 23, 59))
        val vm = TripsViewModel("T1", "S2", date, buildTransitInfo(clock = clock))
        assertEquals(LocalDate.of(2026, 7, 19), vm.today.value)

        clock.advanceMinutes()
        assertEquals(LocalDate.of(2026, 7, 20), vm.today.value)
    }

    @Test
    fun `today starts from the clock before the first minute tick, not wall-clock time`() = runTest(rule.dispatcher) {
        val silentClock = object : ClockSource {
            override fun now() = LocalDateTime.of(2026, 7, 19, 9, 0)
            override val currentMinute = emptyFlow<LocalDateTime>()
        }
        val vm = TripsViewModel("T1", "S2", date, buildTransitInfo(clock = silentClock))

        assertEquals(LocalDate.of(2026, 7, 19), vm.today.value)
    }

    @Test
    fun `a trip opens scrolled to the stop you came from, highlighted`() = runTest(rule.dispatcher) {
        val vm = buildVm(focusedStopId = "S2")

        assertEquals(1, vm.focusedIndex.value)
        // Nudged 24px down from the top, so the row isn't flush against the header.
        assertEquals(ScrollTarget(1, -24), vm.scrollTarget.value)
    }

    @Test
    fun `a trip that doesn't call at the stop you came from opens at the top, with nothing highlighted`() =
        runTest(rule.dispatcher) {
            val vm = buildVm(focusedStopId = "S99")

            assertNull(vm.focusedIndex.value)
            assertNull(vm.scrollTarget.value)
        }

    @Test
    fun `the back button leaves the trip`() = runTest(rule.dispatcher) {
        val vm = buildVm()
        vm.navEvents.test {
            vm.onBackClicked()
            assertEquals(TripsNavEvent.PopBack, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `tapping a stop in a trip goes back to Home`() = runTest(rule.dispatcher) {
        val vm = buildVm()
        vm.navEvents.test {
            vm.onStopClicked("S1")
            assertEquals(TripsNavEvent.PopBack, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    // A single gesture that delivers two intents (fast double-tap, or a tap landing during the slide
    // transition) must pop the stack once, not twice.
    @Test
    fun `pressing back twice in quick succession leaves the trip once`() = runTest(rule.dispatcher) {
        val vm = buildVm()
        vm.navEvents.test {
            vm.onBackClicked()
            assertEquals(TripsNavEvent.PopBack, awaitItem())
            vm.onBackClicked()
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
