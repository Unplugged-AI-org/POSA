package ai.unplugged.posa

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.concurrent.Executors

internal data class KitTrip(val id: Long, val name: String, val note: String)
internal data class KitTask(val id: Long, val name: String, val complete: Boolean)
internal data class KitGear(val id: Long, val name: String, val missing: Boolean)
internal data class KitCounts(val unfinishedTasks: Int, val missingGear: Int)

internal class FieldKitStore(private val context: Context) : SQLiteOpenHelper(context, "field-kit.db", null, 1) {
    companion object {
        // Ask and recreated Field Kit screens must read after any pending saves.
        val databaseWorker = Executors.newSingleThreadExecutor()
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        val schema = context.resources.openRawResource(R.raw.field_kit_v1).bufferedReader().use { it.readText() }
        for (statement in schema.split(';')) {
            if (statement.isNotBlank()) db.execSQL(statement.trim())
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Unknown Field Kit database upgrade from $oldVersion to $newVersion")
    }

    fun trips(): List<KitTrip> = readableDatabase.rawQuery(
        "SELECT id, name, note FROM trips ORDER BY id DESC", null,
    ).use { it.rows(::readTrip) }

    fun tripName(id: Long): String? = readableDatabase.rawQuery(
        "SELECT name FROM trips WHERE id = ?", arrayOf(id.toString()),
    ).use { if (it.moveToFirst()) it.getString(0) else null }

    private fun readTrip(cursor: Cursor) = KitTrip(cursor.getLong(0), cursor.getString(1), cursor.getString(2))

    fun createTrip(name: String): Long = writableDatabase.insertOrThrow("trips", null, named(name))

    fun renameTrip(tripId: Long, name: String) {
        writableDatabase.update("trips", named(name), "id = ?", arrayOf(tripId.toString()))
    }

    fun saveNote(tripId: Long, note: String) {
        val values = ContentValues().apply { put("note", note) }
        writableDatabase.update("trips", values, "id = ?", arrayOf(tripId.toString()))
    }

    fun tasks(tripId: Long): List<KitTask> = readableDatabase.rawQuery(
        "SELECT id, name, complete FROM tasks WHERE trip_id = ? ORDER BY id", arrayOf(tripId.toString()),
    ).use { cursor -> cursor.rows { KitTask(it.getLong(0), it.getString(1), it.getInt(2) != 0) } }

    fun gear(tripId: Long): List<KitGear> = readableDatabase.rawQuery(
        "SELECT id, name, missing FROM gear WHERE trip_id = ? ORDER BY id", arrayOf(tripId.toString()),
    ).use { cursor -> cursor.rows { KitGear(it.getLong(0), it.getString(1), it.getInt(2) != 0) } }

    fun addGear(tripId: Long, name: String, missing: Boolean): Long {
        val values = named(name).apply {
            put("trip_id", tripId)
            put("missing", missing)
        }
        return writableDatabase.insertOrThrow("gear", null, values)
    }

    fun setGearMissing(gearId: Long, missing: Boolean) {
        val values = ContentValues().apply { put("missing", missing) }
        writableDatabase.update("gear", values, "id = ?", arrayOf(gearId.toString()))
    }

    fun setTaskComplete(taskId: Long, complete: Boolean) {
        val values = ContentValues().apply { put("complete", complete) }
        writableDatabase.update("tasks", values, "id = ?", arrayOf(taskId.toString()))
    }

    fun links(tripId: Long): Map<Long, Set<Long>> = readableDatabase.rawQuery(
        "SELECT task_id, gear_id FROM task_gear WHERE trip_id = ?", arrayOf(tripId.toString()),
    ).use { cursor ->
        val byTask = mutableMapOf<Long, MutableSet<Long>>()
        while (cursor.moveToNext()) {
            byTask.getOrPut(cursor.getLong(0)) { mutableSetOf() }.add(cursor.getLong(1))
        }
        byTask
    }

    fun saveTask(tripId: Long, taskId: Long?, name: String, gearIds: Set<Long>): Long {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = named(name)
            val id = if (taskId == null) {
                values.put("trip_id", tripId)
                db.insertOrThrow("tasks", null, values)
            } else {
                val where = arrayOf(taskId.toString(), tripId.toString())
                check(db.update("tasks", values, "id = ? AND trip_id = ?", where) == 1)
                db.delete("task_gear", "task_id = ?", arrayOf(taskId.toString()))
                taskId
            }
            for (gearId in gearIds) {
                val link = ContentValues().apply {
                    put("trip_id", tripId)
                    put("task_id", id)
                    put("gear_id", gearId)
                }
                db.insertOrThrow("task_gear", null, link)
            }
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun counts(tripId: Long): KitCounts = readableDatabase.rawQuery(
        "SELECT unfinished_tasks, missing_gear FROM trip_counts WHERE trip_id = ?", arrayOf(tripId.toString()),
    ).use { cursor ->
        check(cursor.moveToFirst())
        KitCounts(cursor.getInt(0), cursor.getInt(1))
    }

    private fun named(name: String) = ContentValues().apply { put("name", name.trim()) }

    private fun <T> Cursor.rows(read: (Cursor) -> T): List<T> = buildList {
        while (moveToNext()) add(read(this@rows))
    }
}
