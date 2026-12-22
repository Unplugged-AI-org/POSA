package ai.unplugged.posa

import org.mapsforge.core.model.LatLong

// Speed is in m/s. A missing uncertainty is not the same as a perfect reading.
private data class TrailFix(
    val position: LatLong,
    val accuracy: Float,
    val time: Long,
    val speed: Float?,
    val uncertainty: Float?,
    val moving: Boolean?,
) {
    val reliableSpeed = speed?.takeIf {
        it in 0f..65f && uncertainty != null && uncertainty in 0f..minOf(3f, maxOf(0.3f, it * 0.4f))
    }
    val travelSpeed = reliableSpeed?.takeIf { uncertainty != null && it - 2 * uncertainty >= 0.45f }

    fun secondsSince(other: TrailFix) = (time - other.time) / 1e9
    fun distance(other: TrailFix) = position.sphericalDistance(other.position)
}

internal class TrailRecorder(val started: Long, private val diagnostic: ((String) -> Unit)? = null) {
    private var anchor: TrailFix? = null
    private var prior: TrailFix? = null
    private var latest: TrailFix? = null
    private var pendingGap = false
    private var movingNanos = 0L
    private var pendingMotion = 0L
    val movingMs get() = movingNanos / 1_000_000

    fun waiting(now: Long) = latest?.let { now - it.time >= GAP_NS } ?: true
    fun speedAt(now: Long) = latest?.takeIf { now - it.time in 0..5_000_000_000L }?.reliableSpeed

    fun sample(
        position: LatLong, accuracy: Float, timestamp: Long, now: Long,
        moving: Boolean?, speed: Float? = null, speedAccuracy: Float? = null,
    ): TrailPoint? {
        val fix = TrailFix(position, accuracy, timestamp, speed, speedAccuracy, moving)
        fun decide(reason: String, point: TrailPoint? = null): TrailPoint? {
            diagnostic?.invoke(
                "elapsedMs=${(timestamp - started) / 1_000_000} saved=${point != null} reason=$reason " +
                    "motion=$moving accuracy=$accuracy speed=$speed uncertainty=$speedAccuracy " +
                    "travelSpeed=${fix.travelSpeed} gap=${point?.gapBefore} movingMs=$movingMs"
            )
            return point
        }
        if (!isNextFollowFix(timestamp, started, latest?.time ?: 0L, now) ||
            now - timestamp >= GAP_NS) return decide("stale_or_unordered")
        if (accuracy !in 0f..25f) return decide("poor_accuracy")

        val previous = latest
        val before = prior
        latest = fix
        prior = previous
        val saved = anchor
        if (saved == null || previous == null) return decide("start", save(fix, false))
        val outage = timestamp - previous.time >= GAP_NS
        if (outage) {
            pendingGap = true
            pendingMotion = 0
            prior = null
        }

        val dt = fix.secondsSince(previous)
        val step = fix.distance(previous)
        val meters = fix.distance(saved)
        val floor = maxOf(4.0, accuracy * 0.6)
        val pace = maxOf(fix.reliableSpeed ?: 0f, previous.reliableSpeed ?: 0f)
        val matchingSpeed = !outage && fix.travelSpeed != null && previous.travelSpeed != null &&
            step >= 0.25 * dt * minOf(fix.travelSpeed, previous.travelSpeed) &&
            step <= 1.5 * dt * pace + maxOf(accuracy, previous.accuracy)
        // Older providers may omit speed accuracy. Require two coherent legs and
        // displacement outside the uncertainty of the saved point before overriding stillness.
        val progress = !outage && before != null && progresses(before, previous, fix)
        // A stationary receiver can briefly report walking speed. Require three
        // speed fixes with directional progress unless a long fast leg corroborates speed.
        val fastLeg = step >= 18 && step >= 2 * maxOf(accuracy, previous.accuracy) &&
            (fix.travelSpeed ?: 0f) >= 5 && (previous.travelSpeed ?: 0f) >= 5
        val speedConfirmed = matchingSpeed && (fastLeg || (progress && before.travelSpeed != null))
        val outsideNoise = meters >= maxOf(12.0, 3.0 * maxOf(saved.accuracy, accuracy))
        val fallback = progress && outsideNoise && (previous.speed == null || previous.speed >= 0.4f) &&
            (moving != false || fix.distance(before) >= maxOf(20.0, 3.0 * fix.secondsSince(before)))
        // An isolated motion window cannot restart a stopped trail. A gap marker
        // can still be recorded immediately since it contributes no distance.
        if (step > 30 + 65 * dt && meters > 30 + 65 * dt) pendingGap = true
        val reason = when {
            speed != null && speed in 0f..<0.4f -> null
            speedConfirmed -> "gps_speed"
            moving == true && (previous.moving == true || pendingGap) -> "motion"
            fallback -> "gps_progress"
            else -> null
        }
        if (reason == null) {
            pendingMotion = 0
            return decide(if (speed != null && speed in 0f..<0.4f) "stationary_speed" else "unconfirmed")
        }

        // Compare consecutive fixes over their actual interval. The anchor can be
        // much older after a pause, so its age must not make an outlier look plausible.
        val allowance = maxOf(30.0 + dt * 8, pace * dt * 1.35 + accuracy + previous.accuracy + 5)
        val jump = step > allowance
        if (jump && !outage && !progress && step <= 65 * dt && !speedConfirmed) {
            // Hold the first fast leg until another fix distinguishes travel from a spike.
            return decide("possible_jump")
        }
        val gap = pendingGap || (jump && (!progress || speedConfirmed))
        if (!gap && progress && pendingMotion == 0L && before.time >= saved.time) {
            pendingMotion = previous.time - before.time
        }
        if (!gap) pendingMotion += timestamp - previous.time
        if (meters < floor) return decide("below_distance_floor")
        if (!gap) movingNanos += pendingMotion
        pendingMotion = 0
        pendingGap = false
        return decide(reason, save(fix, gap))
    }

    private fun progresses(a: TrailFix, b: TrailFix, c: TrailFix): Boolean {
        val first = b.distance(a)
        val second = c.distance(b)
        val v1 = first / b.secondsSince(a)
        val v2 = second / c.secondsSince(b)
        return v1 in 0.45..65.0 && v2 in 0.45..65.0 &&
            minOf(v1, v2) >= maxOf(v1, v2) * 0.4 &&
            c.distance(a) >= 0.7 * (first + second)
    }

    private fun save(fix: TrailFix, gap: Boolean): TrailPoint {
        anchor = fix
        return TrailPoint(fix.position, (fix.time - started) / 1_000_000, gap)
    }

    private companion object {
        const val GAP_NS = 15_000_000_000L
    }
}
