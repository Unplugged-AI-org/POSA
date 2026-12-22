package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Test
import org.mapsforge.core.model.LatLong

class MapDisplayFilterTest {
    private val filter = MapDisplayFilter()
    private fun point(north: Int) = LatLong(40.44 + north / 111195.0, -80.0)
    private fun fix(seconds: Int, north: Int, speed: Float? = 0f, gps: Boolean = true, accuracy: Float = 5f) =
        filter.update(DisplayFix(point(north), (seconds + 1) * 1_000_000_000L, accuracy, speed, gps))

    @Test fun stationaryJitterAndCompetingProviderKeepDotInPlace() {
        val start = fix(0, 0)
        for (t in 1..180) {
            val sample = if (t % 2 == 1) fix(t, 32, null, false, 15f) else fix(t, t % 27 - 13)
            assertEquals(start.point, sample.point)
        }
        assertEquals(start.point, fix(182, 8, 1.4f).point)
        assertEquals(start.point, fix(184, -8).point)
    }

    @Test fun repeatedHeadingUpdatesDoNotToggleAccuracyWhileStationary() {
        fix(0, 0)
        val stayed = fix(2, 8, accuracy = 9f)
        assertEquals(point(0), stayed.point)
        assertEquals(9f, stayed.accuracy)
        assertEquals(stayed, fix(2, 8, accuracy = 9f))
        assertEquals(stayed, fix(3, 40, gps = false, accuracy = 20f))
    }

    @Test fun reliableMotionAdvancesWithoutWaitingTenSeconds() {
        fix(0, 0, 1.4f)
        assertEquals(point(3), fix(2, 3, 1.4f).point)
        assertEquals(point(16), fix(4, 16, 6.7f).point)
        assertEquals(point(78), fix(6, 78, 31.3f).point)
        assertEquals(point(78), fix(8, 90).point)
    }

    @Test fun recoversFromBadLockGapAndLocationRestart() {
        fix(0, 0, accuracy = 55f)
        assertEquals(point(40), fix(2, 40).point)
        assertEquals(point(40), fix(4, 120).point)
        assertEquals(point(122), fix(6, 122).point)
        assertEquals(point(130), fix(20, 130).point)
        filter.reset()
        assertEquals(point(1), fix(22, 1).point)
    }

    @Test fun missingSpeedRequiresProgressAndFallsBackWhenGpsStops() {
        fix(0, 0, null)
        assertEquals(point(0), fix(2, 6, null).point)
        assertEquals(point(12), fix(4, 12, null).point)
        assertEquals(point(12), fix(6, 35, null, false).point)
        assertEquals(point(12), fix(10, 18, null, false).point)
        assertEquals(point(25), fix(12, 25, null, false).point)
    }
}
