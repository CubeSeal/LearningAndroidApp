package com.example.learning.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

// ═════════════════════════════════════════════════════════════════════
// Entities
// ═════════════════════════════════════════════════════════════════════

@Entity(tableName = "agency")
data class AgencyEntity(
    @PrimaryKey @ColumnInfo(name = "agency_id") val agencyId: String,
    @ColumnInfo(name = "agency_name") val agencyName: String,
    @ColumnInfo(name = "agency_url") val agencyUrl: String,
    @ColumnInfo(name = "agency_timezone") val agencyTimezone: String,
    @ColumnInfo(name = "agency_lang") val agencyLang: String?,
    @ColumnInfo(name = "agency_phone") val agencyPhone: String?,
)

@Entity(
    tableName = "routes",
    indices = [Index("agency_id")],
    foreignKeys = [ForeignKey(
        entity = AgencyEntity::class,
        parentColumns = ["agency_id"],
        childColumns = ["agency_id"]
    )],
)
data class RouteEntity(
    @PrimaryKey @ColumnInfo(name = "route_id") val routeId: String,
    @ColumnInfo(name = "agency_id") val agencyId: String?,
    @ColumnInfo(name = "route_short_name") val routeShortName: String?,
    @ColumnInfo(name = "route_long_name") val routeLongName: String?,
    @ColumnInfo(name = "route_desc") val routeDesc: String?,
    @ColumnInfo(name = "route_type") val routeType: Int,
    @ColumnInfo(name = "route_url") val routeUrl: String?,
    @ColumnInfo(name = "route_color") val routeColor: String?,
    @ColumnInfo(name = "route_text_color") val routeTextColor: String?,
)

@Entity(
    tableName = "trips",
    indices = [Index("route_id"), Index("service_id")],
    foreignKeys = [ForeignKey(
        entity = RouteEntity::class,
        parentColumns = ["route_id"],
        childColumns = ["route_id"]
    )],
)
data class TripEntity(
    @PrimaryKey @ColumnInfo(name = "trip_id") val tripId: String,
    @ColumnInfo(name = "route_id") val routeId: String,
    @ColumnInfo(name = "service_id") val serviceId: String,
    @ColumnInfo(name = "trip_headsign") val tripHeadsign: String?,
    @ColumnInfo(name = "trip_short_name") val tripShortName: String?,
    @ColumnInfo(name = "direction_id") val directionId: Int?,
    @ColumnInfo(name = "block_id") val blockId: String?,
    @ColumnInfo(name = "shape_id") val shapeId: String?,
    @ColumnInfo(name = "wheelchair_accessible") val wheelchairAccessible: Int?,
)

@Entity(tableName = "stops", indices = [Index("parent_station"), Index("stop_name")])
data class StopEntity(
    @PrimaryKey @ColumnInfo(name = "stop_id") val stopId: String,
    @ColumnInfo(name = "stop_code") val stopCode: String?,
    @ColumnInfo(name = "stop_name") val stopName: String?,
    @ColumnInfo(name = "stop_desc") val stopDesc: String?,
    @ColumnInfo(name = "stop_lat") val stopLat: Double?,
    @ColumnInfo(name = "stop_lon") val stopLon: Double?,
    @ColumnInfo(name = "zone_id") val zoneId: String?,
    @ColumnInfo(name = "stop_url") val stopUrl: String?,
    @ColumnInfo(name = "location_type") val locationType: Int?,
    @ColumnInfo(name = "parent_station") val parentStation: String?,
    @ColumnInfo(name = "stop_timezone") val stopTimezone: String?,
    @ColumnInfo(name = "wheelchair_boarding") val wheelchairBoarding: Int?,
    @ColumnInfo(name = "platform_code") val platformCode: String?,
)

@Entity(
    tableName = "stop_times",
    primaryKeys = ["trip_id", "stop_sequence"],
    indices = [Index("stop_id"), Index("trip_id"), Index("departure_time")],
    foreignKeys = [
        ForeignKey(
            entity = TripEntity::class,
            parentColumns = ["trip_id"],
            childColumns = ["trip_id"]
        ),
        ForeignKey(
            entity = StopEntity::class,
            parentColumns = ["stop_id"],
            childColumns = ["stop_id"]
        ),
    ],
)
data class StopTimeEntity(
    @ColumnInfo(name = "trip_id") val tripId: String,
    @ColumnInfo(name = "arrival_time") val arrivalTime: String?,
    @ColumnInfo(name = "departure_time") val departureTime: String?,
    @ColumnInfo(name = "stop_id") val stopId: String,
    @ColumnInfo(name = "stop_sequence") val stopSequence: Int,
    @ColumnInfo(name = "stop_headsign") val stopHeadsign: String?,
    @ColumnInfo(name = "pickup_type") val pickupType: Int?,
    @ColumnInfo(name = "drop_off_type") val dropOffType: Int?,
    @ColumnInfo(name = "shape_dist_traveled") val shapeDistTraveled: Double?,
    @ColumnInfo(name = "timepoint") val timepoint: Int?,
)

