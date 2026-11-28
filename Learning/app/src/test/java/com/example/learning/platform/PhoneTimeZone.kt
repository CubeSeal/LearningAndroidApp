package com.example.learning.platform

import java.util.TimeZone

// The phone can be set to any zone; the timetable and the feeds are in Sydney's.
fun <T> onAPhoneSetToUtc(block: () -> T): T {
    val original = TimeZone.getDefault()
    TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    try {
        return block()
    } finally {
        TimeZone.setDefault(original)
    }
}
