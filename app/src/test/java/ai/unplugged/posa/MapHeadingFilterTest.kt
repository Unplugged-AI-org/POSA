package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapHeadingFilterTest {
    private val filter = MapHeadingFilter()
    private val second = 1_000_000_000L
    private val start = 10 * second

    @Test fun northCrossingsTakeTheShortTurnInBothDirections() {
        filter.update(350f, start, 0)
        assertEquals(356.4f, filter.update(10f, start + second, 0)!!.degrees, 0.001f)
        filter.reset()
        filter.update(10f, start, 0)
        assertEquals(3.6f, filter.update(350f, start + second, 0)!!.degrees, 0.001f)
    }

    @Test fun stationaryJitterRenewsFreshnessWithoutMovingTheCone() {
        assertEquals(MapHeading(0f, false, start), filter.update(0f, start, 0))
        for (i in 1..80) {
            val t = start + i * (second / 10)
            val heading = filter.update(if (i % 2 == 0) 359f else 1f, t, 0)
            if (i % 10 == 0) assertEquals(MapHeading(0f, false, t), heading)
            else assertNull(heading)
        }
    }

    @Test fun veryFastSamplesAreSmoothedBeforePublishingAtMostEveryFiftyMilliseconds() {
        filter.update(0f, start, 0)
        assertNull(filter.update(90f, start + 10_000_000L, 0))
        assertNull(filter.update(180f, start, 0))
        assertEquals(48.384f, filter.update(90f, start + 50_000_000L, 0)!!.degrees, 0.001f)
    }

    @Test fun staleReadingsAndDisplayRotationStartANewBearing() {
        filter.update(45f, start, 0)
        assertEquals(135f, filter.update(135f, start + second, 1)!!.degrees, 0f)
        val afterGap = start + second + HEADING_MAX_AGE_NANOS + 1
        assertEquals(270f, filter.update(270f, afterGap, 1)!!.degrees, 0f)
        filter.reset()
        assertEquals(15f, filter.update(15f, afterGap + 1, 1)!!.degrees, 0f)
    }
}
