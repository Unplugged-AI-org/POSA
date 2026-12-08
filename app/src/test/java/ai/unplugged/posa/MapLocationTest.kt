package ai.unplugged.posa

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapLocationTest {
    @Test
    fun acceptsOnlyFixesWithinTheLastThirtySeconds() {
        val now = 90_000_000_000L
        assertTrue(isRecentMapFix(now, now))
        assertTrue(isRecentMapFix(now - 30_000_000_000L, now))
        assertFalse(isRecentMapFix(now - 30_000_000_001L, now))
        assertFalse(isRecentMapFix(now + 1L, now))
    }

    @Test
    fun rejectsUnsetAndInvalidMonotonicTimes() {
        assertFalse(isRecentMapFix(0L, 1_000L))
        assertFalse(isRecentMapFix(-1L, 1_000L))
        assertFalse(isRecentMapFix(1L, -1L))
    }

    @Test
    fun gpsWaitsForANewSampleAndCanAcceptOneAfterThirtySeconds() {
        val start = 100_000_000_000L
        val later = start + 85_000_000_000L
        assertFalse(isGpsFixFromRequest(start - 1, start, start))
        assertFalse(isGpsFixFromRequest(start, start, later))
        assertFalse(isGpsFixFromRequest(later + 1, start, later))
        assertTrue(isGpsFixFromRequest(later, start, later))
    }
}
