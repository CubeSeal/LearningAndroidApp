package com.example.learning.realtime

import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.learning.BuildConfig
import com.example.learning.platform.AGENCY_TIME_ZONE
import com.google.protobuf.CodedInputStream
import com.google.transit.realtime.GtfsRealtime.FeedEntity
import com.google.transit.realtime.GtfsRealtime.TripDescriptor
import com.google.transit.realtime.GtfsRealtime.TripUpdate.StopTimeUpdate.ScheduleRelationship
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.LocalDateTime

/**
 * One stop of a realtime trip update. The feed gives a delay, an absolute [departure], or both; the
 * absolute time wins when present, since a replacement trip's delay is only a placeholder 0.
 */
@Immutable
data class RealtimeStopUpdate(
    val stopId: String,
    val delaySeconds: Int?,
    val departure: LocalDateTime? = null,
    val skipped: Boolean = false,
)

/** What the feed says about a trip as a whole, from its `TripDescriptor.schedule_relationship`. */
enum class RealtimeTripStatus {
    /** Runs as timetabled (its stop updates may still move or skip stops). */
    Scheduled,
    /** Doesn't run. */
    Cancelled,
    /** A new version of a timetabled run: its stop updates replace the timetable's for that trip id. */
    Replacement,
    /** Not in the timetable at all (`ADDED`, `UNSCHEDULED`, `DUPLICATED`). */
    Added,
}

@Immutable
data class RealtimeTripInfo(
    val id: String,
    val tripId: String,
    val updatedAt: LocalDateTime,
    val stopUpdates: List<RealtimeStopUpdate>,
    val vehicleLicencePlate: String,
    val status: RealtimeTripStatus = RealtimeTripStatus.Scheduled,
)

/**
 * Prefixes this record's `tripId` and every stop id with [idPrefix], so realtime ids from a namespaced
 * feed (e.g. Sydney Trains, "T:") line up with the prefixed static ids they're joined against by
 * `(tripId, stopId)` in [com.example.learning.TransitInfo]. Buses use an empty prefix and pass through
 * unchanged. The entity `id` is left alone — it isn't part of the join key.
 */
fun RealtimeTripInfo.withIdPrefix(idPrefix: String): RealtimeTripInfo =
    if (idPrefix.isEmpty()) this
    else copy(
        tripId = idPrefix + tripId,
        stopUpdates = stopUpdates.map { it.copy(stopId = idPrefix + it.stopId) },
    )

/**
 * Live GTFS-Realtime feed, as consumed by [com.example.learning.TransitInfo].
 * Plain interface so tests can substitute a state-based fake (the fake is in this file).
 */
interface RealtimeGtfsSource {
    suspend fun getRealtimeData(): List<RealtimeTripInfo>
}

class GtfsRealtimeRepository(
    private val httpClient: OkHttpClient
) : RealtimeGtfsSource {
    private val apiKey = BuildConfig.TRANSPORT_NSW_API_KEY

    /** A live feed and the id prefix its records carry (matching the static DB's namespacing). */
    private data class RealtimeFeed(val url: String, val idPrefix: String)

    // Buses are still GTFS-R v1 and unprefixed; Sydney Trains uses the v2 feed and the "T:" prefix so
    // its ids match the prefixed train rows in the merged static DB. (The API key must have the train
    // realtime API product enabled.)
    private val feeds = listOf(
        RealtimeFeed("https://api.transport.nsw.gov.au/v1/gtfs/realtime/buses", idPrefix = ""),
        RealtimeFeed("https://api.transport.nsw.gov.au/v2/gtfs/realtime/sydneytrains", idPrefix = "T:"),
    )

    override suspend fun getRealtimeData(): List<RealtimeTripInfo> = withContext(Dispatchers.IO) {
        Log.d("GTFS-Realtime", "Starting getRealtimeData.")
        val merged = feeds.flatMap { fetchFeed(it) }
        Log.d("GTFS-Realtime", "Finished getRealtimeData (${merged.size} trip updates).")
        merged
    }

    /**
     * Fetch and decode a single feed, namespacing its ids. A single feed outage (e.g. trains down)
     * must not wipe out realtime for the others, so failures are logged and yield an empty list.
     */
    private fun fetchFeed(feed: RealtimeFeed): List<RealtimeTripInfo> = try {
        val request = Request.Builder().url(feed.url).header("Authorization", "apikey $apiKey").build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Failed: $response")
            val stream = response.body?.byteStream()
                ?: throw IOException("Could not get bytestream for body: $response")
            decodeFeed(stream).map { it.withIdPrefix(feed.idPrefix) }
        }
    } catch (e: Exception) {
        Log.w("GTFS-Realtime", "Realtime feed ${feed.url} failed: ${e.message}")
        emptyList()
    }

    private fun decodeFeed(stream: InputStream): List<RealtimeTripInfo> {
        val tripInfos = mutableListOf<RealtimeTripInfo>()
        val cis = CodedInputStream.newInstance(stream)

        while (!cis.isAtEnd) {
            val tag = cis.readTag()
            if (tag == 0) break
            val fieldNumber = tag ushr 3
            if (fieldNumber == 2) {
                val length = cis.readRawVarint32()
                val oldLimit = cis.pushLimit(length)
                FeedEntity.parseFrom(cis).toRealtimeTripInfo()?.let { tripInfos.add(it) }
                cis.popLimit(oldLimit)
            } else {
                cis.skipField(tag)
            }
        }
        return tripInfos
    }
}

