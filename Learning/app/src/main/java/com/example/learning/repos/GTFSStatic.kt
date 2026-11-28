package com.example.learning.repos

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.example.learning.db.GtfsDatabase
import com.example.learning.db.StopTimeWithDetails
import com.example.learning.db.StopWithGlobbedInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.Duration
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.GZIPInputStream
import kotlin.math.cos
import kotlin.math.pow

/** GitHub repo the prebuilt GTFS DB releases are published to (see [GtfsStaticRepository.syncGtfsDatabase]). */
const val GTFS_GH_OWNER = "CubeSeal"
const val GTFS_GH_REPO = "LearningAndroidApp"

/**
 * The feed's `agency_timezone`. Every time the app shows or compares is wall-clock time here, whatever
 * zone the phone is set to.
 */
val AGENCY_TIME_ZONE: ZoneId = ZoneId.of("Australia/Sydney")

data class LatLon(val latitude: Double, val longitude: Double) {
    // For ranking places by how far they are from here, as the closest-stops query does: squared, in
    // degrees of latitude, with longitude scaled to this latitude.
    fun squaredDistanceInLatitudeDegreesTo(other: LatLon): Double {
        val latitudeDelta = other.latitude - latitude
        val longitudeDelta = other.longitude - longitude
        return latitudeDelta * latitudeDelta + longitudeScaleSquaredAt(latitude) * longitudeDelta * longitudeDelta
    }
}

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

// Helper method for conversion
fun StopTimeWithDetails.toScheduledStopTime(): ScheduledStopTime {
    return ScheduledStopTime(
        tripId = this.tripId,
        departureOffset = parseGtfsOffset(this.departureTime),
        arrivalOffset = parseGtfsOffset(this.arrivalTime),
        sequence = this.stopSequence,
        routeId = this.routeId,
        serviceId = this.serviceId,
        tripHeadsign = this.tripHeadsign,
        routeShortName = this.routeShortName,
        routeLongName = this.routeLongName,
        routeType = when (this.routeType) {
            2, in 400..499 -> TransitMode.TRAIN
            3, in 700..799 -> TransitMode.BUS
            else -> TransitMode.OTHER
        },
        globbedStopId = this.globbedStopId,
        globbedStopName = this.globbedStopName,
        stopId = this.stopId,
        stopName = this.stopName,
        stopLoc = LatLon(this.stopLat, this.stopLon),
        wheelchairBoarding = this.wheelchairBoarding == 1,
        // GTFS pickup/drop-off type 1 is "none"; empty is regular, and 2/3 (phone ahead, ask the
        // driver) still let you on or off.
        pickupAllowed = this.pickupType != 1,
        dropOffAllowed = this.dropOffType != 1,
    )
}



@Immutable
data class GlobbedStopRecord(
    val globbedStopId: String,
    val globbedStopName: String,
    val stopRecords: List<StopRecord>
)

// Helper func for conversions
fun List<StopWithGlobbedInfo>.collateToGlobbedStopRecord(): List<GlobbedStopRecord> {
    if (this.isEmpty()) return emptyList()

    return this.groupBy { it.globbedStopId }.map {
        val globbedStopId = it.value.first().globbedStopId
        val globbedStopName = it.value.first().globbedStopName
        val mappedStopRecords = it.value.map { record ->
            StopRecord(
                stopId = record.stopId,
                stopName = record.stopName ?: return emptyList(),
                stopLoc = LatLon(
                    latitude = record.stopLat ?: return emptyList(),
                    longitude = record.stopLon ?: return emptyList()
                ),
                wheelchairBoarding = record.wheelchairBoarding == 1
            )
        }

        return@map GlobbedStopRecord(
            globbedStopId = globbedStopId,
            globbedStopName = globbedStopName,
            stopRecords = mappedStopRecords
        )
    }
}

@Immutable
data class StopRecord(
    val stopId: String,
    val stopName: String,
    val stopLoc: LatLon,
    val wheelchairBoarding: Boolean
)

// How much shorter a degree of longitude is than one of latitude at [latitude], squared, for ranking by
// distance on the ground with squared differences in degrees (accurate enough at stop-to-stop scale).
private fun longitudeScaleSquaredAt(latitude: Double): Double = cos(Math.toRadians(latitude)).pow(2)

/**
 * The globbed stops of the [physicalStops] physical stops nearest [location], nearest first. Counted in
 * physical stops, so where several platforms share a station fewer globbed stops come back. The real
 * repository and the fake both rank through this, so they can't drift apart.
 */
fun List<GlobbedStopRecord>.closestTo(location: LatLon, physicalStops: Int): List<GlobbedStopRecord> =
    flatMap { glob -> glob.stopRecords.map { stop -> stop to glob } }
        .sortedBy { (stop, _) -> location.squaredDistanceInLatitudeDegreesTo(stop.stopLoc) }
        .take(physicalStops)
        .groupBy({ (_, glob) -> glob.globbedStopId to glob.globbedStopName }, { (stop, _) -> stop })
        .map { (glob, stops) -> GlobbedStopRecord(glob.first, glob.second, stops) }

