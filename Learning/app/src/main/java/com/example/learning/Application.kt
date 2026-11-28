package com.example.learning

import android.app.Application
import android.content.Context
import com.example.learning.gtfsdb.FakeStaticGtfsSource
import com.example.learning.gtfsdb.GTFS_GH_OWNER
import com.example.learning.gtfsdb.GTFS_GH_REPO
import com.example.learning.gtfsdb.GtfsDatabase
import com.example.learning.gtfsdb.GtfsStaticRepository
import com.example.learning.gtfsdb.GtfsValidation
import com.example.learning.gtfsdb.StaticGtfsSource
import com.example.learning.gtfsdb.bootstrapGtfs
import com.example.learning.gtfsdb.validateGtfsDb
import com.example.learning.platform.AppForegroundSource
import com.example.learning.platform.ClockSource
import com.example.learning.platform.FakeAppForegroundSource
import com.example.learning.platform.FakeFileRepository
import com.example.learning.platform.FakeLocationSource
import com.example.learning.platform.FileRepository
import com.example.learning.platform.FileSource
import com.example.learning.platform.LocationRepository
import com.example.learning.platform.LocationSource
import com.example.learning.platform.ProcessLifecycleForegroundSource
import com.example.learning.platform.SystemClockSource
import com.example.learning.realtime.FakeRealtimeSource
import com.example.learning.realtime.GtfsRealtimeRepository
import com.example.learning.realtime.RealtimeGtfsSource
import com.example.learning.settings.FakeSettingsSource
import com.example.learning.settings.SettingsRepository
import com.example.learning.settings.SettingsSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

// Basic Interface Container for Application Repos
interface AppContainer {
    val fileRepository: FileSource
    val locationRepo: LocationSource
    val settingsRepo: SettingsSource
    val gtfsRealtimeRepository: RealtimeGtfsSource
    val gtfsStaticRepository: StaticGtfsSource
    val clock: ClockSource
    val appForeground: AppForegroundSource
    val transitInfo: TransitInfo
    val startup: AppStartup
}

class ApplicationRepos(private val applicationContext: Context) : AppContainer {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val httpClient = OkHttpClient()

    override val locationRepo = LocationRepository(applicationContext, applicationScope)
    override val fileRepository = FileRepository(applicationContext, "busStops")
    override val settingsRepo = SettingsRepository(applicationContext)
    override val gtfsRealtimeRepository = GtfsRealtimeRepository(httpClient = httpClient)
    override val gtfsStaticRepository =  GtfsStaticRepository(applicationContext, fileRepository, httpClient)
    override val clock = SystemClockSource()
    override val appForeground = ProcessLifecycleForegroundSource()

    override val transitInfo by lazy {
        TransitInfo(
            gtfsStaticRepository = gtfsStaticRepository,
            gtfsRealtimeRepository = gtfsRealtimeRepository,
            locationRepo = locationRepo,
            settingsRepo = settingsRepo,
            clock = clock,
            appForeground = appForeground,
            scope = applicationScope
        )
    }

    // Provision then validate: the DB is never bundled, so on a missing/invalid DB we force-download
    // the latest release before validating. Validating first would deadlock the cold-start bootstrap
    // (an empty DB can never become valid without a sync).
    override val startup = AppStartup(locationRepo, applicationScope) {
        bootstrapGtfs(
            validate = { validateGtfsDb(GtfsDatabase.getInstance(applicationContext)) },
            sync = {
                gtfsStaticRepository.syncGtfsDatabase(
                    ghOwner = GTFS_GH_OWNER,
                    ghRepo = GTFS_GH_REPO,
                    force = true,
                )
            },
        )
    }
}

class FakeAppContainer(
    override val gtfsStaticRepository: StaticGtfsSource = FakeStaticGtfsSource(),
    override val locationRepo: LocationSource = FakeLocationSource(),
    override val gtfsRealtimeRepository: RealtimeGtfsSource = FakeRealtimeSource(),
    override val settingsRepo: SettingsSource = FakeSettingsSource(),
    override val fileRepository: FileSource = FakeFileRepository(emptyMap(), "fileDirectory"),
    // Real time even here: a smoke-tested UI should still tick over.
    override val clock: ClockSource = SystemClockSource(),
    override val appForeground: AppForegroundSource = FakeAppForegroundSource(),
    // What starting up does: loads at once by default; return Invalid to see the error screen, or
    // suspend forever (awaitCancellation) to see the loading one.
    bootstrap: suspend () -> GtfsValidation = { GtfsValidation.Ok },
) : AppContainer {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val startup = AppStartup(locationRepo, applicationScope, bootstrap)
    override val transitInfo by lazy {
        TransitInfo(
            gtfsStaticRepository,
            gtfsRealtimeRepository,
            locationRepo,
            settingsRepo,
            clock,
            appForeground,
            applicationScope
        )
    }
}

open class LearningApplication : Application() {
    // This holds the data layer
    lateinit var repos: AppContainer

    override fun onCreate() {
        super.onCreate()
        // Initialise the App repos with the production instance.
        repos = ApplicationRepos(this)
    }
}