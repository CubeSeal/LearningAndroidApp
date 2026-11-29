package com.example.learning.departures

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

fun printTime(timeToFormat: LocalDateTime, currentTime: LocalDate): String {
    val timeStr = timeToFormat.format(DateTimeFormatter.ofPattern("h:mm a"))

    return when {
        timeToFormat.toLocalDate() == currentTime -> timeStr
        timeToFormat.toLocalDate() == currentTime.plusDays(1) -> "Tomorrow $timeStr"
        timeToFormat.toLocalDate() < currentTime.plusWeeks(1) -> "${
            timeToFormat.dayOfWeek.getDisplayName(
                TextStyle.SHORT, Locale.getDefault()
            )
        } $timeStr"

        else -> "${timeToFormat.format(DateTimeFormatter.ofPattern("dd/MM"))} $timeStr"
    }
}
