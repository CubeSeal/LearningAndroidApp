package com.example.learning.platform

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The feed's `agency_timezone`. Every time the app shows or compares is wall-clock time here, whatever
 * zone the phone is set to.
 */
val AGENCY_TIME_ZONE: ZoneId = ZoneId.of("Australia/Sydney")

/** Wall-clock time in [AGENCY_TIME_ZONE], behind a seam so tests can move it forward. */
interface ClockSource {
    /** The current wall-clock time in [AGENCY_TIME_ZONE]. */
    fun now(): LocalDateTime

    /** The current minute, emitted again each time a new one starts. */
    val currentMinute: Flow<LocalDateTime>
}

class SystemClockSource(systemClock: Clock = Clock.systemDefaultZone()) : ClockSource {
    private val agencyClock = systemClock.withZone(AGENCY_TIME_ZONE)

    override fun now(): LocalDateTime = LocalDateTime.now(agencyClock)

    override val currentMinute: Flow<LocalDateTime> = flow {
        while (true) {
            val now = now()
            emit(now.truncatedTo(ChronoUnit.MINUTES))
            val nextMinute = now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1)
            delay(ChronoUnit.MILLIS.between(now, nextMinute))
        }
    }
}

class FakeClockSource(start: LocalDateTime = LocalDateTime.now()) : ClockSource {
    private val _currentMinute = MutableStateFlow(start.truncatedTo(ChronoUnit.MINUTES))
    override fun now(): LocalDateTime = _currentMinute.value
    override val currentMinute = _currentMinute.asStateFlow()

    fun advanceMinutes(minutes: Long = 1) = _currentMinute.update { it.plusMinutes(minutes) }
}
