package com.example.learning

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.learning.db.GtfsDatabase
import com.example.learning.repos.LatLon
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.seconds

/**
 * A sync swaps a freshly downloaded database in under the running app. Reads must move to the new
 * one, a read already under way on the old one must still finish, and the phone must not end up
 * holding two copies of a database tens of megabytes big.
 */
@RunWith(AndroidJUnit4::class)
class GtfsDatabaseSwapTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun downloadedDatabaseWithStop(stopId: String) = context.downloadedDatabaseWithStops(stopId to LatLon(-33.87, 151.20))

    // Every stop matches the empty name, so this is the database's one stop.
    private suspend fun GtfsDatabase.onlyStopName() = gtfsDao().getStopsByNameWithGlobbedStops("").single().stopName

    // Every SQLite database the app keeps, wherever it keeps it.
    private fun databasesOnDisk() = (context.filesDir.walk() + context.getDatabasePath("x").parentFile!!.walk())
        .filter { it.isFile && it.name.endsWith(".db") }
        .toList()

    @Test
    fun readsAfterASwapSeeTheNewDatabase() = runTest {
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("Old"), closeOldAfter = 0.seconds).join()
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("New"), closeOldAfter = 0.seconds).join()

        assertEquals("New", GtfsDatabase.getInstance(context).onlyStopName())
    }

    @Test
    fun aReadAlreadyUnderWayOnTheOldDatabaseStillAnswers() = runTest {
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("Old"), closeOldAfter = 0.seconds).join()
        val old = GtfsDatabase.getInstance(context)

        val closingOld = GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("New"), closeOldAfter = 2.seconds)

        assertEquals("Old", old.onlyStopName())
        closingOld.join()
    }

    @Test
    fun aSwapLeavesOneCopyOfTheDatabaseOnDisk() = runTest {
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("Old"), closeOldAfter = 0.seconds).join()
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("New"), closeOldAfter = 0.seconds).join()
        GtfsDatabase.getInstance(context).onlyStopName()

        assertEquals(databasesOnDisk().joinToString { it.path }, 1, databasesOnDisk().size)
    }
}