// Sydney Trains' "Out Of Service" (RTTA_DEF) and "Non Revenue" (RTTA_REV) routes: empty trains, which
// the converter prunes from the timetable too.
private val nonPassengerRoutes = setOf("RTTA_DEF", "RTTA_REV")

/**
 * Null for anything that isn't a passenger trip update: vehicle positions, alerts, empty trains.
 * Top-level, not a repository method, so tests can decode hand-built entities at this API.
 */
fun FeedEntity.toRealtimeTripInfo(): RealtimeTripInfo? =
    if (!hasTripUpdate() || tripUpdate.trip.routeId in nonPassengerRoutes) null
    else RealtimeTripInfo(
    id = id,
    tripId = tripUpdate.trip.tripId,
    updatedAt = LocalDateTime.ofInstant(
        Instant.ofEpochSecond(tripUpdate.timestamp),
        AGENCY_TIME_ZONE
    ),
    // NO_DATA stops are dropped, so their departures join no realtime and read as timetable-only.
    stopUpdates = tripUpdate.stopTimeUpdateList
        .filter { it.scheduleRelationship != ScheduleRelationship.NO_DATA }
        .map {
            // A trip's last stop only has an arrival. Unset fields read as 0 in protobuf, hence the has* checks.
            val event = if (it.hasDeparture()) it.departure else it.arrival
            if (it.scheduleRelationship == ScheduleRelationship.SCHEDULED) {
                RealtimeStopUpdate(
                    it.stopId,
                    delaySeconds = if (event.hasDelay()) event.delay else null,
                    departure = if (event.hasTime()) {
                        LocalDateTime.ofInstant(Instant.ofEpochSecond(event.time), AGENCY_TIME_ZONE)
                    } else null,
                )
            } else {
                RealtimeStopUpdate(
                    it.stopId,
                    delaySeconds = null,
                    skipped = it.scheduleRelationship == ScheduleRelationship.SKIPPED,
                )
            }
        },
    vehicleLicencePlate = tripUpdate.vehicle.licensePlate,
    status = when (tripUpdate.trip.scheduleRelationship) {
        TripDescriptor.ScheduleRelationship.CANCELED -> RealtimeTripStatus.Cancelled
        TripDescriptor.ScheduleRelationship.REPLACEMENT -> RealtimeTripStatus.Replacement
        TripDescriptor.ScheduleRelationship.ADDED,
        TripDescriptor.ScheduleRelationship.UNSCHEDULED,
        TripDescriptor.ScheduleRelationship.DUPLICATED -> RealtimeTripStatus.Added
        TripDescriptor.ScheduleRelationship.SCHEDULED, null -> RealtimeTripStatus.Scheduled
    },
)

class FakeRealtimeSource(
    private var busData: List<RealtimeTripInfo> = emptyList(),
) : RealtimeGtfsSource {
    // The feed moving on between polls, e.g. a delay growing.
    fun changeData(data: List<RealtimeTripInfo>) { busData = data }

    // Each fetch downloads the whole feed, so tests count them.
    var fetches = 0
        private set

    override suspend fun getRealtimeData(): List<RealtimeTripInfo> {
        fetches++
        return busData
    }
}
