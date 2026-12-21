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

internal class TrailRecorder(val started: Long) {
    private var last: TrailPoint? = null
    private var lastGood = 0L
    private var pendingGap = false
    private var candidate: LatLong? = null

    fun waiting(now: Long) = last == null || now - lastGood >= GAP_NS

    fun sample(
        position: LatLong, accuracy: Float, timestamp: Long, now: Long,
        moving: Boolean?, speed: Float? = null,
    ): TrailPoint? {
        if (!isNextFollowFix(timestamp, started, lastGood, now) ||
            now - timestamp >= GAP_NS || accuracy !in 0f..25f) return null
        val previous = last
        if (previous != null && waiting(timestamp)) {
            pendingGap = true
            candidate = null
        }
        val intervalSeconds = (timestamp - lastGood) / 1e9
        lastGood = timestamp
        val elapsed = (timestamp - started) / 1_000_000
        var gap = pendingGap
        if (previous != null) {
            val meters = previous.position.sphericalDistance(position)
            if (moving == false || meters < maxOf(4.0, accuracy * 0.6)) {
                candidate = null
                return null
            }
            if (moving == null) {
                // Without sensor readings require two fixes progressing away from the
                // anchor. An explicit low GPS speed vetoes an apparent displacement.
                val prior = candidate
                candidate = position
                if (speed != null && speed < 0.4f) {
                    candidate = null
                    return null
                }
                if (prior == null || meters <= previous.position.sphericalDistance(prior) ||
                    prior.sphericalDistance(position) > meters) return null
            }
            gap = gap || meters > 30 + intervalSeconds * 8
        }
        pendingGap = false
        candidate = null
        return TrailPoint(position, elapsed, gap).also { last = it }
    }

    private companion object {
        const val GAP_NS = 15_000_000_000L
    }
}

internal fun trailDistance(meters: Double): String =
    if (meters < 160.9344) "${(meters / 0.3048).roundToInt()} ft"
    else String.format(Locale.US, "%.2f mi", meters / 1609.344)

internal data class SavedTrail(val points: List<TrailPoint>, val durationMs: Long?)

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
    fun finish(durationMs: Long) {
        // A failed last append must not turn a partial point into a complete one.
        val size = file.length()
        if (size == 0L || size % POINT_BYTES != 0L) throw IOException("Incomplete trail")
        DataOutputStream(FileOutputStream(file, true).buffered()).use {
            it.writeInt(END_TAG)
            it.writeLong(durationMs)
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
            val duration = if (points.isNotEmpty() && remaining == 12L && it.readInt() == END_TAG) {
                it.readLong().takeIf { ms -> ms >= points.last().elapsedMs }
            } else null
            return SavedTrail(points, duration)
        }
    }

    private companion object {
        const val POINT_BYTES = 25
        const val END_TAG = 0x454E4421 // END!
    }

    fun clear() {
        if (file.exists() && !file.delete()) throw IOException("Cannot clear trail")
    }
}
