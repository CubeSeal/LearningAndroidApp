package com.example.learning.home

import app.cash.turbine.test
import com.example.learning.MainDispatcherRule
import com.example.learning.buildTransitInfo
import com.example.learning.departures.ScheduledStopTime
import com.example.learning.departures.ServiceCalendar
import com.example.learning.departures.TransitMode
import com.example.learning.filters.TransitFilterOptions
import com.example.learning.gtfsdb.FakeStaticGtfsSource
import com.example.learning.homeViewModel
import com.example.learning.platform.FakeAppForegroundSource
import com.example.learning.platform.FakeClockSource
import com.example.learning.platform.FakeLocationSource
import com.example.learning.platform.LatLon
import com.example.learning.platform.LocationMode
import com.example.learning.realtime.FakeRealtimeSource
import com.example.learning.realtime.RealtimeStopUpdate
import com.example.learning.realtime.RealtimeTripInfo
import com.example.learning.realtime.RealtimeTripStatus
import com.example.learning.savedstops.SavedStopsViewModel
import com.example.learning.settings.FakeSettingsSource
import com.example.learning.stops.GlobbedStopRecord
import com.example.learning.stops.StopRecord
import com.example.learning.testNow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime

class HomeViewModelTest {
    @get:Rule val rule = MainDispatcherRule()

    private val stopLoc = LatLon(-33.8688, 151.2093)
    private val soon = testNow.plusHours(1)
    private val today = testNow.toLocalDate()
    // The schedule world: every departure below belongs to service "svc", which runs today.
    private val calendar = ServiceCalendar(mapOf(today to setOf("svc")))
    private val todayAndTomorrow = ServiceCalendar(mapOf(today to setOf("svc"), today.plusDays(1) to setOf("svc")))
    private val stopId = "G1"
    private val stop = GlobbedStopRecord(
        globbedStopId = stopId,
        globbedStopName = "Test Stop",
        stopRecords = listOf(StopRecord("S1", "Test Stop", stopLoc, false)),
    )

    private fun dep(
        route: String,
        headsign: String,
        at: LocalDateTime = soon
    ) =
        ScheduledStopTime(
            tripId = "trip-$route",
            departureOffset = Duration.between(today.atStartOfDay(), at),
            arrivalOffset = Duration.between(today.atStartOfDay(), at),
            sequence = 1,
            routeId = "route-$route",
            serviceId = "svc",
            tripHeadsign = headsign,
            routeShortName = route,
            routeLongName = "Route $route",
            routeType = TransitMode.BUS,
            globbedStopId = stopId,
            globbedStopName = "Test Stop",
            stopId = "S1",
            stopName = "Test Stop",
            stopLoc = stopLoc,
            wheelchairBoarding = false
        )

    private val standardDepartures = listOf(dep("100", "Downtown"), dep("200", "Uptown", soon.plusMinutes(10)))

    // Standard type to return injected dependencies to inspect.
    private data class TestDependencies(
        val vm: HomeViewModel,
        val gtfsStaticRepository: FakeStaticGtfsSource,
        val gtfsRealtimeRepository: FakeRealtimeSource,
        val locationRepository: FakeLocationSource,
        val settingsRepository: FakeSettingsSource,
        val clock: FakeClockSource,
        val appForeground: FakeAppForegroundSource,
    )

    private fun TestScope.buildVm(
        departures: List<ScheduledStopTime> = standardDepartures,
        stops: List<GlobbedStopRecord> = listOf(stop),
        location: LatLon = stopLoc,
        serviceCalendar: ServiceCalendar = calendar,
        realtime: List<RealtimeTripInfo> = emptyList(),
    ): TestDependencies {
        val gtfsStaticRepository =
            FakeStaticGtfsSource(globbedStops = stops, scheduledStopTimes = departures, calendar = serviceCalendar)
        val gtfsRealtimeRepository = FakeRealtimeSource(realtime)
        val locationRepo = FakeLocationSource(location)
        val settingsRepo = FakeSettingsSource()
        val clock = FakeClockSource(testNow)
        val appForeground = FakeAppForegroundSource()

        val transitInfo = buildTransitInfo(gtfsStaticRepository, gtfsRealtimeRepository, locationRepo, settingsRepo, clock, appForeground)

        return TestDependencies(
            homeViewModel(transitInfo),
            gtfsStaticRepository,
            gtfsRealtimeRepository,
            locationRepo,
            settingsRepo,
            clock,
            appForeground,
        )
    }

