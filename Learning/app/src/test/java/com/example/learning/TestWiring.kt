package com.example.learning

import com.example.learning.gtfsdb.FakeStaticGtfsSource
import com.example.learning.platform.ClockSource
import com.example.learning.platform.FakeAppForegroundSource
import com.example.learning.platform.FakeClockSource
import com.example.learning.platform.FakeLocationSource
import com.example.learning.realtime.FakeRealtimeSource
import com.example.learning.settings.FakeSettingsSource
import kotlinx.coroutines.test.TestScope
import java.time.LocalDateTime

// The moment every test runs at, unless it says otherwise. Fixed, so a test passes or fails the same
// way on any day; a weekday with no clock change.
val testNow: LocalDateTime = LocalDateTime.of(2026, 3, 10, 9, 0)

// TransitInfo is wiring: built here, handed to the ViewModels, never read by a test. Each fake
// defaults to an empty world; pass the ones a test seeds or asserts on, keeping a reference to them.
fun TestScope.buildTransitInfo(
    gtfsStaticRepository: FakeStaticGtfsSource = FakeStaticGtfsSource(),
    gtfsRealtimeRepository: FakeRealtimeSource = FakeRealtimeSource(),
    locationRepo: FakeLocationSource = FakeLocationSource(),
    settingsRepo: FakeSettingsSource = FakeSettingsSource(),
    clock: ClockSource = FakeClockSource(testNow),
    appForeground: FakeAppForegroundSource = FakeAppForegroundSource(),
) = TransitInfo(
    gtfsStaticRepository,
    gtfsRealtimeRepository,
    locationRepo,
    settingsRepo,
    clock,
    appForeground,
    backgroundScope,
)
