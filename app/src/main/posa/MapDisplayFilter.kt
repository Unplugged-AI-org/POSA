package ai.unplugged.posa

import org.mapsforge.core.model.LatLong

// Display only. Recording, searches and distance measurements use the original fixes.
internal data class DisplayFix(
    val point: LatLong,
    val time: Long,
    val accuracy: Float?,
    val speed: Float?,
    val gps: Boolean,
)

internal class MapDisplayFilter {
    private var anchor: DisplayFix? = null
    private var previous: DisplayFix? = null
    private var lastGps = 0L

    fun reset() {
        anchor = null
        previous = null
        lastGps = 0L
    }

    fun update(fix: DisplayFix): DisplayFix {
        val shown = anchor
        val prior = previous
        if (shown == null || prior == null || fix.time - prior.time > 10_000_000_000L) {
            reset()
            if (fix.gps && (fix.accuracy ?: 30f) <= 25f) lastGps = fix.time
            previous = fix
            return fix.also { anchor = it }
        }
        // A heading-only refresh must retain the most recent radius even while
        // holding the dot at an older position.
        if (fix.time <= prior.time) return shown.copy(accuracy = prior.accuracy)
        // Avoid alternating between GPS and a less precise network estimate.
        val accuracy = fix.accuracy ?: 30f
        if (fix.gps && accuracy <= 25f) lastGps = fix.time
        if (!fix.gps && lastGps != 0L && fix.time - lastGps < 5_000_000_000L &&
            accuracy >= (prior.accuracy ?: 30f)) return shown.copy(accuracy = prior.accuracy)

        previous = fix
        val distance = shown.point.sphericalDistance(fix.point)
        val step = prior.point.sphericalDistance(fix.point)
        val priorDistance = shown.point.sphericalDistance(prior.point)
        val stationary = fix.speed != null && fix.speed < 0.4f
        val moving = (fix.speed ?: 0f) >= 0.7f && (prior.speed ?: 0f) >= 0.7f
        val improved = accuracy * 3 < (shown.accuracy ?: 30f) && distance > accuracy
        // Two nearby fixes well outside the old uncertainty can correct a bad
        // initial lock, including a phone which has already stopped elsewhere.
        val far = maxOf(25.0, accuracy * 2.0)
        val relocated = distance > far && priorDistance > far && step < distance * 0.5
        val progressing = distance > priorDistance && step < distance &&
            distance >= maxOf(10.0, accuracy * 1.5) && priorDistance >= 2.0
        val advance = !stationary && (moving && distance >= maxOf(2.0, accuracy * 0.4) || progressing)
        if (!advance && !improved && !relocated) return shown.copy(accuracy = fix.accuracy)
        anchor = fix
        return fix
    }
}
