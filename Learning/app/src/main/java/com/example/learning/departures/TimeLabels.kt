package com.example.learning.departures

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** How a departure's [time] reads on screen, relative to [today]: "9:05 AM", "Tomorrow 1:30 AM", "Fri 6:15 PM", "17/03 8:00 AM". */
fun timeLabel(time: LocalDateTime, today: LocalDate): String {
    val clockTime = time.format(DateTimeFormatter.ofPattern("h:mm a"))
    val date = time.toLocalDate()
    return when {
        date == today -> clockTime
        date == today.plusDays(1) -> "Tomorrow $clockTime"
        date < today.plusWeeks(1) -> "${time.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} $clockTime"
        else -> "${time.format(DateTimeFormatter.ofPattern("dd/MM"))} $clockTime"
    }
}
