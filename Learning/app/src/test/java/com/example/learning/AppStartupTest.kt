package com.example.learning

import com.example.learning.gtfsdb.GtfsValidation
import com.example.learning.platform.FakeLocationSource
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppStartupTest {
    private fun TestScope.appStartup(
        location: FakeLocationSource = FakeLocationSource(),
        bootstrap: suspend () -> GtfsValidation,
    ) = AppStartup(location, backgroundScope, bootstrap)

    // A rotation recreates MainActivity, which starts the app again: the DB bootstrap (maybe a
    // full download) must not run twice.
    @Test
    fun `starting again bootstraps once`() = runTest {
        var bootstraps = 0
        val startup = appStartup { bootstraps++; GtfsValidation.Ok }

        startup.start(locationGranted = true)
        startup.start(locationGranted = true)
        testScheduler.runCurrent()

        assertEquals(1, bootstraps)
        assertTrue(startup.loaded.value)
    }

    // Search still works without location, so denying it mustn't close the app.
    @Test
    fun `denying location still loads the app, without location`() = runTest {
        val location = FakeLocationSource()
        val startup = appStartup(location) { GtfsValidation.Ok }

        startup.start(locationGranted = false)
        testScheduler.runCurrent()

        assertTrue(startup.loaded.value)
        assertFalse(location.hasPermission.value)
    }

    @Test
    fun `granting location hands the permission to the location source`() = runTest {
        val location = FakeLocationSource()
        val startup = appStartup(location) { GtfsValidation.Ok }

        startup.start(locationGranted = true)

        assertTrue(location.hasPermission.value)
    }

    @Test
    fun `a database that can't be provisioned shows the error instead of loading`() = runTest {
        val startup = appStartup { GtfsValidation.Invalid("stops is empty") }

        startup.start(locationGranted = true)
        testScheduler.runCurrent()

        assertFalse(startup.loaded.value)
        assertEquals("stops is empty", startup.loadError.value)
    }

    @Test
    fun `nothing is loaded before start`() = runTest {
        val startup = appStartup { GtfsValidation.Ok }

        assertFalse(startup.loaded.value)
        assertNull(startup.loadError.value)
    }
}
