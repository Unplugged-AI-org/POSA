package ai.unplugged.posa

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.mapsforge.core.model.LatLong

internal data class Waypoint(val name: String, val point: LatLong)

internal class WaypointStore(context: Context) : SQLiteOpenHelper(context, "waypoints.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE waypoints (
                id INTEGER PRIMARY KEY, name TEXT NOT NULL,
                latitude REAL NOT NULL, longitude REAL NOT NULL
            )""",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Unknown waypoint database upgrade from $oldVersion to $newVersion")
    }

    fun save(waypoint: Waypoint) {
        val values = ContentValues().apply {
            put("name", waypoint.name)
            put("latitude", waypoint.point.latitude)
            put("longitude", waypoint.point.longitude)
        }
        writableDatabase.insertOrThrow("waypoints", null, values)
    }

    fun readAll(): List<Waypoint> = readableDatabase.rawQuery(
        "SELECT name, latitude, longitude FROM waypoints ORDER BY id DESC", null,
    ).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add(Waypoint(cursor.getString(0), LatLong(cursor.getDouble(1), cursor.getDouble(2))))
            }
        }
    }
}