fun parseGtfsOffset(time: String): Duration {
    val (hours, mins, secs) = time.trim().split(":").map { it.toLong() }
    return Duration.ofHours(hours).plusMinutes(mins).plusSeconds(secs)
}

sealed interface GtfsValidation {
    object Ok : GtfsValidation
    data class Invalid(val reason: String) : GtfsValidation
}

/**
 * Validates the opened [GtfsDatabase] against the schema and key data invariants before the app
 * starts serving departures. Returns [GtfsValidation.Ok] if the DB is trustworthy, or
 * [GtfsValidation.Invalid] with a human-readable reason otherwise.
 *
 * Called once at startup by [ApplicationRepos.startup]; on [GtfsValidation.Invalid] the app shows
 * an error screen and halts rather than crashing mid-use.
 */
internal fun validateGtfsDb(db: GtfsDatabase): GtfsValidation {
    val sqLite = db.openHelper.readableDatabase
    // Check that service_dates exists (produced by the converter; its absence means an old or
    // corrupt DB was loaded).
    val tableExists = sqLite.query(
        "SELECT name FROM sqlite_master WHERE type='table' AND name='service_dates'"
    ).use { it.count > 0 }
    if (!tableExists) return GtfsValidation.Invalid("service_dates table missing — DB is from an old converter build")

    // Key data invariants: core tables must be non-empty.
    for (table in listOf("stops", "routes", "stop_times", "service_dates", "globbed_stops")) {
        val count = sqLite.query("SELECT COUNT(*) FROM $table").use { c ->
            c.moveToFirst(); c.getInt(0)
        }
        if (count == 0) return GtfsValidation.Invalid("$table is empty — DB may be corrupt or incomplete")
    }

    return GtfsValidation.Ok
}

/**
 * Provisions and validates the static GTFS DB at startup. If [validate] already reports
 * [GtfsValidation.Ok] the DB is trusted as-is; otherwise [sync] is run to download the latest
 * release and the DB is re-validated. Returns the final [GtfsValidation] — [GtfsValidation.Ok] to
 * enter the app, or [GtfsValidation.Invalid] to halt to the error screen.
 *
 * This exists because the DB is never bundled: it only arrives via a sync. Validating before that
 * first sync would deadlock the cold-start bootstrap (an empty DB can never become valid).
 */
internal suspend fun bootstrapGtfs(
    validate: () -> GtfsValidation,
    sync: suspend () -> Unit,
): GtfsValidation {
    if (validate() is GtfsValidation.Ok) return GtfsValidation.Ok
    syncKeepingCurrentOnFailure(sync)  // an offline failure folds into the re-validate below
    return validate()
}

/**
 * Runs [sync], keeping the database we have if it fails (offline, GitHub refusing us). Cancellation
 * still propagates, so a cancelled caller stops rather than carrying on as if the sync had failed.
 */
internal suspend fun syncKeepingCurrentOnFailure(sync: suspend () -> Unit) {
    try {
        sync()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w("GtfsSync", "Static DB sync failed; keeping the current one", e)
    }
}

/**
 * Read side of the static GTFS schedule, as consumed by [com.example.learning.TransitInfo].
 * Kept as a plain interface so tests can swap in a state-based fake (see `src/test`).
 */
interface StaticGtfsSource {
    // Goes up each time a sync swaps in a newer database, so readers know to re-query.
    val databaseVersion: StateFlow<Int>

    suspend fun getGlobbedStopById(globbedStopId: String): GlobbedStopRecord?
    suspend fun getGlobbedStopsByName(globbedStopName: String): List<GlobbedStopRecord>
    suspend fun getNClosestStops(location: LatLon, length: Int): List<GlobbedStopRecord>
    suspend fun getScheduledStopTimesByStop(globbedStopRecord: GlobbedStopRecord): List<ScheduledStopTime>
    suspend fun getServiceCalendar(): ServiceCalendar
    suspend fun getStopTimesByTripId(tripId: String, date: LocalDate): List<StopTimesRecord>
    suspend fun syncGtfsDatabase(
        ghOwner: String,
        ghRepo: String,
        force: Boolean = false,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> },
    )
}