    private val filter100 = TransitFilterOptions.RouteShortName("100", TransitMode.BUS)

    @Test
    fun `route filter narrows departures then restores`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm()

        vm.associatedStopTimes.test {
            assertEquals(2, awaitItem().size)

            val filter100 = TransitFilterOptions.RouteShortName("100", TransitMode.BUS)
            vm.toggleFilterForBusStops(filter100)
            assertEquals(1, awaitItem().size)

            vm.toggleFilterForBusStops(filter100)
            assertEquals(2, awaitItem().size)

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the departure list scrolls to the top when departures load`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(listOf(dep("100", "Downtown")))
        vm.scrollToTop.test {
            awaitItem()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the edit-stop button opens the stop picker`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm()
        vm.navEvents.test {
            vm.onEditStopClicked()
            assertEquals(HomeNavEvent.OpenPickStop, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `asking for more filters opens the filter page`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm()
        vm.navEvents.test {
            vm.onOpenFilters()
            assertEquals(HomeNavEvent.OpenFilters, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    // --- The filter row's pinned button ---

    // One departure means every filter applies to every trip, so none distinguish anything.
    @Test
    fun `no filter button when there are no filters to offer`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = listOf(dep("100", "Downtown")))

        assertNull(vm.filterRowButton.value)
    }

    @Test
    fun `with nothing selected the filter button opens the filter page`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm()
        assertEquals(FilterRowButton.OpenFilters, vm.filterRowButton.value)

        vm.navEvents.test {
            vm.onFilterRowButtonClicked()
            assertEquals(HomeNavEvent.OpenFilters, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `with a filter selected the filter button resets the selection`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm()
        vm.toggleFilterForBusStops(filter100)
        assertEquals(FilterRowButton.ResetFilters, vm.filterRowButton.value)

        vm.onFilterRowButtonClicked()
        assertEquals(emptySet<TransitFilterOptions>(), vm.selectedFiltersForBusStop.value)
        assertEquals(FilterRowButton.OpenFilters, vm.filterRowButton.value)
    }

    @Test
    fun `tapping a departure opens its trip`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(listOf(dep("100", "Downtown")))
        vm.navEvents.test {
            val record = vm.associatedStopTimes.value.first().second
            vm.onDepartureClicked(record)
            val event = awaitItem() as HomeNavEvent.OpenTrip
            assertEquals("trip-100", event.tripId)
            assertEquals("S1", event.stopId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // A 25:30 departure leaves at 1:30am tomorrow but belongs to today's service: the trip must open
    // on today, or the Trips screen would place the whole trip a day late.
    @Test
    fun `tapping an after-midnight departure opens its trip on its service day`() = runTest(rule.dispatcher) {
        val afterMidnight = today.atStartOfDay().plusHours(25).plusMinutes(30)
        val (vm, _) = buildVm(listOf(dep("100", "Downtown", at = afterMidnight)))
        vm.navEvents.test {
            vm.onDepartureClicked(vm.onlyDeparture)
            assertEquals(today.toString(), (awaitItem() as HomeNavEvent.OpenTrip).date)
            cancelAndIgnoreRemainingEvents()
        }
    }

    // A single gesture that delivers two intents (fast double-tap, or a tap landing during the slide
    // transition) must push one destination; the latch re-arms once the screen is shown again.
    @Test
    fun `tapping a departure twice in quick succession opens it once, until Home is shown again`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(listOf(dep("100", "Downtown")))
        vm.navEvents.test {
            val record = vm.associatedStopTimes.value.first().second
            vm.onDepartureClicked(record)
            assertTrue(awaitItem() is HomeNavEvent.OpenTrip)   // first tap navigates
            vm.onDepartureClicked(record)                       // duplicate of the same gesture
            expectNoEvents()                                    // ...is dropped

            vm.onScreenResumed()                                // returned to Home
            vm.onDepartureClicked(record)
            assertTrue(awaitItem() is HomeNavEvent.OpenTrip)    // navigates again
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `saving a stop confirms it by name`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm()
        vm.snackbarMessages.test {
            vm.addSavedStop(stop)
            val msg = awaitItem()
            assertTrue(msg.contains("Test Stop"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `saving a stop with filters on saves them as a combo`() = runTest(rule.dispatcher) {
        val testDepartures = listOf(dep("100", "Downtown"))
        val (vm, _, _, _, fakeSettingsSource) = buildVm(testDepartures)

        vm.toggleFilterForBusStops(filter100)
        vm.addSavedStop(stop)

        fakeSettingsSource.savedStops.test {
            val saved = awaitItem().single()
            assertEquals("G1", saved.stopId)
            assertEquals(listOf(listOf<TransitFilterOptions>(filter100)), saved.combos)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `saving a stop with no filters on saves just the stop`() = runTest(rule.dispatcher) {
        val (vm, _, _, _, fakeSettingsSource) = buildVm()

        vm.addSavedStop(stop)

        fakeSettingsSource.savedStops.test {
            val saved = awaitItem().single()
            assertEquals("G1", saved.stopId)
            assertTrue(saved.combos.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a saved-stop combo selection is applied to the home filters`() = runTest(rule.dispatcher) {
        val transitInfo = buildTransitInfo(
            gtfsStaticRepository = FakeStaticGtfsSource(listOf(stop), standardDepartures, calendar),
        )
        val homeViewModel = homeViewModel(transitInfo)
        val savedStopsViewModel = SavedStopsViewModel(transitInfo)

        savedStopsViewModel.onSavedStopSelected(stop, setOf(filter100))
        assertEquals(setOf(filter100), homeViewModel.selectedFiltersForBusStop.value)

        // The naked option clears the filters again.
        savedStopsViewModel.onScreenResumed()
        savedStopsViewModel.onSavedStopSelected(stop, emptySet())
        assertEquals(emptySet<TransitFilterOptions>(), homeViewModel.selectedFiltersForBusStop.value)
    }

    // SavedStops navigates home with `resetTo(Home)`, which pops the start destination inclusively —
    // so the Home the combo lands on is a *brand new* ViewModel, constructed after the filters were
    // committed. Its startup must not clear them (only pull-to-refresh does).
    @Test
    fun `a saved-stop combo survives Home being recreated on the way back`() = runTest(rule.dispatcher) {
        val transitInfo = buildTransitInfo(
            gtfsStaticRepository = FakeStaticGtfsSource(listOf(stop), standardDepartures, calendar),
        )
        val savedStopsViewModel = SavedStopsViewModel(transitInfo)

        savedStopsViewModel.onSavedStopSelected(stop, setOf(filter100))

        val recreatedHome = homeViewModel(transitInfo)
        assertEquals(setOf(filter100), recreatedHome.selectedFiltersForBusStop.value)
    }

    @Test
    fun `refresh keeps selected filters`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm()
        vm.toggleFilterForBusStops(filter100)
        assertEquals(setOf(filter100), vm.selectedFiltersForBusStop.value)
        vm.refresh()
        assertEquals(setOf(filter100), vm.selectedFiltersForBusStop.value)
    }

    // The focused stop's id is the same in the new database, so nothing about the stop changes; only
    // the swap itself can bring in its new timetable.
    @Test
    fun `a refresh that pulls a newer database shows its departures`() = runTest(rule.dispatcher) {
        val (vm, fakeStaticSource) = buildVm()

        fakeStaticSource.publish(scheduledStopTimes = listOf(dep("300", "Midtown")))
        vm.refresh()

        assertEquals(listOf("trip-300"), vm.associatedStopTimes.value.map { it.second.stopTimesRecord.tripId })
    }

    @Test
    fun `without following location, a refresh that pulls a newer database shows its departures`() =
        runTest(rule.dispatcher) {
            val (vm, fakeStaticSource) = buildVm()
            vm.toggleFollowLocation()

            fakeStaticSource.publish(scheduledStopTimes = listOf(dep("300", "Midtown")))
            vm.refresh()

            assertEquals(listOf("trip-300"), vm.associatedStopTimes.value.map { it.second.stopTimesRecord.tripId })
        }

    // Home syncs the timetable on creation and on pull-to-refresh, and GitHub can refuse (offline, rate
    // limiting) while the TfNSW feeds still answer. The failed sync mustn't take the app down or cut
    // the refresh short: the timetable stays and the delays still update.
    @Test
    fun `a refresh GitHub refuses keeps the timetable and still updates realtime`() = runTest(rule.dispatcher) {
        val (vm, fakeStaticSource, fakeRealtimeSource) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            realtime = listOf(realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 60))),
        )
        fakeStaticSource.goOffline()
        fakeRealtimeSource.changeData(listOf(realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 300))))

        vm.refresh()

        assertFalse(vm.isRefreshing.value)
        assertEquals("trip-100", vm.onlyDeparture.stopTimesRecord.tripId)
        assertEquals(Duration.ofSeconds(300), vm.onlyDeparture.realtimeStopTimesRecord?.stopTimeDelay)
    }

    // --- Follow-my-location toggle ---

    private val stop2Loc = LatLon(-33.9, 151.3)
    private val stop2 = GlobbedStopRecord(
        globbedStopId = "G2",
        globbedStopName = "Other Stop",
        stopRecords = listOf(StopRecord("S2", "Other Stop", stop2Loc, false)),
    )

    @Test
    fun `following my location is on by default`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(stops = listOf(stop, stop2))
        assertTrue(vm.followLocation.value)
    }

    @Test
    fun `turning following off and on again is remembered`() = runTest(rule.dispatcher) {
        val (vm, _, _, _, fakeSettingsSource) = buildVm(stops = listOf(stop, stop2))

        vm.toggleFollowLocation()
        assertFalse(vm.followLocation.value)
        assertFalse(fakeSettingsSource.followLocation.first())

        vm.toggleFollowLocation()
        assertTrue(vm.followLocation.value)
        assertTrue(fakeSettingsSource.followLocation.first())
    }

    // At Sydney a degree of longitude is ~92 km against latitude's ~111 km, so the stop 0.011° east
    // (~1.02 km) is nearer than the one 0.010° north (~1.11 km), though further in raw degrees.
    @Test
    fun `following focuses the stop that is closest on the ground`() = runTest(rule.dispatcher) {
        fun stopAt(id: String, at: LatLon) = GlobbedStopRecord(id, id, listOf(StopRecord(id, id, at, false)))
        val north = stopAt("North", LatLon(stopLoc.latitude + 0.010, stopLoc.longitude))
        val east = stopAt("East", LatLon(stopLoc.latitude, stopLoc.longitude + 0.011))

        val (vm, _) = buildVm(stops = listOf(north, east), location = stopLoc)

        assertEquals("East", vm.focusedBusStop.value?.globbedStopId)
    }

    @Test
    fun `while following, moving location re-focuses the closest stop`() = runTest(rule.dispatcher) {
        val (vm, _, _, fakeLocationSource, _) = buildVm(stops = listOf(stop, stop2))

        vm.focusedBusStop.test {
            assertEquals("G1", awaitItem()?.globbedStopId)
            fakeLocationSource.changeLocation(stop2Loc)
            assertEquals("G2", awaitItem()?.globbedStopId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `with following off, moving location leaves the focused stop alone`() = runTest(rule.dispatcher) {
        val (vm, _, _, fakeLocationSource, _) = buildVm(stops = listOf(stop, stop2))

        vm.toggleFollowLocation()
        vm.focusedBusStop.test {
            assertEquals("G1", awaitItem()?.globbedStopId)
            fakeLocationSource.changeLocation(stop2Loc)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `enabling following re-snaps to the closest stop`() = runTest(rule.dispatcher) {
        val transitInfo = buildTransitInfo(
            gtfsStaticRepository = FakeStaticGtfsSource(listOf(stop, stop2), standardDepartures, calendar),
            locationRepo = FakeLocationSource(stop2Loc),
        )
        val homeViewModel = homeViewModel(transitInfo)
        val savedStopsViewModel = SavedStopsViewModel(transitInfo)

        // Toggle off and then select G1.
        homeViewModel.toggleFollowLocation() // off
        savedStopsViewModel.onSavedStopSelected(stop, emptySet())
        assertEquals("G1", homeViewModel.focusedBusStop.value?.globbedStopId)

        // Toggle on and test for G2.
        homeViewModel.toggleFollowLocation() // back on
        assertEquals("G2", homeViewModel.focusedBusStop.value?.globbedStopId)
    }

    @Test
    fun `re-enabling follow after a manual pick snaps back to the closest stop`() = runTest(rule.dispatcher) {
        val transitInfo = buildTransitInfo(
            gtfsStaticRepository = FakeStaticGtfsSource(listOf(stop, stop2), standardDepartures, calendar),
        )
        val homeViewModel = homeViewModel(transitInfo)
        val savedStopsViewModel = SavedStopsViewModel(transitInfo)

        assertEquals("G1", homeViewModel.focusedBusStop.value?.globbedStopId)

        // Manually pick the far stop (G2) — turns following off, same as picking it from search.
        savedStopsViewModel.onSavedStopSelected(stop2, emptySet())
        assertEquals("G2", homeViewModel.focusedBusStop.value?.globbedStopId)
        assertFalse(homeViewModel.followLocation.value)

        // Re-enable following without the phone having moved: closest is still G1, the same value
        // it was before the manual pick, so a plain distinctUntilChangedBy on the closest stop's id
        // would (wrongly) think nothing changed and skip re-snapping.
        homeViewModel.toggleFollowLocation()
        assertEquals("G1", homeViewModel.focusedBusStop.value?.globbedStopId)
    }

    @Test
    fun `enabling follow location requests a fresh fix, disabling does not`() = runTest(rule.dispatcher) {
        val (vm, _, _, fakeLocationSource, _) = buildVm()
        val baseline = fakeLocationSource.freshFixRequests // init's refresh() already requested one

        vm.toggleFollowLocation() // on -> off
        assertEquals(baseline, fakeLocationSource.freshFixRequests)

        vm.toggleFollowLocation() // off -> on
        assertEquals(baseline + 1, fakeLocationSource.freshFixRequests)
    }

    @Test
    fun `enabling follow location shows the location button loading while it runs`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(stops = listOf(stop, stop2))
        vm.toggleFollowLocation() // on -> off, settles before we start observing

        vm.locating.test {
            assertFalse(awaitItem())
            vm.toggleFollowLocation() // off -> on: should load while the fresh fix is requested
            assertTrue(awaitItem())
            assertFalse(awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }

    // Following location is picking a stop, not refreshing the list, so the button loads instead.
    @Test
    fun `enabling follow location does not show the refresh spinner`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(stops = listOf(stop, stop2))
        vm.toggleFollowLocation() // on -> off, settles before we start observing

        vm.isRefreshing.test {
            assertFalse(awaitItem())
            vm.toggleFollowLocation() // off -> on
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `disabling follow location does not show the location button loading`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(stops = listOf(stop, stop2))
        vm.locating.test {
            assertFalse(awaitItem())
            vm.toggleFollowLocation() // on -> off: no location fetch needed
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `selecting a saved stop turns following off`() = runTest(rule.dispatcher) {
        val transitInfo = buildTransitInfo(
            gtfsStaticRepository = FakeStaticGtfsSource(listOf(stop, stop2), standardDepartures, calendar),
            locationRepo = FakeLocationSource(stop2Loc),
        )

        val homeViewModel = homeViewModel(transitInfo)
        val savedStopsViewModel = SavedStopsViewModel(transitInfo)

        assertTrue(homeViewModel.followLocation.value)

        savedStopsViewModel.onSavedStopSelected(stop2, emptySet())
        assertFalse(homeViewModel.followLocation.value)
    }

    // --- Stitched, paged departures ---

    private val pageSize = HomeViewModel.PAGE_SIZE
    private val busyStop = (1..1000L).map { dep("610x", "Excellent 610x.", at = soon.plusMinutes(it)) }

    @Test
    fun `a service running on several days shows a departure on each`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = listOf(dep("100", "Downtown")), serviceCalendar = todayAndTomorrow)

        assertEquals(
            listOf(soon, soon.plusDays(1)),
            vm.associatedStopTimes.value.map { it.second.stopTimesRecord.departureTime },
        )
    }

    // No location fix yet, so there's no stop to load departures for.
    @Test
    fun `departures are loading until there's a stop to load them for`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(stops = emptyList())

        assertTrue(vm.loadingDepartures.value)
    }

    // --- Only departures you can board ---

    // Sydney Trains lists stations an express runs straight through (every CCN at Pennant Hills) as
    // stops with no pickup and no drop-off. They're not departures, and don't offer a filter either.
    @Test
    fun `a train that only passes through isn't a departure here`() = runTest(rule.dispatcher) {
        val express = dep("CCN", "Newcastle", soon.plusMinutes(5)).copy(pickupAllowed = false, dropOffAllowed = false)
        val (vm, _) = buildVm(departures = standardDepartures + express)

        assertEquals(listOf("trip-100", "trip-200"), vm.associatedStopTimes.value.map { it.second.stopTimesRecord.tripId })
        assertFalse(TransitFilterOptions.RouteShortName("CCN", TransitMode.BUS) in vm.availableFiltersForBusStop.value)
    }

    // A set-down-only stop: passengers get off, but nobody can get on, so it's not a departure either.
    @Test
    fun `a train that only sets down here isn't a departure here`() = runTest(rule.dispatcher) {
        val setDownOnly = dep("CCN", "Central", soon.plusMinutes(5)).copy(pickupAllowed = false)
        val (vm, _) = buildVm(departures = standardDepartures + setDownOnly)

        assertEquals(listOf("trip-100", "trip-200"), vm.associatedStopTimes.value.map { it.second.stopTimesRecord.tripId })
    }

    // A stop whose timetable has run out is loaded, just empty — not a spinner forever.
    @Test
    fun `a stop with no departures finishes loading with an empty list`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = emptyList())

        assertFalse(vm.loadingDepartures.value)
        assertTrue(vm.associatedStopTimes.value.isEmpty())
    }

    @Test
    fun `the departure list starts at one page`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = busyStop)

        assertEquals(pageSize, vm.associatedStopTimes.value.size)
    }

    @Test
    fun `scrolling near the end of the list loads another page`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = busyStop)

        vm.onScrolledTo(vm.associatedStopTimes.value.lastIndex)
        assertEquals(2 * pageSize, vm.associatedStopTimes.value.size)
    }

    @Test
    fun `scrolling short of the end does not load another page`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = busyStop)

        vm.onScrolledTo(0)
        assertEquals(pageSize, vm.associatedStopTimes.value.size)
    }

    @Test
    fun `loading another page does not scroll back to the top`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = busyStop)
        vm.scrollToTop.test {
            awaitItem() // the initial load
            vm.onScrolledTo(vm.associatedStopTimes.value.lastIndex)
            expectNoEvents()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `changing filters goes back to one page`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = busyStop)
        vm.onScrolledTo(vm.associatedStopTimes.value.lastIndex)

        vm.toggleFilterForBusStops(TransitFilterOptions.RouteShortName("610x", TransitMode.BUS))
        assertEquals(pageSize, vm.associatedStopTimes.value.size)
    }

    // The filter row comes from the whole timetable, not the page: a rarely-run route past the first
    // page is still offered, and selecting it finds its departure.
    @Test
    fun `filters cover departures beyond the first page`() = runTest(rule.dispatcher) {
        val busy = (1..2L * pageSize).map { dep("100", "Downtown", at = soon.plusMinutes(it)) }
        val rare = dep("200", "Uptown", at = soon.plusMinutes(3L * pageSize))
        val (vm, _) = buildVm(departures = busy + rare)
        val route200 = TransitFilterOptions.RouteShortName("200", TransitMode.BUS)

        assertTrue(route200 in vm.availableFiltersForBusStop.value)
        vm.toggleFilterForBusStops(route200)
        assertEquals(listOf("trip-200"), vm.associatedStopTimes.value.map { it.second.stopTimesRecord.tripId })
    }

    @Test
    fun `a stop with two stands offers a filter for each`() = runTest(rule.dispatcher) {
        val standA = StopRecord("S1", "QVB, York St, Stand A", stopLoc, false)
        val standF = StopRecord("S2", "QVB, Market St, Stand F", stopLoc, false)
        val qvb = GlobbedStopRecord(stopId, "QVB", listOf(standA, standF))
        val (vm, _) = buildVm(
            departures = listOf(
                dep("100", "Downtown").copy(stopId = standA.stopId, stopName = standA.stopName),
                dep("200", "Uptown").copy(stopId = standF.stopId, stopName = standF.stopName),
            ),
            stops = listOf(qvb),
        )

        assertEquals(
            setOf(
                TransitFilterOptions.StopStand(standA.stopName, TransitMode.BUS),
                TransitFilterOptions.StopStand(standF.stopName, TransitMode.BUS),
            ),
            vm.availableFiltersForBusStop.value.filterIsInstance<TransitFilterOptions.StopStand>().toSet(),
        )
    }

    // The stop is already named after the place, so a stand's label drops it.
    @Test
    fun `stand filters are labelled without their place`() = runTest(rule.dispatcher) {
        val standA = StopRecord("S1", "QVB, York St, Stand A", stopLoc, false)
        val standF = StopRecord("S2", "QVB, Market St, Stand F", stopLoc, false)
        val qvb = GlobbedStopRecord(stopId, "QVB", listOf(standA, standF))
        val (vm, _) = buildVm(
            departures = listOf(
                dep("100", "Downtown").copy(stopId = standA.stopId, stopName = standA.stopName),
                dep("200", "Uptown").copy(stopId = standF.stopId, stopName = standF.stopName),
            ),
            stops = listOf(qvb),
        )

        assertEquals(
            setOf("York St, Stand A", "Market St, Stand F"),
            vm.availableFiltersForBusStop.value.filterIsInstance<TransitFilterOptions.StopStand>().map { it.filterLabel }.toSet(),
        )
    }

    @Test
    fun `switching to a stop with no departures clears the available filters`() = runTest(rule.dispatcher) {
        val (vm, _, _, fakeLocation, _) = buildVm(stops = listOf(stop, stop2), location = stopLoc)
        assertTrue(vm.availableFiltersForBusStop.value.isNotEmpty())

        fakeLocation.changeLocation(stop2Loc)

        assertEquals(emptySet<TransitFilterOptions>(), vm.availableFiltersForBusStop.value)
    }

    // trip-100's update as the feed reports it: one entity, varied by its stop updates and status.
    private fun realtimeForTrip100(
        vararg stopUpdates: RealtimeStopUpdate,
        status: RealtimeTripStatus = RealtimeTripStatus.Scheduled,
    ) = RealtimeTripInfo(
        id = "entity-1",
        tripId = "trip-100",
        updatedAt = testNow,
        stopUpdates = stopUpdates.toList(),
        vehicleLicencePlate = "ABC123",
        status = status,
    )

    private val HomeViewModel.onlyDeparture get() = associatedStopTimes.value.single().second

    // The realtime feed only describes a trip's current run; the same trip id tomorrow has no realtime yet.
    @Test
    fun `realtime attaches to a trip's next run only`() = runTest(rule.dispatcher) {
        val realtime = realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 60))
        val (vm, _) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            serviceCalendar = todayAndTomorrow,
            realtime = listOf(realtime),
        )

        val (todays, tomorrows) = vm.associatedStopTimes.value.map { it.second }
        assertNotNull(todays.realtimeStopTimesRecord)
        assertNull(tomorrows.realtimeStopTimesRecord)
    }

    // The phone stays put (no location update), so only the minute tick can pick up the new delay.
    @Test
    fun `realtime refreshes on the minute tick`() = runTest(rule.dispatcher) {
        val realtime = realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 60))
        val (vm, _, fakeRealtimeSource, _, _, fakeClockSource) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            realtime = listOf(realtime),
        )
        val delay = { vm.onlyDeparture.realtimeStopTimesRecord?.stopTimeDelay }
        assertEquals(Duration.ofSeconds(60), delay())

        fakeRealtimeSource.changeData(listOf(realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 300))))
        fakeClockSource.advanceMinutes()
        assertEquals(Duration.ofSeconds(300), delay())
    }

    // Following location delivers a fix every few seconds; each realtime fetch is a full download of
    // both feeds, so walking around must not trigger one.
    @Test
    fun `moving location does not refetch realtime`() = runTest(rule.dispatcher) {
        val (vm, _, fakeRealtimeSource, fakeLocationSource) = buildVm(stops = listOf(stop, stop2))
        val before = fakeRealtimeSource.fetches

        fakeLocationSource.changeLocation(stop2Loc)
        fakeLocationSource.changeLocation(stopLoc)

        assertEquals(before, fakeRealtimeSource.fetches)
        assertTrue(vm.followLocation.value)
    }

    // Nobody is looking at departures from the background: GPS and the realtime poll would just drain
    // battery and data while the process lives.
    @Test
    fun `in the background location stops and realtime stops polling`() = runTest(rule.dispatcher) {
        val (vm, _, fakeRealtimeSource, fakeLocationSource, _, fakeClockSource, appForeground) = buildVm()
        assertEquals(LocationMode.Balanced, fakeLocationSource.mode.value)

        appForeground.moveToBackground()
        val fetchesWhenHidden = fakeRealtimeSource.fetches
        fakeClockSource.advanceMinutes(5)

        assertEquals(LocationMode.Off, fakeLocationSource.mode.value)
        assertEquals(fetchesWhenHidden, fakeRealtimeSource.fetches)
        assertTrue(vm.followLocation.value)
    }

    @Test
    fun `back in the foreground following resumes and realtime is fetched`() = runTest(rule.dispatcher) {
        val (_, _, fakeRealtimeSource, fakeLocationSource, _, _, appForeground) = buildVm()
        appForeground.moveToBackground()
        val fetchesWhenHidden = fakeRealtimeSource.fetches

        appForeground.moveToForeground()

        assertEquals(LocationMode.Balanced, fakeLocationSource.mode.value)
        assertEquals(fetchesWhenHidden + 1, fakeRealtimeSource.fetches)
    }

    @Test
    fun `coming back to the foreground with following off keeps location off`() = runTest(rule.dispatcher) {
        val (vm, _, _, fakeLocationSource, _, _, appForeground) = buildVm()
        vm.toggleFollowLocation()
        appForeground.moveToBackground()

        appForeground.moveToForeground()

        assertEquals(LocationMode.Off, fakeLocationSource.mode.value)
    }

    // Standing still, a pull-to-refresh lands on the same location, so it has to ask for realtime itself.
    @Test
    fun `refresh picks up new realtime without moving`() = runTest(rule.dispatcher) {
        val realtime = realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 60))
        val (vm, _, fakeRealtimeSource) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            realtime = listOf(realtime),
        )
        val delay = { vm.onlyDeparture.realtimeStopTimesRecord?.stopTimeDelay }

        fakeRealtimeSource.changeData(listOf(realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 300))))
        vm.refresh()

        assertEquals(Duration.ofSeconds(300), delay())
    }

    // "Tomorrow 1:30 AM" must become "1:30 AM" once midnight passes, so the day times are formatted
    // against comes from the clock seam rather than the wall clock.
    @Test
    fun `today moves on when the clock passes midnight`() = runTest(rule.dispatcher) {
        val (vm, _, _, _, _, fakeClockSource) = buildVm()
        assertEquals(today, vm.today.value)

        fakeClockSource.advanceMinutes(24 * 60)
        assertEquals(today.plusDays(1), vm.today.value)
    }

    // --- How each departure's time reads ---

    @Test
    fun `a departure with no realtime shows only its timetabled time`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(departures = listOf(dep("100", "Downtown")))

        assertEquals(DepartureTimeDisplay.TimetableOnly, vm.onlyDeparture.timeDisplay)
    }

    @Test
    fun `realtime moving a departure by a minute or more shows it as moved`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            realtime = listOf(
                realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 120))
            ),
        )

        assertEquals(DepartureTimeDisplay.Moved, vm.onlyDeparture.timeDisplay)
    }

    // Under a minute renders as the same clock time, so there's nothing to strike through.
    @Test
    fun `realtime within the same minute shows the departure as on time`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            realtime = listOf(
                realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 30))
            ),
        )

        assertEquals(DepartureTimeDisplay.OnTime, vm.onlyDeparture.timeDisplay)
    }

    // Sydney Trains' replacement trips give an absolute time with a placeholder delay of 0; the time is
    // what the train will actually do.
    @Test
    fun `an absolute realtime time wins over a placeholder delay`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            realtime = listOf(
                realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = 0, departure = soon.plusMinutes(5)))
            ),
        )

        val departure = vm.onlyDeparture
        assertEquals(Duration.ofMinutes(5), departure.realtimeStopTimesRecord?.stopTimeDelay)
        assertEquals(DepartureTimeDisplay.Moved, departure.timeDisplay)
    }

    // Cancellations usually come with no stop updates at all, so they're matched by trip, not stop.
    // Like delays, they describe the trip's current run, not the same trip id on later days.
    @Test
    fun `a cancelled trip's next run shows as cancelled`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            serviceCalendar = todayAndTomorrow,
            realtime = listOf(
                realtimeForTrip100(status = RealtimeTripStatus.Cancelled)
            ),
        )

        assertEquals(
            listOf(DepartureTimeDisplay.Cancelled, DepartureTimeDisplay.TimetableOnly),
            vm.associatedStopTimes.value.map { it.second.timeDisplay },
        )
    }

    @Test
    fun `a run that skips this stop shows as skipped`() = runTest(rule.dispatcher) {
        val (vm, _) = buildVm(
            departures = listOf(dep("100", "Downtown")),
            realtime = listOf(
                realtimeForTrip100(RealtimeStopUpdate("S1", delaySeconds = null, skipped = true))
            ),
        )

        assertEquals(DepartureTimeDisplay.Skipped, vm.onlyDeparture.timeDisplay)
    }
}
