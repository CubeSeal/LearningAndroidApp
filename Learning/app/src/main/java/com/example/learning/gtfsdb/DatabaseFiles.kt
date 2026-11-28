package com.example.learning.gtfsdb

/** What to do with the database files in `files/gtfs/` when the app starts. */
internal data class DatabaseFilesAtStartup(
    val open: String,
    val remove: List<String>,
    val legacyDownload: LegacyDownload,
)

/** What becomes of `files/gtfs_downloaded.db`, from before numbered files. */
internal enum class LegacyDownload {
    None,
    /** Moved in as the database to [DatabaseFilesAtStartup.open]. */
    MoveIn,
    Remove,
}

private val NUMBERED = Regex("""gtfs-(\d+)\.db""")

internal fun numberedDatabaseName(number: Long) = "gtfs-$number.db"

// The numbered database files among [fileNames], oldest first; anything else (-wal, -shm, ...) is ignored.
private fun numberedDatabases(fileNames: List<String>): List<Pair<Long, String>> =
    fileNames.mapNotNull { name -> NUMBERED.matchEntire(name)?.let { it.groupValues[1].toLong() to name } }
        .sortedBy { (number, _) -> number }

internal fun databaseFilesAtStartup(fileNames: List<String>, legacyDownloadExists: Boolean): DatabaseFilesAtStartup {
    val numbered = numberedDatabases(fileNames).map { (_, name) -> name }
    return DatabaseFilesAtStartup(
        open = numbered.lastOrNull() ?: numberedDatabaseName(1),
        remove = numbered.dropLast(1),
        legacyDownload = when {
            !legacyDownloadExists -> LegacyDownload.None
            numbered.isEmpty() -> LegacyDownload.MoveIn
            else -> LegacyDownload.Remove
        },
    )
}

/** The name a newly downloaded database is moved in under. */
internal fun nextDatabaseFileName(fileNames: List<String>): String =
    numberedDatabaseName((numberedDatabases(fileNames).lastOrNull()?.first ?: 0) + 1)
