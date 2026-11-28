package com.example.learning.departures

import androidx.compose.runtime.Immutable
import com.example.learning.platform.AGENCY_TIME_ZONE
import com.example.learning.platform.LatLon
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * The transport mode a departure belongs to, derived from GTFS `route_type`. The schedule DB merges
 * the TfNSW bus and train feeds, so this is how the app tells trains and buses apart.
 */
@kotlinx.serialization.Serializable
enum class TransitMode(val label: String, val rank: Int) {
    TRAIN("Train", 0),
    BUS("Bus", 1),
    OTHER("Other", 2),
}

@Immutable
// Keep these as flat parsed versions of room data structures.
// Dealing with joins and filters in the SQL is a lot easier than trying to mangle it with nested structures here.
data class StopTimesRecord(
    val tripId: String,
    // The day whose service this run belongs to — the day before departureTime's date for a
    // past-24:00 departure.
    val serviceDate: LocalDate,
    val departureTime: LocalDateTime,
    val arrivalTime: LocalDateTime,
    val sequence: Int,
    val routeId: String,
    val serviceId: String,
    val tripHeadsign: String?,
    val routeShortName: String?,
    val routeLongName: String,
    /**
     * Maps a GTFS `route_type` to a [TransitMode]. Handles both the standard values (2 = rail, 3 = bus)
     * and TfNSW's extended ranges (4xx = rail, 7xx = bus); anything else (tram/light rail, ferry, …) is
     * [TransitMode.OTHER] until those modes are modelled.
     */
    val routeType: TransitMode,
    val globbedStopId: String,
    val globbedStopName: String,
    val stopId: String,
    val stopName: String,
    val stopLoc: LatLon,
    val wheelchairBoarding: Boolean,
    val pickupAllowed: Boolean = true,
    val dropOffAllowed: Boolean = true,
)

/**
 * A stop-time as the timetable stores it: one row per trip, timed as an offset into whichever service
 * day it runs on (offsets can pass 24h — "25:30:00" is 1:30am the next morning). [on] places it on a
 * date; [departuresFrom] places a whole stop's timetable onto the calendar.
 */
@Immutable
data class ScheduledStopTime(
    val tripId: String,
    val departureOffset: Duration,
    val arrivalOffset: Duration,
    val sequence: Int,
    val routeId: String,
    val serviceId: String,
    val tripHeadsign: String?,
    val routeShortName: String?,
    val routeLongName: String,
    val routeType: TransitMode,
    val globbedStopId: String,
    val globbedStopName: String,
    val stopId: String,
    val stopName: String,
    val stopLoc: LatLon,
    val wheelchairBoarding: Boolean,
    // False where the timetable has no pickup / no drop-off: a train running straight through a
    // station is listed with neither.
    val pickupAllowed: Boolean = true,
    val dropOffAllowed: Boolean = true,
)

// GTFS times are offsets from noon minus 12h on the service day: midnight, except on the days the
// clocks change, when it's an hour either side.
private fun LocalDate.gtfsTimeOrigin(): ZonedDateTime =
    atTime(LocalTime.NOON).atZone(AGENCY_TIME_ZONE).minusHours(12)

fun ScheduledStopTime.on(serviceDay: LocalDate): StopTimesRecord {
    val origin = serviceDay.gtfsTimeOrigin()
    return StopTimesRecord(
        tripId = tripId,
        serviceDate = serviceDay,
        departureTime = (origin + departureOffset).toLocalDateTime(),
        arrivalTime = (origin + arrivalOffset).toLocalDateTime(),
        sequence = sequence,
        routeId = routeId,
        serviceId = serviceId,
        tripHeadsign = tripHeadsign,
        routeShortName = routeShortName,
        routeLongName = routeLongName,
        routeType = routeType,
        globbedStopId = globbedStopId,
        globbedStopName = globbedStopName,
        stopId = stopId,
        stopName = stopName,
        stopLoc = stopLoc,
        wheelchairBoarding = wheelchairBoarding,
        pickupAllowed = pickupAllowed,
        dropOffAllowed = dropOffAllowed,
    )
}

/** Which services run on each date, as materialised by the converter into `service_dates`. */
@Immutable
data class ServiceCalendar(private val servicesByDate: Map<LocalDate, Set<String>>) {
    fun servicesOn(date: LocalDate): Set<String> = servicesByDate[date].orEmpty()
    val lastDate: LocalDate? = servicesByDate.keys.maxOrNull()
}

/**
 * Every departure in this timetable from [from] onwards, in time order: each row placed on every day
 * [calendar] runs its service. Lazy — a calendar day is only stitched once the sequence reaches it,
 * so a caller taking a page only pays for the days that page spans.
 */
fun List<ScheduledStopTime>.departuresFrom(from: LocalDateTime, calendar: ServiceCalendar): Sequence<StopTimesRecord> {
    val lastDate = calendar.lastDate ?: return emptySequence()
    // An offset past 24:00 lands a row on a later calendar day than its service day, so a calendar
    // day's departures are its own services' early rows plus the previous days' late ones.
    val rowsByDaysLate = groupBy { it.departureOffset.toDays() }
    val maxDaysLate = rowsByDaysLate.keys.maxOrNull() ?: return emptySequence()
    return generateSequence(from.toLocalDate()) { it.plusDays(1) }
        .takeWhile { it <= lastDate.plusDays(maxDaysLate) }
        .flatMap { day ->
            (0..maxDaysLate).flatMap { daysLate ->
                val serviceDay = day.minusDays(daysLate)
                val running = calendar.servicesOn(serviceDay)
                rowsByDaysLate[daysLate].orEmpty()
                    .filter { it.serviceId in running }
                    .map { it.on(serviceDay) }
            }.sortedBy { it.departureTime }
        }
        .dropWhile { it.departureTime < from }
}

fun parseGtfsOffset(time: String): Duration {
    val (hours, mins, secs) = time.trim().split(":").map { it.toLong() }
    return Duration.ofHours(hours).plusMinutes(mins).plusSeconds(secs)
}

/** The focused stop's timetable, undated, plus the calendar that places it onto days. */
@Immutable
data class StopSchedule(
    val stopTimes: List<ScheduledStopTime>,
    val calendar: ServiceCalendar,
)
