package ai.unplugged.posa

import android.content.Context
import android.content.pm.ApplicationInfo
import android.location.Location
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import org.mapsforge.core.model.LatLong
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

// Main-looper state shared by the foreground service and any open maps.
// Disk operations run in order, including a clear immediately after stopping.
internal class TrailStore private constructor(context: Context) {
    private val file = TrailFile(File(context.noBackupFilesDir, "trail-v1"))
    private val motion = TrailMotion(context)
    private val diagnostic: ((String) -> Unit)? =
        if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            { message -> Log.d("PosaTrail", message) }
        } else null
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val observers = mutableSetOf<() -> Unit>()
    private var pending = 0
    val busy get() = pending > 0
    var failed = false
        private set
    var recorder: TrailRecorder? = null
        private set
    var points = emptyList<TrailPoint>()
        private set
    var durationMs: Long? = null
        private set
    var movingMs: Long? = null
        private set
    var meters = 0.0
        private set
    var gaps = 0
        private set

    init {
        disk({ file.read() }) {
            replace(it.points)
            durationMs = it.durationMs
            movingMs = it.movingMs
        }
    }

    private fun replace(next: List<TrailPoint>) {
        points = next
        meters = 0.0
        gaps = 0
        for (i in 1 until next.size) measure(next[i - 1], next[i])
    }

    private fun measure(from: TrailPoint, to: TrailPoint) {
        if (to.gapBefore) gaps++ else meters += from.position.sphericalDistance(to.position)
    }

    private fun <T> disk(action: () -> T, success: (T) -> Unit) {
        pending++
        worker.execute {
            try {
                val value = action()
                main.post {
                    pending--
                    success(value)
                    publish()
                }
            } catch (_: IOException) {
                main.post {
                    pending--
                    motion.stop()
                    failed = true
                    recorder = null
                    publish()
                }
            }
        }
    }

    fun start() {
        if (busy || failed || points.isNotEmpty() || recorder != null) return
        motion.start()
        recorder = TrailRecorder(SystemClock.elapsedRealtimeNanos(), diagnostic)
        publish()
    }

    fun accept(fix: Location, now: Long) {
        val active = recorder ?: return
        if (!fix.hasAccuracy() || busy) {
            diagnostic?.invoke("saved=false reason=" + if (busy) "write_pending" else "missing_accuracy")
            return
        }
        val point = active.sample(
            LatLong(fix.latitude, fix.longitude), fix.accuracy, fix.elapsedRealtimeNanos, now,
            motion.moving(now), if (fix.hasSpeed()) fix.speed else null,
            if (fix.hasSpeedAccuracy()) fix.speedAccuracyMetersPerSecond else null,
        ) ?: return
        val first = points.isEmpty()
        disk({ file.append(point, first) }) {
            points.lastOrNull()?.let { measure(it, point) }
            points = points + point
        }
    }

    fun stop() {
        val active = recorder ?: return
        val elapsed = (SystemClock.elapsedRealtimeNanos() - active.started) / 1_000_000
        motion.stop()
        recorder = null
        // The worker serializes this after the last point, even if its UI callback is pending.
        if (points.isNotEmpty() || busy) {
            val moving = active.movingMs.coerceAtMost(elapsed)
            disk({ file.finish(elapsed, moving) }) {
                durationMs = elapsed
                movingMs = moving
            }
        }
        publish()
    }

    fun clear() {
        if (busy || recorder != null) return
        disk({ file.clear() }) {
            failed = false
            durationMs = null
            movingMs = null
            replace(emptyList())
        }
        publish()
    }

    fun observe(observer: () -> Unit): () -> Unit {
        observers.add(observer)
        observer()
        return { observers.remove(observer) }
    }

    private fun publish() = observers.toList().forEach { it() }

    companion object {
        private var instance: TrailStore? = null
        fun get(context: Context) = instance ?: TrailStore(context.applicationContext).also { instance = it }
    }
}