@Entity(
    tableName = "globbed_stops",
    primaryKeys = ["globbed_stop_id", "stop_id"],
    indices = [Index("stop_id"), Index("globbed_stop_id"), Index("globbed_stop_name")],
    foreignKeys = [
        ForeignKey(
            entity = StopEntity::class,
            parentColumns = ["stop_id"],
            childColumns = ["stop_id"]
        )
    ],
)
data class GlobbedStopEntity(
    @ColumnInfo(name = "globbed_stop_id") val globbedStopId: String,
    @ColumnInfo(name = "globbed_stop_name") val globbedStopName: String,
    @ColumnInfo(name = "stop_id") val stopId: String,
)

@Entity(tableName = "service_dates", primaryKeys = ["service_id", "date"])
data class ServiceDateEntity(
    @ColumnInfo(name = "service_id") val serviceId: String,
    @ColumnInfo(name = "date") val date: String,
)

data class StopWithGlobbedInfo(
    val stopId: String,
    val stopCode: String?,
    val stopName: String?,
    val stopDesc: String?,
    val stopLat: Double?,
    val stopLon: Double?,
    val zoneId: String?,
    val stopUrl: String?,
    val locationType: Int?,
    val parentStation: String?,
    val stopTimezone: String?,
    val wheelchairBoarding: Int?,
    val platformCode: String?,
    val globbedStopId: String,
    val globbedStopName: String
)

data class StopTimeWithDetails(
    val tripId: String,
    val departureTime: String,
    val arrivalTime: String,
    val stopSequence: Int,
    val routeId: String,
    val serviceId: String,
    val tripHeadsign: String?,
    val routeShortName: String?,
    val routeLongName: String,
    val routeType: Int,
    val globbedStopName: String,
    val globbedStopId: String,
    val stopId: String,
    val stopName: String,
    val stopLat: Double,
    val stopLon: Double,
    val wheelchairBoarding: Int,
    val pickupType: Int? = null,
    val dropOffType: Int? = null,
)

// ═════════════════════════════════════════════════════════════════════
// DAO
// ═════════════════════════════════════════════════════════════════════

@Dao
interface GtfsDao {

    // ── Stops ──────────────────────────────────────────────

    @Query("SELECT * FROM stops WHERE stop_id = :stopId")
    suspend fun getStop(stopId: String): StopEntity?

    @Query("SELECT * FROM stops WHERE stop_name LIKE '%' || :query || '%' LIMIT :limit")
    suspend fun searchStops(query: String, limit: Int = 30): List<StopEntity>

    @Query(
        """
        SELECT * FROM stops
        WHERE stop_lat BETWEEN :minLat AND :maxLat
          AND stop_lon BETWEEN :minLon AND :maxLon
          AND (location_type IS NULL OR location_type = 0)
    """
    )
    suspend fun getStopsInBounds(
        minLat: Double, maxLat: Double, minLon: Double, maxLon: Double,
    ): List<StopEntity>

    @Query("SELECT * FROM stops WHERE parent_station = :parentId")
    suspend fun getChildStops(parentId: String): List<StopEntity>

    @Query("SELECT * FROM stops")
    suspend fun getAllStops(): List<StopEntity>

    @Query(
        """
    SELECT *
    FROM stops
    ORDER BY ((stop_lat - :userLat) * (stop_lat - :userLat) + (stop_lon - :userLon) * (stop_lon - :userLon)) ASC LIMIT :limit
"""
    )
    suspend fun getNearestStops(userLat: Double, userLon: Double, limit: Int): List<StopEntity>

    @Query(
        """
    SELECT *
    FROM stops
    WHERE stop_name LIKE '%' || :stopName || '%' COLLATE NOCASE
    """
    )
    suspend fun getStopsByName(stopName: String): List<StopEntity>

    // ── Departures ─────────────────────────────────────────

