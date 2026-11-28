package com.example.learning

import android.content.Context
import androidx.room.Room
import com.example.learning.db.GtfsDatabase
import com.example.learning.repos.LatLon
import java.io.File

// What a sync downloads: a whole database file, here holding just [stops], each named by its id.
fun Context.downloadedDatabaseWithStops(vararg stops: Pair<String, LatLon>): File {
    val file = File(cacheDir, "downloaded-${stops.joinToString("-") { it.first }}.db").apply { delete() }
    val db = Room.databaseBuilder(this, GtfsDatabase::class.java, file.absolutePath).build()
    stops.forEach { (id, at) ->
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO stops (stop_id, stop_name, stop_lat, stop_lon) VALUES ('$id', '$id', ${at.latitude}, ${at.longitude})"
        )
    }
    db.close()
    return file
}
