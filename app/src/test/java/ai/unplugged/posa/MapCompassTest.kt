package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MapCompassTest {
    private val levelFacingNorth = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)

    @Test
    fun topOfDisplayChangesWithRotation() {
        for (rotation in 0..3) {
            assertEquals(90f * rotation, displayHeading(levelFacingNorth, rotation)!!, 0.01f)
        }
    }

    @Test
    fun tiltedAndVerticalPhonesUseTheHorizontalProjection() {
        val tilted = floatArrayOf(1f, 0.4f, 0f, 0f, -0.4f, 0f, 0f, 0.8f, 1f)
        assertEquals(135f, displayHeading(tilted, 0)!!, 0.01f)
        val uprightFacingNorth = floatArrayOf(1f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f)
        assertEquals(0f, displayHeading(uprightFacingNorth, 0)!!, 0.01f)
        val uprightFacingEast = floatArrayOf(0f, 0f, -1f, -1f, 0f, 0f, 0f, 1f, 0f)
        assertEquals(90f, displayHeading(uprightFacingEast, 0)!!, 0.01f)
        assertNull(displayHeading(FloatArray(9), 0))
    }

    @Test
    fun rollingAnUprightPhoneKeepsTheRearCameraBearing() {
        // A 20° roll around the north-facing camera leaves its bearing unchanged.
        val angle = Math.toRadians(20.0)
        val sine = kotlin.math.sin(angle).toFloat()
        val cosine = kotlin.math.cos(angle).toFloat()
        val uprightFacingNorth = floatArrayOf(
            cosine, sine, 0f,
            0f, 0f, -1f,
            -sine, cosine, 0f,
        )
        for (rotation in 0..3) {
            assertEquals(0f, displayHeading(uprightFacingNorth, rotation)!!, 0.01f)
        }
    }

    @Test
    fun unreliableOrStaleCompassInputCannotBeKeptAliveByTheOtherSensor() {
        val now = 10_000_000_000L
        val previous = now - 4_000_000_000L
        assertEquals(previous, compassPairTime(previous, now, now))
        assertEquals(previous, compassPairTime(now, previous, now))
        assertNull(compassPairTime(0L, now, now))
        assertNull(compassPairTime(now, 0L, now))
        assertNull(compassPairTime(now, previous, now + 2_000_000_000L))
    }

    @Test
    fun declinationWrapsNorthAndOldSensorEventsExpire() {
        assertEquals(2f, normalizedDegrees(357f + 5f), 0.001f)
        assertEquals(358f, normalizedDegrees(3f - 5f), 0.001f)
        val now = 9_000_000_000L
        assertTrue(freshHeading(now, now))
        assertFalse(freshHeading(0L, now))
        assertFalse(freshHeading(now + 1L, now))
        assertFalse(freshHeading(now - HEADING_MAX_AGE_NANOS - 1L, now))
    }
}
