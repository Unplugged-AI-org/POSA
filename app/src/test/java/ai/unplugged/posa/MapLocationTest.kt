package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapLocationTest {
    private fun action(
        event: LocationEvent,
        consent: TrackingConsent = TrackingConsent.ACCEPTED,
        permitted: Boolean = false,
        enabled: Boolean = true,
        rationale: Boolean = false,
    ) = locationAction(event, permitted, enabled, consent, rationale)

    @Test
    fun newInstallsAndExistingAndroidGrantsRequireTheSameDisclosure() {
        for (permitted in listOf(false, true)) {
            for (event in listOf(LocationEvent.REFRESH, LocationEvent.TAP)) {
                assertEquals(LocationAction.DISCLOSE, action(event, TrackingConsent.UNDECIDED, permitted))
            }
            assertEquals(LocationAction.WAIT, action(LocationEvent.TAP_RESULT, TrackingConsent.UNDECIDED, permitted))
        }
        assertEquals(LocationAction.REQUEST, action(LocationEvent.TAP))
        assertEquals(LocationAction.TRACK, action(LocationEvent.TAP, permitted = true))
    }

    @Test
    fun decliningKeepsMapsUsableAndOnlyAnExplicitRetryReopensDisclosure() {
        for (permitted in listOf(false, true)) {
            assertEquals(LocationAction.WAIT, action(LocationEvent.REFRESH, TrackingConsent.DECLINED, permitted))
            assertEquals(LocationAction.WAIT, action(LocationEvent.TAP_RESULT, TrackingConsent.DECLINED, permitted))
            assertEquals(LocationAction.DISCLOSE, action(LocationEvent.TAP, TrackingConsent.DECLINED, permitted))
        }
    }

    @Test
    fun stopReentryAndSettingsResetsCannotStartANewSession() {
        for (permitted in listOf(false, true)) {
            for (enabled in listOf(false, true)) {
                assertEquals(LocationAction.WAIT, action(LocationEvent.REFRESH, permitted = permitted, enabled = enabled))
            }
        }
        assertEquals(LocationAction.TRACK, action(LocationEvent.TAP, permitted = true))
    }

    @Test
    fun dismissingFirstPromptStillAllowsManualRequest() {
        assertEquals(LocationAction.WAIT, action(LocationEvent.REFRESH))
        assertEquals(LocationAction.REQUEST, action(LocationEvent.TAP))
    }

    @Test
    fun settingsAreOnlyOfferedAfterAnExplicitUnsuccessfulRequest() {
        assertEquals(LocationAction.WAIT, action(LocationEvent.TAP_RESULT, rationale = true))
        assertEquals(LocationAction.REQUEST, action(LocationEvent.TAP, rationale = true))
        assertEquals(LocationAction.OFFER_APP_SETTINGS, action(LocationEvent.TAP_RESULT, rationale = false))
        assertEquals(LocationAction.WAIT, action(LocationEvent.REFRESH, rationale = false))
    }

    @Test
    fun locationSwitchAndPermissionAreSeparate() {
        assertEquals(LocationAction.OFFER_LOCATION_SETTINGS, action(LocationEvent.TAP, permitted = true, enabled = false))
        assertEquals(LocationAction.OFFER_LOCATION_SETTINGS, action(LocationEvent.TAP_RESULT, permitted = true, enabled = false))
        assertEquals(LocationAction.TRACK, action(LocationEvent.TAP_RESULT, permitted = true))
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