class GtfsStaticRepository(
    private val context: Context,
    private val fileRepository: FileRepository,
    private val httpClient: OkHttpClient
) : StaticGtfsSource {
    private val db get() = GtfsDatabase.getInstance(context)
    private val gtfsDao get() = db.gtfsDao()
    private var _serviceCalendar: ServiceCalendar? = null
    private var _allGlobbedStops: List<GlobbedStopRecord>? = null
    override val databaseVersion = MutableStateFlow(0)

    override suspend fun getServiceCalendar(): ServiceCalendar =
        _serviceCalendar ?: run {
            val fmt = DateTimeFormatter.ofPattern("yyyyMMdd")
            gtfsDao.getAllServiceDates()
                .groupBy({ LocalDate.parse(it.date, fmt) }, { it.serviceId })
                .let { byDate -> ServiceCalendar(byDate.mapValues { it.value.toSet() }) }
                .also { _serviceCalendar = it }
        }



    override suspend fun getGlobbedStopById(globbedStopId: String): GlobbedStopRecord? {
        return gtfsDao.getStopsWithGlobbedStops(globbedStopId).collateToGlobbedStopRecord().firstOrNull()
    }

    override suspend fun getGlobbedStopsByName(globbedStopName: String): List<GlobbedStopRecord> {
        return gtfsDao.getStopsByNameWithGlobbedStops(globbedStopName).collateToGlobbedStopRecord()
    }

    override suspend fun getNClosestStops(location: LatLon, length: Int): List<GlobbedStopRecord> =
        allGlobbedStops().closestTo(location, length)

    // Every stop, read once per database and ranked in memory on each location update, rather than a
    // query that sorts the whole table each time. Rows missing a name or position are left out rather
    // than failing the lot.
    private suspend fun allGlobbedStops(): List<GlobbedStopRecord> =
        _allGlobbedStops ?: gtfsDao.getAllStopsWithGlobbedStops()
            .filter { it.stopName != null && it.stopLat != null && it.stopLon != null }
            .collateToGlobbedStopRecord()
            .also { _allGlobbedStops = it }

    override suspend fun getScheduledStopTimesByStop(
        globbedStopRecord: GlobbedStopRecord,
    ): List<ScheduledStopTime> = withContext(Dispatchers.Default) {
        // One row per trip, not per date — dates are stitched on later (see departuresFrom). Query the
        // glob's stops concurrently: a globbed stop can span many physical stops (all a station's
        // platforms, or identical-name duplicates), and Room runs suspend reads on its own executor.
        coroutineScope {
            globbedStopRecord.stopRecords
                .map { async { gtfsDao.getStopTimesWithDetailsByStop(it.stopId) } }
                .awaitAll()
                .flatten()
        }.map { it.toScheduledStopTime() }
    }

    override suspend fun getStopTimesByTripId(tripId: String, date: LocalDate): List<StopTimesRecord> {
        return gtfsDao.getStopTimesWithDetailsByTrip(tripId).map { it.toScheduledStopTime().on(date) }
    }

    /**
     * Check for a newer GTFS database on GitHub Releases and download it if available.
     *
     * Returns `true` if a new DB was downloaded and applied, `false` if already up to date,
     * and throws on network/IO errors.
     */
    override suspend fun syncGtfsDatabase(
        ghOwner: String,
        ghRepo: String,
        force: Boolean,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val tag = "GtfsSync"
        val timestampFile = "timestamp"
        val json = Json { ignoreUnknownKeys = true }
        val localTimestamp = fileRepository.readFile(timestampFile)?.let {
            try { Instant.parse(it) } catch (e: Exception) {
                Log.w(tag, "Could not parse saved timestamp, treating as stale", e)
                null
            }
        }

        Log.d(tag, "Checking for GTFS update (local timestamp: $localTimestamp)")

        // ── Fetch latest release metadata ────────────────────────────
        val request = Request.Builder()
            .url("https://api.github.com/repos/$ghOwner/$ghRepo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()

        val (downloadUrl, remoteTimestamp, sha256) = httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("GitHub API request failed: ${response.code}")
            val body = response.body?.string() ?: error("Empty response from GitHub API")
            val obj = json.parseToJsonElement(body).jsonObject

            val publishedAt = obj["published_at"]?.jsonPrimitive?.content
                ?.let { Instant.parse(it) }
                ?: error("Release missing published_at")

            if (!force && localTimestamp != null && localTimestamp >= publishedAt) {
                Log.d(tag, "Up to date ($localTimestamp >= $publishedAt)")
                return@withContext
            }

            val assets = obj["assets"]?.jsonArray ?: error("Release has no assets")
            val dbAsset = assets
                .map { it.jsonObject }
                .firstOrNull { it["name"]?.jsonPrimitive?.content?.endsWith(".db.gz") == true }
                ?: error("No .db.gz asset found in release")

            val url = dbAsset["browser_download_url"]?.jsonPrimitive?.content
                ?: error("Asset missing download URL")

            val releaseBody = obj["body"]?.jsonPrimitive?.content ?: ""
            val hash = Regex("""SHA-256:\s*`?([a-f0-9]{64})`?""")
                .find(releaseBody)?.groupValues?.get(1)

            Triple(url, publishedAt, hash)
        }

        Log.d(tag, "New version available (published: $remoteTimestamp), downloading...")

        // ── Download ─────────────────────────────────────────────────
        val tempGzName = "gtfs_download.db.gz"
        val tempDbName = "gtfs_download.db"

        try {
            val dlRequest = Request.Builder().url(downloadUrl).build()
            httpClient.newCall(dlRequest).execute().use { response ->
                if (!response.isSuccessful) error("Download failed: ${response.code}")
                val responseBody = response.body ?: error("Empty download body")
                val total = responseBody.contentLength()

                responseBody.byteStream().use { input ->
                    File(fileRepository.directory, tempGzName).outputStream().use { output ->
                        val buf = ByteArray(8192)
                        var bytesRead = 0L
                        var n: Int
                        while (input.read(buf).also { n = it } != -1) {
                            output.write(buf, 0, n)
                            bytesRead += n
                            onProgress(bytesRead, total)
                        }
                    }
                }
            }

            // ── Decompress ───────────────────────────────────────────
            val gzFile = File(fileRepository.directory, tempGzName)
            val dbFile = File(fileRepository.directory, tempDbName)
            GZIPInputStream(gzFile.inputStream()).use { gzIn ->
                dbFile.outputStream().use { out -> gzIn.copyTo(out, 65536) }
            }
            fileRepository.deleteFile(tempGzName)

            // ── Verify SHA-256 ───────────────────────────────────────
            if (sha256 != null) {
                val digest = MessageDigest.getInstance("SHA-256")
                dbFile.inputStream().use { input ->
                    val buf = ByteArray(8192)
                    var n: Int
                    while (input.read(buf).also { n = it } != -1) digest.update(buf, 0, n)
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual != sha256) {
                    error("SHA-256 mismatch: expected $sha256, got $actual")
                }
            }

            // ── Swap into Room ───────────────────────────────────────
            GtfsDatabase.replaceWith(context, dbFile)  // moves dbFile into place

            _serviceCalendar = null
            _allGlobbedStops = null

            // ── Write timestamp only after everything succeeded ──────
            fileRepository.writeFile(timestampFile, remoteTimestamp.toString())
            Log.i(tag, "GTFS DB updated (published: $remoteTimestamp)")
            databaseVersion.update { it + 1 }
        } catch (e: Exception) {
            fileRepository.deleteFile(tempGzName)
            fileRepository.deleteFile(tempDbName)
            throw e
        }

    }
}

