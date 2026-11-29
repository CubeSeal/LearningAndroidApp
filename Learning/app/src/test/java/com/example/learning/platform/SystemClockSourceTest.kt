package com.example.learning.platform

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

class SystemClockSourceTest {
    @Test
    fun `the current minute is Sydney's whatever zone the phone is set to`() = runTest {
        val phoneInUtc = Clock.fixed(Instant.parse("2026-11-28T00:00:30Z"), ZoneOffset.UTC)

        assertEquals(LocalDateTime.of(2026, 11, 28, 11, 0), SystemClockSource(phoneInUtc).currentMinute.first())
    }

    @Test
    fun `now is Sydney time whatever zone the phone is set to`() {
        val phoneInUtc = Clock.fixed(Instant.parse("2026-11-28T00:00:30Z"), ZoneOffset.UTC)

        assertEquals(LocalDateTime.of(2026, 11, 28, 11, 0, 30), SystemClockSource(phoneInUtc).now())
    }
}
