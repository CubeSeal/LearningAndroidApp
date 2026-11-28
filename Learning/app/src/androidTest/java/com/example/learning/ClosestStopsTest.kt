package com.example.learning

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.learning.db.GtfsDatabase
import com.example.learning.repos.FileRepository
import com.example.learning.repos.GtfsStaticRepository
import com.example.learning.repos.LatLon
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class ClosestStopsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val sydney = LatLon(-33.87, 151.20)

    // A degree of longitude is shorter than a degree of latitude away from the equator — at Sydney,
    // about 92 km against 111 km. So 0.011° east (~1.02 km) is nearer than 0.010° north (~1.11 km),
    // though it's further in raw degrees.
    @Test
    fun theClosestStopIsClosestOnTheGround() = runTest {
        GtfsDatabase.replaceWith(
            context,
            context.downloadedDatabaseWithStops(
                "North" to LatLon(sydney.latitude + 0.010, sydney.longitude),
                "East" to LatLon(sydney.latitude, sydney.longitude + 0.011),
            ),
            closeOldAfter = 0.seconds,
        ).join()
        val repository = GtfsStaticRepository(context, FileRepository(context, "closest-stops-test"), OkHttpClient())

        assertEquals("East", repository.getNClosestStops(sydney, 1).single().globbedStopName)
    }
}
