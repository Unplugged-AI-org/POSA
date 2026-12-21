package ai.unplugged.posa

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.abs
import kotlin.math.sqrt

// Compare acceleration magnitude to a slowly changing local baseline. Rotation alone
// should not count as a step. Require multiple excursions rather than a single bump.
internal class MotionWindow {
    private var baseline = 0.0
    private var latest = 0L
    private var firstExcursion = 0L
    private var movingAt = 0L

    fun sample(time: Long, magnitude: Double) {
        if (time <= latest || !magnitude.isFinite()) return
        if (latest == 0L || time - latest > FRESH_NS) {
            baseline = magnitude
            firstExcursion = 0
            movingAt = 0
        }
        latest = time
        val delta = magnitude - baseline
        baseline += delta * 0.08
        if (abs(delta) < 0.45) return
        if (firstExcursion == 0L || time - firstExcursion > 2_000_000_000L) {
            firstExcursion = time
        } else if (time - firstExcursion >= 250_000_000L) {
            movingAt = time
        }
    }

    // Unknown is distinct from stationary, e.g. if Android suspends sensor delivery.
    fun moving(now: Long): Boolean? {
        if (latest == 0L || now - latest !in 0..FRESH_NS) return null
        return movingAt != 0L && now - movingAt < 4_000_000_000L
    }

    private companion object {
        const val FRESH_NS = 1_500_000_000L
    }
}

internal class TrailMotion(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private var window: MotionWindow? = null

    fun start() {
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        if (manager.registerListener(this, sensor, 50_000)) window = MotionWindow()
    }

    fun stop() {
        manager?.unregisterListener(this)
        window = null
    }

    fun moving(now: Long) = window?.moving(now)

    override fun onSensorChanged(event: SensorEvent) {
        val (x, y, z) = event.values
        window?.sample(event.timestamp, sqrt((x * x + y * y + z * z).toDouble()))
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
}
