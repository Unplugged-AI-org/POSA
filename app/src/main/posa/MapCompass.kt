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
import kotlin.math.atan2
import kotlin.math.hypot

internal data class MapHeading(val degrees: Float, val trueNorth: Boolean, val elapsedRealtimeNanos: Long)

internal fun normalizedDegrees(angle: Float): Float = ((angle % 360f) + 360f) % 360f

/** Use the screen top when level, or the back-facing camera direction when held upright. */
internal fun displayHeading(matrix: FloatArray, rotation: Int): Float? {
    val (topEast, topNorth) = when (rotation) {
        Surface.ROTATION_90 -> matrix[0] to matrix[3]
        Surface.ROTATION_180 -> -matrix[1] to -matrix[4]
        Surface.ROTATION_270 -> -matrix[0] to -matrix[3]
        else -> matrix[1] to matrix[4]
    }
    if (!topEast.isFinite() || !topNorth.isFinite()) return null
    val (east, north) = if (hypot(topEast, topNorth) < 0.25f) -matrix[2] to -matrix[5] else topEast to topNorth
    if (!east.isFinite() || !north.isFinite() || hypot(east, north) < 0.1f) return null
    return normalizedDegrees(Math.toDegrees(atan2(east, north).toDouble()).toFloat())
}

internal class MapCompass(context: Context, private val onMagneticHeading: (MapHeading?) -> Unit) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val screen = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    private val matrix = FloatArray(9)
    private var gravity: FloatArray? = null
    private var field: FloatArray? = null
    private var gravityTime = 0L
    private var fieldTime = 0L
    private var lastDelivered = 0L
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
        return manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stop() {
        running = false
        sensors?.unregisterListener(this)
        gravity = null
        field = null
        gravityTime = 0L
        fieldTime = 0L
        lastDelivered = 0L
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (running && accuracy <= SensorManager.SENSOR_STATUS_UNRELIABLE) {
            if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) field = null
            if (sensor.type == Sensor.TYPE_ACCELEROMETER) gravity = null
            onMagneticHeading(null)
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
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR, Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR ->
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
            Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_MAGNETIC_FIELD -> {
                if (event.sensor.type == Sensor.TYPE_ACCELEROMETER) {
                    gravity = event.values.copyOf(3)
                    gravityTime = event.timestamp
                } else {
                    field = event.values.copyOf(3)
                    fieldTime = event.timestamp
                }
                if (!freshHeading(gravityTime, now) || !freshHeading(fieldTime, now)) return
                if (!SensorManager.getRotationMatrix(matrix, null, gravity, field)) {
                    onMagneticHeading(null)
                    return
                }
            }
            else -> return
        }
        if (event.timestamp - lastDelivered < 200_000_000L) return
        lastDelivered = event.timestamp
        val azimuth = displayHeading(matrix, screen?.rotation ?: Surface.ROTATION_0)
        onMagneticHeading(azimuth?.let { MapHeading(it, false, event.timestamp) })
    }
}

internal const val HEADING_MAX_AGE_NANOS = 5_000_000_000L
internal fun freshHeading(timestamp: Long, now: Long) =
    timestamp > 0 && timestamp <= now && now - timestamp <= HEADING_MAX_AGE_NANOS
