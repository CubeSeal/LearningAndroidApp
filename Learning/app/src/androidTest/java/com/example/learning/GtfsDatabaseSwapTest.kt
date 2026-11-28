package com.example.learning

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.learning.db.GtfsDatabase
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.time.Duration.Companion.seconds

/**
 * A sync swaps a freshly downloaded database in under the running app. Reads must move to the new
 * one, a read already under way on the old one must still finish, and the phone must not end up
 * holding two copies of a database tens of megabytes big.
 */
@RunWith(AndroidJUnit4::class)
class GtfsDatabaseSwapTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    // What a sync downloads: a whole database, here holding a single stop named [stopName].
    private fun downloadedDatabaseWithStop(stopName: String): File {
        val file = File(context.cacheDir, "downloaded-$stopName.db").apply { delete() }
        val db = Room.databaseBuilder(context, GtfsDatabase::class.java, file.absolutePath).build()
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO stops (stop_id, stop_name, stop_lat, stop_lon) VALUES ('S1', '$stopName', -33.86, 151.20)"
        )
        db.close()
        return file
    }

    private suspend fun GtfsDatabase.stopName() = gtfsDao().getStopsWithGlobbedStops("S1").single().stopName

    // Every SQLite database the app keeps, wherever it keeps it.
    private fun databasesOnDisk() = (context.filesDir.walk() + context.getDatabasePath("x").parentFile!!.walk())
        .filter { it.isFile && it.name.endsWith(".db") }
        .toList()

    @Test
    fun readsAfterASwapSeeTheNewDatabase() = runTest {
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("Old"), closeOldAfter = 0.seconds).join()
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("New"), closeOldAfter = 0.seconds).join()

        assertEquals("New", GtfsDatabase.getInstance(context).stopName())
    }

    @Test
    fun aReadAlreadyUnderWayOnTheOldDatabaseStillAnswers() = runTest {
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("Old"), closeOldAfter = 0.seconds).join()
        val old = GtfsDatabase.getInstance(context)

        val closingOld = GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("New"), closeOldAfter = 2.seconds)

        assertEquals("Old", old.stopName())
        closingOld.join()
    }

    @Test
    fun aSwapLeavesOneCopyOfTheDatabaseOnDisk() = runTest {
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("Old"), closeOldAfter = 0.seconds).join()
        GtfsDatabase.replaceWith(context, downloadedDatabaseWithStop("New"), closeOldAfter = 0.seconds).join()
        GtfsDatabase.getInstance(context).stopName()

        assertEquals(databasesOnDisk().joinToString { it.path }, 1, databasesOnDisk().size)
    }
}
