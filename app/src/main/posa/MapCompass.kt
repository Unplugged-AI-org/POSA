package ai.unplugged.posa

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.view.Display
import android.view.Surface
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

internal data class MapHeading(val degrees: Float, val trueNorth: Boolean, val elapsedRealtimeNanos: Long)

internal fun normalizedDegrees(angle: Float): Float = ((angle % 360f) + 360f) % 360f

/** Smooth the shortest turn across north and suppress small changes in the displayed bearing. */
internal class MapHeadingFilter {
    private var filtered = 0f
    private var shown = 0f
    private var lastPublished = 0L
    private var lastSample = 0L
    private var rotation = 0

    fun reset() {
        lastSample = 0L
    }

    private fun turn(from: Float, to: Float) = normalizedDegrees(to - from + 180f) - 180f

    fun update(degrees: Float, timestamp: Long, screenRotation: Int): MapHeading? {
        if (timestamp <= lastSample || !degrees.isFinite()) return null
        val first = !freshHeading(lastSample, timestamp) || screenRotation != rotation
        rotation = screenRotation
        lastSample = timestamp
        filtered = if (first) degrees else normalizedDegrees(filtered + 0.32f * turn(filtered, degrees))

        val elapsed = timestamp - lastPublished
        if (first || abs(turn(shown, filtered)) >= 1.5f) {
            if (!first && elapsed < 50_000_000L) return null
            shown = filtered
        } else if (elapsed < 1_000_000_000L) {
            // Fresh, steady samples still need to renew the service's five-second expiry.
            return null
        }
        lastPublished = timestamp
        return MapHeading(shown, false, timestamp)
    }
}

/** Use the screen top when level, or the back-facing camera direction when held upright. */
internal fun displayHeading(matrix: FloatArray, rotation: Int): Float? {
    val (topEast, topNorth) = when (rotation) {
        Surface.ROTATION_90 -> matrix[0] to matrix[3]
        Surface.ROTATION_180 -> -matrix[1] to -matrix[4]
        Surface.ROTATION_270 -> -matrix[0] to -matrix[3]
        else -> matrix[1] to matrix[4]
    }
    if (!topEast.isFinite() || !topNorth.isFinite()) return null
    // The screen normal's vertical component depends on tilt, independent of roll or UI rotation.
    // Within 30° of upright the rear camera gives the direction the user is pointing the phone.
    val (east, north) = if (abs(matrix[8]) <= 0.5f) -matrix[2] to -matrix[5] else topEast to topNorth
    if (!east.isFinite() || !north.isFinite() || hypot(east, north) < 0.1f) return null
    return normalizedDegrees(Math.toDegrees(atan2(east, north).toDouble()).toFloat())
}

internal class MapCompass(context: Context, private val onMagneticHeading: (MapHeading?) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val screen = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    private val matrix = FloatArray(9)
    private val gravity = FloatArray(3)
    private val field = FloatArray(3)
    private var gravityTime = 0L
    private var fieldTime = 0L
    private val headingFilter = MapHeadingFilter()
    private var running = false

    fun start() {
        val manager = sensors ?: return
        running = true
        for (type in listOf(Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)) {
            if (register(manager, type)) return
        }
        if (!register(manager, Sensor.TYPE_ACCELEROMETER) || !register(manager, Sensor.TYPE_MAGNETIC_FIELD)) stop()
    }

    private fun register(manager: SensorManager, type: Int): Boolean {
        val sensor = manager.getDefaultSensor(type, true) ?: manager.getDefaultSensor(type) ?: return false
        return manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        running = false
        sensors?.unregisterListener(this)
        gravityTime = 0L
        fieldTime = 0L
        headingFilter.reset()
    }

    private fun clearHeading() {
        headingFilter.reset()
        onMagneticHeading(null)
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (running && accuracy <= SensorManager.SENSOR_STATUS_UNRELIABLE) {
            if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) fieldTime = 0L
            if (sensor.type == Sensor.TYPE_ACCELEROMETER) gravityTime = 0L
            clearHeading()
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!running) return
        if (event.accuracy <= SensorManager.SENSOR_STATUS_UNRELIABLE) {
            onAccuracyChanged(event.sensor, event.accuracy)
            return
        }
        val now = SystemClock.elapsedRealtimeNanos()
        if (!freshHeading(event.timestamp, now)) return
        val sampleTime = when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                event.timestamp
            }
            Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD -> {
                if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    event.values.copyInto(gravity, endIndex = 3)
                    gravityTime = event.timestamp
                } else {
                    event.values.copyInto(field, endIndex = 3)
                    fieldTime = event.timestamp
                }
                val pairedTime = compassPairTime(gravityTime, fieldTime, now) ?: return
                if (!SensorManager.getRotationMatrix(matrix, null, gravity, field)) {
                    clearHeading()
                    return
                }
                pairedTime
            }
            else -> return
        }
        val rotation = screen?.rotation ?: Surface.ROTATION_0
        val azimuth = displayHeading(matrix, rotation) ?: return clearHeading()
        headingFilter.update(azimuth, sampleTime, rotation)?.let(onMagneticHeading)
    }
}

internal const val HEADING_MAX_AGE_NANOS = 5_000_000_000L
internal fun freshHeading(timestamp: Long, now: Long) =
    timestamp > 0 && timestamp <= now && now - timestamp <= HEADING_MAX_AGE_NANOS

// A pair is only as fresh as its older input. A zero timestamp marks an unreliable sensor.
internal fun compassPairTime(gravityTime: Long, fieldTime: Long, now: Long): Long? =
    if (freshHeading(gravityTime, now) && freshHeading(fieldTime, now)) minOf(gravityTime, fieldTime) else null
