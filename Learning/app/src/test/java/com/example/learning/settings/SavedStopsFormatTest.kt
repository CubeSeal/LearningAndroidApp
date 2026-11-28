package com.example.learning.settings

import com.example.learning.departures.TransitMode
import com.example.learning.filters.TransitFilterOptions
import com.example.learning.savedstops.SavedStopEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class SavedStopsFormatTest {
    // Exactly what the app wrote to the settings store before its packages were reorganised. Users'
    // phones hold this; moving or renaming the filter classes must not stop it loading.
    private val writtenByEarlierVersions = """
        [{"stopId":"2000338","combos":[[
          {"type":"com.example.learning.TransitFilterOptions.TransportMode","mode":"TRAIN"},
          {"type":"com.example.learning.TransitFilterOptions.StopStand","stopStand":"Central Station Platform 16","mode":"TRAIN"},
          {"type":"com.example.learning.TransitFilterOptions.RouteShortName","routeShortName":"T1","mode":"TRAIN"},
          {"type":"com.example.learning.TransitFilterOptions.TripHeadsign","tripHeadsign":"Hornsby"}
        ]]},{"stopId":"209926"}]
    """.trimIndent()

    @Test
    fun `saved stops and combos written by earlier versions still load`() {
        assertEquals(
            listOf(
                SavedStopEntry(
                    "2000338",
                    listOf(
                        listOf(
                            TransitFilterOptions.TransportMode(TransitMode.TRAIN),
                            TransitFilterOptions.StopStand("Central Station Platform 16", TransitMode.TRAIN),
                            TransitFilterOptions.RouteShortName("T1", TransitMode.TRAIN),
                            TransitFilterOptions.TripHeadsign("Hornsby"),
                        )
                    ),
                ),
                SavedStopEntry("209926"),
            ),
            decodeSavedStopEntries(writtenByEarlierVersions),
        )
    }
}