    @Query(
        """
        SELECT st.* FROM stop_times st
        INNER JOIN trips t ON st.trip_id = t.trip_id
        WHERE st.stop_id = :stopId
          AND st.departure_time >= :afterTime
          AND st.departure_time < :beforeTime
        ORDER BY st.departure_time ASC
        LIMIT :limit
    """
    )
    suspend fun getDepartures(
        stopId: String, afterTime: String,
        beforeTime: String = "28:00:00", limit: Int = 50,
    ): List<StopTimeEntity>

    // ── Routes ─────────────────────────────────────────────

    @Query("SELECT * FROM routes WHERE route_id = :routeId")
    suspend fun getRoute(routeId: String): RouteEntity?

    @Query(
        """
        SELECT DISTINCT r.* FROM routes r
        INNER JOIN trips t ON r.route_id = t.route_id
        INNER JOIN stop_times st ON t.trip_id = st.trip_id
        WHERE st.stop_id = :stopId
    """
    )
    suspend fun getRoutesForStop(stopId: String): List<RouteEntity>

    // ── Trips ──────────────────────────────────────────────

    @Query("SELECT * FROM trips WHERE trip_id = :tripId")
    suspend fun getTrip(tripId: String): TripEntity?

    @Query("SELECT * FROM stop_times WHERE trip_id = :tripId ORDER BY stop_sequence ASC")
    suspend fun getStopTimesForTrip(tripId: String): List<StopTimeEntity>

    @Query("SELECT * FROM stop_times WHERE stop_id = :stopId ORDER BY stop_sequence ASC")
    suspend fun getStopTimesForStop(stopId: String): List<StopTimeEntity>

    // ── Service dates ──────────────────────────────────────

    @Query("SELECT * FROM service_dates")
    suspend fun getAllServiceDates(): List<ServiceDateEntity>

    // ── Metadata ───────────────────────────────────────────

    @Query("SELECT COUNT(*) FROM stops")
    suspend fun countStops(): Int

    @Query("SELECT COUNT(*) FROM stop_times")
    suspend fun countStopTimes(): Int

    // ── Convoluted joins ───────────────────────────────────────────
    @Query(
        """
    SELECT 
        st.trip_id        AS tripId,
        st.departure_time AS departureTime,
        st.arrival_time   AS arrivalTime,
        st.stop_sequence  AS stopSequence,
        t.route_id        AS routeId,
        t.service_id      AS serviceId,
        t.trip_headsign   AS tripHeadsign,
        r.route_short_name AS routeShortName,
        r.route_long_name  AS routeLongName,
        r.route_type       AS routeType,
        COALESCE(g.globbed_stop_id, s.stop_id) as globbedStopId,
        COALESCE(g.globbed_stop_Name, s.stop_name) as globbedStopName,
        s.stop_id AS stopId,
        s.stop_name AS stopName,
        s.stop_lat AS stopLat,
        s.stop_lon AS stopLon,
        s.wheelchair_boarding AS wheelchairBoarding,
        st.pickup_type    AS pickupType,
        st.drop_off_type  AS dropOffType
    FROM stop_times st
    JOIN trips t ON st.trip_id = t.trip_id
    JOIN routes r ON t.route_id = r.route_id
    JOIN stops s ON st.stop_id = s.stop_id
    LEFT JOIN globbed_stops as g ON st.stop_id = g.stop_id
    WHERE st.stop_id = :stopId
"""
    )
    suspend fun getStopTimesWithDetailsByStop(stopId: String): List<StopTimeWithDetails>

    @Query(
        """
    SELECT 
        st.trip_id        AS tripId,
        st.departure_time AS departureTime,
        st.arrival_time   AS arrivalTime,
        st.stop_sequence  AS stopSequence,
        t.route_id        AS routeId,
        t.service_id      AS serviceId,
        t.trip_headsign   AS tripHeadsign,
        r.route_short_name AS routeShortName,
        r.route_long_name  AS routeLongName,
        r.route_type       AS routeType,
        COALESCE(g.globbed_stop_id, s.stop_id) as globbedStopId,
        COALESCE(g.globbed_stop_Name, s.stop_name) as globbedStopName,
        s.stop_id AS stopId,
        s.stop_name AS stopName,
        s.stop_lat AS stopLat,
        s.stop_lon AS stopLon,
        s.wheelchair_boarding AS wheelchairBoarding,
        st.pickup_type    AS pickupType,
        st.drop_off_type  AS dropOffType
    FROM stop_times st
    JOIN trips t ON st.trip_id = t.trip_id
    JOIN routes r ON t.route_id = r.route_id
    JOIN stops s ON st.stop_id = s.stop_id
    LEFT JOIN globbed_stops as g ON st.stop_id = g.stop_id
    WHERE st.trip_id = :tripId
"""
    )
    suspend fun getStopTimesWithDetailsByTrip(tripId: String): List<StopTimeWithDetails>

