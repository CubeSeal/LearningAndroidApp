package com.example.learning

import com.example.learning.db.DatabaseFilesAtStartup
import com.example.learning.db.LegacyDownload
import com.example.learning.db.databaseFilesAtStartup
import com.example.learning.db.nextDatabaseFileName
import org.junit.Assert.assertEquals
import org.junit.Test

class DatabaseFilesTest {
    @Test
    fun `a fresh install opens the first database and removes nothing`() {
        assertEquals(
            DatabaseFilesAtStartup(open = "gtfs-1.db", remove = emptyList(), legacyDownload = LegacyDownload.None),
            databaseFilesAtStartup(fileNames = emptyList(), legacyDownloadExists = false),
        )
    }

    // Only one database is ever in use; older ones are left behind if the app dies mid-swap.
    @Test
    fun `startup opens the newest database and removes the older ones`() {
        assertEquals(
            DatabaseFilesAtStartup(open = "gtfs-10.db", remove = listOf("gtfs-2.db", "gtfs-9.db"), legacyDownload = LegacyDownload.None),
            databaseFilesAtStartup(fileNames = listOf("gtfs-9.db", "gtfs-10.db", "gtfs-2.db"), legacyDownloadExists = false),
        )
    }

    // Installs from before numbered files kept their download as files/gtfs_downloaded.db; it's still
    // a good database, so it becomes the first numbered one rather than being downloaded again.
    @Test
    fun `an install from before numbered files moves its download in as the first database`() {
        assertEquals(
            DatabaseFilesAtStartup(open = "gtfs-1.db", remove = emptyList(), legacyDownload = LegacyDownload.MoveIn),
            databaseFilesAtStartup(fileNames = emptyList(), legacyDownloadExists = true),
        )
    }

    // Moving it in would overwrite gtfs-1.db, and the numbered files are newer anyway.
    @Test
    fun `a leftover legacy download beside numbered databases is removed, not moved in`() {
        assertEquals(
            DatabaseFilesAtStartup(open = "gtfs-1.db", remove = emptyList(), legacyDownload = LegacyDownload.Remove),
            databaseFilesAtStartup(fileNames = listOf("gtfs-1.db"), legacyDownloadExists = true),
        )
    }

    @Test
    fun `a new download is numbered one past the newest database`() {
        assertEquals("gtfs-11.db", nextDatabaseFileName(listOf("gtfs-9.db", "gtfs-10.db")))
    }

    // SQLite keeps -wal, -shm and -journal files beside a database; they aren't databases of their own.
    @Test
    fun `SQLite's side files are not mistaken for databases`() {
        val files = listOf("gtfs-3.db", "gtfs-3.db-wal", "gtfs-3.db-shm", "gtfs-4.db-journal")

        assertEquals(
            DatabaseFilesAtStartup(open = "gtfs-3.db", remove = emptyList(), legacyDownload = LegacyDownload.None),
            databaseFilesAtStartup(files, legacyDownloadExists = false),
        )
        assertEquals("gtfs-4.db", nextDatabaseFileName(files))
    }
}
