package com.example.learning.departures

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

class TimeLabelsTest {
    // Weekday names and the AM/PM marker follow the phone's locale; pin one so the labels are fixed.
    private lateinit var phoneLocale: Locale
    @Before fun pinLocale() { phoneLocale = Locale.getDefault(); Locale.setDefault(Locale.US) }
    @After fun restoreLocale() = Locale.setDefault(phoneLocale)

    // A Tuesday.
    private val today = LocalDate.of(2026, 3, 10)

    @Test
    fun `a departure today shows just its time`() {
        assertEquals("9:05 AM", timeLabel(LocalDateTime.of(2026, 3, 10, 9, 5), today))
    }

    @Test
    fun `a departure tomorrow says so`() {
        assertEquals("Tomorrow 1:30 AM", timeLabel(LocalDateTime.of(2026, 3, 11, 1, 30), today))
    }

    @Test
    fun `a departure later this week shows its weekday`() {
        assertEquals("Fri 6:15 PM", timeLabel(LocalDateTime.of(2026, 3, 13, 18, 15), today))
    }

    @Test
    fun `a departure a week or more away shows its date`() {
        assertEquals("17/03 8:00 AM", timeLabel(LocalDateTime.of(2026, 3, 17, 8, 0), today))
    }
}