    // ── Globbed Stops ──────────────────────────────────────────────

    @Query(
        """
        SELECT
            A.stop_id as stopId,
            A.stop_code as stopCode,
            A.stop_name as stopName,
            A.stop_desc as stopDesc,
            A.stop_lat as stopLat,
            A.stop_lon as stopLon,
            A.zone_id as zoneId,
            A.stop_url as stopUrl,
            A.location_type as locationType,
            A.parent_station as parentStation,
            A.stop_timezone as stopTimezone,
            A.wheelchair_boarding as wheelchairBoarding,
            A.platform_code as platformCode,
            COALESCE(B.globbed_stop_id, A.stop_id) as globbedStopId,
            COALESCE(B.globbed_stop_name, A.stop_name) as globbedStopName
        FROM stops A
        LEFT JOIN globbed_stops B ON A.stop_id = B.stop_id
        WHERE globbedStopId = :globbedStopId
       """)
    suspend fun getStopsWithGlobbedStops(globbedStopId: String): List<StopWithGlobbedInfo>

    @Query(
        """
        SELECT
            A.stop_id as stopId,
            A.stop_code as stopCode,
            A.stop_name as stopName,
            A.stop_desc as stopDesc,
            A.stop_lat as stopLat,
            A.stop_lon as stopLon,
            A.zone_id as zoneId,
            A.stop_url as stopUrl,
            A.location_type as locationType,
            A.parent_station as parentStation,
            A.stop_timezone as stopTimezone,
            A.wheelchair_boarding as wheelchairBoarding,
            A.platform_code as platformCode,
            COALESCE(B.globbed_stop_id, A.stop_id) as globbedStopId,
            COALESCE(B.globbed_stop_name, A.stop_name) as globbedStopName
        FROM stops A
        LEFT JOIN globbed_stops B ON A.stop_id = B.stop_id
        WHERE globbed_stop_name LIKE '%' || :query || '%' LIMIT :limit
        """)
    suspend fun searchStopsWithGlobbedStops(query: String, limit: Int = 30): List<StopWithGlobbedInfo>

    @Query(
        """
            SELECT
            A.stop_id as stopId,
            A.stop_code as stopCode,
            A.stop_name as stopName,
            A.stop_desc as stopDesc,
            A.stop_lat as stopLat,
            A.stop_lon as stopLon,
            A.zone_id as zoneId,
            A.stop_url as stopUrl,
            A.location_type as locationType,
            A.parent_station as parentStation,
            A.stop_timezone as stopTimezone,
            A.wheelchair_boarding as wheelchairBoarding,
            A.platform_code as platformCode,
            COALESCE(B.globbed_stop_id, A.stop_id) as globbedStopId,
            COALESCE(B.globbed_stop_name, A.stop_name) as globbedStopName
            FROM stops A
            LEFT JOIN globbed_stops B ON A.stop_id = B.stop_id
        """)
    suspend fun getAllStopsWithGlobbedStops(): List<StopWithGlobbedInfo>

    @Query(
        """
    SELECT
        A.stop_id as stopId,
        A.stop_code as stopCode,
        A.stop_name as stopName,
        A.stop_desc as stopDesc,
        A.stop_lat as stopLat,
        A.stop_lon as stopLon,
        A.zone_id as zoneId,
        A.stop_url as stopUrl,
        A.location_type as locationType,
        A.parent_station as parentStation,
        A.stop_timezone as stopTimezone,
        A.wheelchair_boarding as wheelchairBoarding,
        A.platform_code as platformCode,
        COALESCE(B.globbed_stop_id, A.stop_id) as globbedStopId,
        COALESCE(B.globbed_stop_name, A.stop_name) as globbedStopName
    FROM stops A
    LEFT JOIN globbed_stops B ON A.stop_id = B.stop_id
    ORDER BY ((stop_lat - :userLat) * (stop_lat - :userLat) + (stop_lon - :userLon) * (stop_lon - :userLon)) ASC
    LIMIT :limit
"""
    )
    suspend fun getNearestStopsWithGlobbedStops(userLat: Double, userLon: Double, limit: Int): List<StopWithGlobbedInfo>