class FakeStaticGtfsSource(
    private var globbedStops: List<GlobbedStopRecord> = emptyList(),
    private var scheduledStopTimes: List<ScheduledStopTime> = emptyList(),
    private var calendar: ServiceCalendar = ServiceCalendar(emptyMap()),
) : StaticGtfsSource {
    override val databaseVersion = MutableStateFlow(0)

    // A newer release on GitHub: the world the next sync swaps in.
    private var published: (() -> Unit)? = null

    // No network (or GitHub refusing us): a sync throws, as the real one does on an IO failure.
    private var online = true
    fun goOffline() { online = false }

    fun publish(
        globbedStops: List<GlobbedStopRecord> = this.globbedStops,
        scheduledStopTimes: List<ScheduledStopTime> = this.scheduledStopTimes,
        calendar: ServiceCalendar = this.calendar,
    ) {
        published = {
            this.globbedStops = globbedStops
            this.scheduledStopTimes = scheduledStopTimes
            this.calendar = calendar
        }
    }

    override suspend fun getGlobbedStopById(globbedStopId: String): GlobbedStopRecord? =
        globbedStops.firstOrNull { it.globbedStopId == globbedStopId }

    override suspend fun getGlobbedStopsByName(globbedStopName: String): List<GlobbedStopRecord> =
        globbedStops.filter { it.globbedStopName.contains(globbedStopName) }

    override suspend fun getNClosestStops(location: LatLon, length: Int): List<GlobbedStopRecord> =
        globbedStops.closestTo(location, length)

    override suspend fun getScheduledStopTimesByStop(globbedStopRecord: GlobbedStopRecord): List<ScheduledStopTime> =
        scheduledStopTimes.filter { it.globbedStopId == globbedStopRecord.globbedStopId }

    override suspend fun getServiceCalendar(): ServiceCalendar = calendar

    override suspend fun getStopTimesByTripId(tripId: String, date: LocalDate): List<StopTimesRecord> =
        scheduledStopTimes.filter { it.tripId == tripId }.map { it.on(date) }

    override suspend fun syncGtfsDatabase(
        ghOwner: String,
        ghRepo: String,
        force: Boolean,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit,
    ) {
        if (!online) throw java.io.IOException("offline")
        published?.let {
            it()
            published = null
            databaseVersion.update { version -> version + 1 }
        }
    }
}
