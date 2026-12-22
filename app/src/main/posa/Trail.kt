package ai.unplugged.posa

import org.mapsforge.core.model.LatLong
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import kotlin.math.roundToInt

internal data class TrailPoint(val position: LatLong, val elapsedMs: Long, val gapBefore: Boolean)

internal fun trailDistance(meters: Double): String =
    if (meters < 160.9344) "${(meters / 0.3048).roundToInt()} ft"
    else String.format(Locale.US, "%.2f mi", meters / 1609.344)

internal data class SavedTrail(val points: List<TrailPoint>, val durationMs: Long?, val movingMs: Long? = null)

// One append-only file per walk. A process exit can leave an incomplete final record.
// A restored trail is always read-only until explicitly cleared.
internal class TrailFile(private val file: File) {
    fun append(point: TrailPoint, first: Boolean = false) {
        DataOutputStream(FileOutputStream(file, !first).buffered()).use {
            it.writeDouble(point.position.latitude)
            it.writeDouble(point.position.longitude)
            it.writeLong(point.elapsedMs)
            it.writeBoolean(point.gapBefore)
        }
    }

    // A short tagged footer keeps older 25-byte point records intact. If the process
    // dies before Stop, the last complete point still gives a lower bound on elapsed time.
    fun finish(durationMs: Long, movingMs: Long? = null) {
        // A failed last append must not turn a partial point into a complete one.
        val size = file.length()
        if (size == 0L || size % POINT_BYTES != 0L) throw IOException("Incomplete trail")
        require(movingMs == null || movingMs in 0..durationMs)
        DataOutputStream(FileOutputStream(file, true).buffered()).use {
            it.writeInt(if (movingMs == null) END_TAG else MOTION_TAG)
            it.writeLong(durationMs)
            if (movingMs != null) it.writeLong(movingMs)
        }
    }

    fun read(): SavedTrail {
        if (!file.exists()) return SavedTrail(emptyList(), null)
        val points = mutableListOf<TrailPoint>()
        var remaining = file.length()
        DataInputStream(file.inputStream().buffered()).use {
            while (remaining >= POINT_BYTES) {
                val lat = it.readDouble()
                val lon = it.readDouble()
                val elapsed = it.readLong()
                val gap = it.readBoolean()
                if (lat !in -90.0..90.0 || lon !in -180.0..180.0 ||
                    elapsed < (points.lastOrNull()?.elapsedMs ?: 0L)) throw IOException("Invalid trail")
                points.add(TrailPoint(LatLong(lat, lon), elapsed, gap))
                remaining -= POINT_BYTES
            }
            if (points.isEmpty() || remaining !in listOf(12L, 20L)) return SavedTrail(points, null)
            val tag = it.readInt()
            val withMotion = tag == MOTION_TAG && remaining == 20L
            if (!withMotion && !(tag == END_TAG && remaining == 12L)) return SavedTrail(points, null)
            val duration = it.readLong()
            if (duration < points.last().elapsedMs) return SavedTrail(points, null)
            val moving = if (withMotion) it.readLong().takeIf { ms -> ms in 0..duration } else null
            return SavedTrail(points, duration, moving)
        }
    }

    private companion object {
        const val POINT_BYTES = 25
        const val MOTION_TAG = 0x4D4F5645 // MOVE
        const val END_TAG = 0x454E4421 // END!
    }

    fun clear() {
        if (file.exists() && !file.delete()) throw IOException("Cannot clear trail")
    }
}
