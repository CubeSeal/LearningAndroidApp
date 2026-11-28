package com.example.learning

import android.app.Application
import android.content.Context
import com.example.learning.db.GtfsDatabase
import com.example.learning.repos.AppForegroundSource
import com.example.learning.repos.ClockSource
import com.example.learning.repos.FakeAppForegroundSource
import com.example.learning.repos.FakeFileRepository
import com.example.learning.repos.FakeLocationSource
import com.example.learning.repos.FakeRealtimeSource
import com.example.learning.repos.FakeSettingsSource
import com.example.learning.repos.FakeStaticGtfsSource
import com.example.learning.repos.FileRepository
import com.example.learning.repos.FileSource
import com.example.learning.repos.GTFS_GH_OWNER
import com.example.learning.repos.GTFS_GH_REPO
import com.example.learning.repos.GtfsRealtimeRepository
import com.example.learning.repos.GtfsStaticRepository
import com.example.learning.repos.GtfsValidation
import com.example.learning.repos.LocationRepository
import com.example.learning.repos.LocationSource
import com.example.learning.repos.ProcessLifecycleForegroundSource
import com.example.learning.repos.RealtimeGtfsSource
import com.example.learning.repos.SettingsRepository
import com.example.learning.repos.SettingsSource
import com.example.learning.repos.StaticGtfsSource
import com.example.learning.repos.SystemClockSource
import com.example.learning.repos.bootstrapGtfs
import com.example.learning.repos.validateGtfsDb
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