package com.example.learning

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class SliceDependenciesTest {
    // The vertical slices, lowest first. A slice may import only the slices before it here — never
    // one after it, the root package (TransitInfo, the ViewModels) or ui/ — so any slice could be
    // lifted out with just the slices beneath it. A new slice is added here, in its place.
    private val slicesLowestFirst = listOf(
        "navigation", "platform", "departures", "trips", "stops", "filters", "realtime", "savedstops", "home", "settings", "gtfsdb",
    )

    // Generated into the root package by the build; it depends on nothing.
    private val generated = setOf("BuildConfig", "R")

    private val sources = File("src/main/java/com/example/learning")

    @Test
    fun `each slice imports only the slices beneath it`() {
        val upwardImports = slicesLowestFirst.flatMapIndexed { index, slice ->
            val allowed = slicesLowestFirst.take(index).toSet()
            File(sources, slice).walk().filter { it.extension == "kt" }.flatMap { file ->
                file.readLines()
                    .filter { it.startsWith("import com.example.learning.") }
                    .filterNot { line ->
                        val target = line.removePrefix("import com.example.learning.").substringBefore('.')
                        target == slice || target in allowed || target in generated
                    }
                    .map { "$slice/${file.name}: $it" }
            }
        }
        assertEquals(emptyList<String>(), upwardImports)
    }

    @Test
    fun `every slice directory is in the order`() {
        val sliceDirectories = sources.listFiles { f -> f.isDirectory }!!.map { it.name }.toSet() - "ui"
        assertEquals(sliceDirectories, slicesLowestFirst.toSet())
    }
}