    @Query(
        """
    SELECT
        A.stop_id as stopId,
        A.stop_code as stopCode,
        A.stop_name as stopName,
        A.stop_desc as stopDesc,
        A.stop_lat as stopLat,
        A.stop_lon as stopLon,
        A.zone_id as zoneId,
        A.stop_url as stopUrl,
        A.location_type as locationType,
        A.parent_station as parentStation,
        A.stop_timezone as stopTimezone,
        A.wheelchair_boarding as wheelchairBoarding,
        A.platform_code as platformCode,
        COALESCE(B.globbed_stop_id, A.stop_id) as globbedStopId,
        COALESCE(B.globbed_stop_name, A.stop_name) as globbedStopName
    FROM stops A
    LEFT JOIN globbed_stops B ON A.stop_id = B.stop_id
    WHERE globbedStopName LIKE '%' || :globbedStopName || '%' COLLATE NOCASE
    """
    )
    suspend fun getStopsByNameWithGlobbedStops(globbedStopName: String): List<StopWithGlobbedInfo>
}

// ═════════════════════════════════════════════════════════════════════
// Database
// ═════════════════════════════════════════════════════════════════════

@Database(
    entities = [
        AgencyEntity::class, RouteEntity::class, TripEntity::class,
        StopEntity::class, StopTimeEntity::class, GlobbedStopEntity::class,
        ServiceDateEntity::class
    ],
    version = 3,
    exportSchema = true,
)
internal abstract class GtfsDatabase : RoomDatabase() {
    abstract fun gtfsDao(): GtfsDao

    /**
     * Each database is its own numbered file in `files/gtfs/`, so a swap opens the new one beside
     * the old rather than deleting a file an open instance is still reading, and only one copy is
     * kept once the old one closes.
     */
    companion object {
        private const val DIRECTORY = "gtfs"
        private val FILE_NAME = Regex("""gtfs-(\d+)\.db""")
        // From before numbered files: the download, and Room's own copy of it in databases/.
        private const val LEGACY_DOWNLOAD = "gtfs_downloaded.db"
        private const val LEGACY_ROOM_COPY = "gtfs.db"

        @Volatile
        private var instance: GtfsDatabase? = null

        private val closingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun getInstance(context: Context): GtfsDatabase =
            instance ?: synchronized(this) {
                instance ?: open(context, newestFileRemovingOthers(context)).also { instance = it }
            }

        /**
         * Swap in [newDbFile]: moved, not copied, beside the current database and opened before any
         * reader is pointed at it. The old one is closed and deleted only after [closeOldAfter], so a
         * read already under way on it can finish; that happens in the background, and the returned
         * job is it, so the caller (a refresh) needn't wait it out.
         */
        suspend fun replaceWith(context: Context, newDbFile: File, closeOldAfter: Duration = 10.seconds): Job {
            val new = withContext(Dispatchers.IO) {
                val target = numberedFile(context, (numberedFiles(context).maxOfOrNull { it.first } ?: 0) + 1)
                if (!newDbFile.renameTo(target)) {
                    newDbFile.copyTo(target)
                    newDbFile.delete()
                }
                open(context, target)
            }
            val old = synchronized(this) { instance.also { instance = new } }
            return closingScope.launch {
                if (old == null) return@launch
                delay(closeOldAfter)
                closeAndDelete(old)
            }
        }

        private fun open(context: Context, file: File): GtfsDatabase =
            Room.databaseBuilder(context, GtfsDatabase::class.java, file.absolutePath)
                .fallbackToDestructiveMigration(false)
                .build()

        private fun closeAndDelete(db: GtfsDatabase) {
            val file = db.openHelper.databaseName?.let(::File)
            db.close()
            file?.let { SQLiteDatabase.deleteDatabase(it) }  // with its -wal, -shm and -journal
        }

        private fun directory(context: Context) = File(context.filesDir, DIRECTORY).apply { mkdirs() }

        private fun numberedFile(context: Context, number: Long) = File(directory(context), "gtfs-$number.db")

        private fun numberedFiles(context: Context): List<Pair<Long, File>> =
            directory(context).listFiles().orEmpty().mapNotNull { file ->
                FILE_NAME.matchEntire(file.name)?.let { it.groupValues[1].toLong() to file }
            }

        // At startup nothing holds an older file, so any left (the process died mid-swap) go now.
        // An install from before numbered files brings its download in as the first.
        private fun newestFileRemovingOthers(context: Context): File {
            File(context.filesDir, LEGACY_DOWNLOAD).takeIf { it.exists() }
                ?.renameTo(numberedFile(context, 1))
            context.deleteDatabase(LEGACY_ROOM_COPY)

            val files = numberedFiles(context).sortedBy { it.first }.map { it.second }
            files.dropLast(1).forEach { SQLiteDatabase.deleteDatabase(it) }
            return files.lastOrNull() ?: numberedFile(context, 1)
        }
    }
}
