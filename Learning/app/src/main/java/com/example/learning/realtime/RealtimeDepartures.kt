package com.example.learning.realtime

import androidx.compose.runtime.Immutable
import com.example.learning.departures.StopTimesRecord
import java.time.Duration
import java.time.LocalDateTime

// What one departure got from realtime: its trip's update at this stop, resolved against this run.
@Immutable
data class RealtimeStopTimesRecord(
    val tripId: String,
    val stopId: String,
    val updatedAt: LocalDateTime,
    val stopTimeDelay: Duration?,
    val vehicleLicencePlate: String,
    val skipped: Boolean = false,
)

// An absolute predicted time only becomes a delay against a particular run's scheduled departure.
private fun RealtimeTripInfo.at(stop: RealtimeStopUpdate, run: StopTimesRecord) = RealtimeStopTimesRecord(
    tripId = tripId,
    stopId = stop.stopId,
    updatedAt = updatedAt,
    stopTimeDelay = stop.departure?.let { Duration.between(run.departureTime, it) }
        ?: stop.delaySeconds?.let { Duration.ofSeconds(it.toLong()) },
    vehicleLicencePlate = vehicleLicencePlate,
    skipped = stop.skipped,
)

@Immutable
data class StopTimesRecordWithRealtime(
    // I think it's okay to have nesting like this if the underlying data structures are still flat.
    // Just becomes a convenient grouping and constructor thing.
    val stopTimesRecord: StopTimesRecord,
    // Normally I'd make this flat instead of nesting it like this, but making this nullable this is a convenient way
    // to mark something as not having realtime info.
    val realtimeStopTimesRecord: RealtimeStopTimesRecord?,
    val cancelled: Boolean = false,
)

/**
 * The one place realtime meets the timetable: each stitched departure picks up what the feed says about
 * its trip — a delay or absolute time at this stop, a skipped stop, a cancellation. The feed only
 * describes a trip's current run, but the same trip id recurs on every day its service runs — so it
 * applies to the first (nearest) run only.
 */
fun Sequence<StopTimesRecord>.mergeRealtime(
    realtimeTrips: Map<String, RealtimeTripInfo>,
): Sequence<StopTimesRecordWithRealtime> = sequence {
    val claimed = mutableSetOf<Pair<String, String>>()
    for (record in this@mergeRealtime) {
        val trip = realtimeTrips[record.tripId]
        val stop = trip?.stopUpdates?.firstOrNull { it.stopId == record.stopId }
        // Matched by trip, not stop: a cancellation usually comes with no stop updates at all.
        val cancelled = trip?.status == RealtimeTripStatus.Cancelled
        val isNextRun = (stop != null || cancelled) && claimed.add(record.tripId to record.stopId)
        yield(
            StopTimesRecordWithRealtime(
                record,
                stop?.takeIf { isNextRun }?.let { trip.at(it, record) },
                cancelled = cancelled && isNextRun,
            )
        )
    }
}

// Departure time adjusted by realtime delay. Null delay means "no realtime info yet" everywhere else,
// but for ordering/time-filtering we settle it to zero.
val StopTimesRecordWithRealtime.effectiveDepartureTime: LocalDateTime
    get() = stopTimesRecord.departureTime +
        (realtimeStopTimesRecord?.stopTimeDelay ?: Duration.ZERO)
