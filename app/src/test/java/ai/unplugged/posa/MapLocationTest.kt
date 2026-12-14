package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapLocationTest {
    @Test
    fun dismissingFirstPromptStillAllowsManualRequest() {
        fun action(event: LocationEvent, asked: Boolean) = locationAction(
            event, permitted = false, locationEnabled = true, promptedBefore = asked, showRationale = false,
        )
        assertEquals(LocationAction.REQUEST, action(LocationEvent.REFRESH, asked = false))
        assertEquals(LocationAction.WAIT, action(LocationEvent.REFRESH, asked = true))
        assertEquals(LocationAction.REQUEST, action(LocationEvent.TAP, asked = true))
    }

    @Test
    fun settingsAreOnlyOfferedAfterAnExplicitUnsuccessfulRequest() {
        fun action(event: LocationEvent, rationale: Boolean) = locationAction(
            event, permitted = false, locationEnabled = true, promptedBefore = true, showRationale = rationale,
        )
        assertEquals(LocationAction.WAIT, action(LocationEvent.TAP_RESULT, rationale = true))
        assertEquals(LocationAction.REQUEST, action(LocationEvent.TAP, rationale = true))
        assertEquals(LocationAction.OFFER_APP_SETTINGS, action(LocationEvent.TAP_RESULT, rationale = false))
        assertEquals(LocationAction.WAIT, action(LocationEvent.REFRESH, rationale = false))
    }

    @Test
    fun locationSwitchAndPermissionAreSeparate() {
        fun action(event: LocationEvent, enabled: Boolean) = locationAction(
            event, permitted = true, locationEnabled = enabled, promptedBefore = true, showRationale = false,
        )
        assertEquals(LocationAction.WAIT, action(LocationEvent.REFRESH, enabled = false))
        assertEquals(LocationAction.OFFER_LOCATION_SETTINGS, action(LocationEvent.TAP, enabled = false))
        assertEquals(LocationAction.OFFER_LOCATION_SETTINGS, action(LocationEvent.TAP_RESULT, enabled = false))
        assertEquals(LocationAction.TRACK, action(LocationEvent.TAP_RESULT, enabled = true))
        assertEquals(LocationAction.TRACK, action(LocationEvent.REFRESH, enabled = true))
    }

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
    fun liveTrackingCanAcquireItsFirstFreshFixAfterThirtySeconds() {
        val start = 100_000_000_000L
        val later = start + 85_000_000_000L
        assertFalse(isNextFollowFix(start - 1, start, 0, start))
        assertFalse(isNextFollowFix(start, start, 0, later))
        assertFalse(isNextFollowFix(later + 1, start, 0, later))
        assertTrue(isNextFollowFix(later, start, 0, later))
    }

    @Test
    fun liveFollowAcceptsOnlyNewerSamplesFromThisSession() {
        val start = 100_000_000_000L
        val second = 1_000_000_000L
        val now = start + 2 * second
        assertFalse(isNextFollowFix(start - 1, start, 0, now))
        assertTrue(isNextFollowFix(start, start, 0, now))
        assertFalse(isNextFollowFix(start, start, start, now))
        assertFalse(isNextFollowFix(start, start, start + second, now))
        assertTrue(isNextFollowFix(now, start, start + second, now))
        assertFalse(isNextFollowFix(now + 1, start, start, now))
        assertFalse(isNextFollowFix(start + second, start, start, now + 30 * second))
    }
}
