package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnowflakeResultsTest {
    @Test
    fun openingPassageSupportBringsTheStorageCardIntoTheTopThree() {
        val ids = listOf("0415", "0785", "0007", "0118")
        val first = floatArrayOf(0.4687f, 0.4275f, 0.4134f, 0.4661f)
        val best = floatArrayOf(0.4989f, 0.4917f, 0.4898f, 0.4752f)
        val scores = FloatArray(ids.size) { SnowflakeResults.cardScore(first[it], best[it]) }
        val result = SnowflakeResults.rank(ids, scores)
        assertEquals(listOf("0415", "0785", "0118"), result.cardIds)
        assertFalse(result.showEvidenceNotice)
    }

    @Test
    fun oneModeratelyRelatedZipperCardShowsANotice() {
        val result = SnowflakeResults.rank(listOf("0047", "0754", "0428"), floatArrayOf(0.4175f, 0.3195f, 0.3108f))
        assertTrue(result.showEvidenceNotice)
        assertEquals(listOf("0047", "0754", "0428"), result.cardIds)
    }

    @Test
    fun strongStandaloneMatchDoesNotNeedAdditionalRelatedCards() {
        assertFalse(SnowflakeResults.rank(listOf("a", "b", "c"), floatArrayOf(0.56f, 0.1f, 0.1f)).showEvidenceNotice)
    }

    @Test
    fun juniperShelfReservationShowsEvidenceNoticeAndKeepsRelatedCards() {
        // Highest single-passage scores from the Day 10 run.
        val result = SnowflakeResults.rank(listOf("0123", "0393", "0626"), floatArrayOf(0.28761f, 0.29856f, 0.28980f))
        assertTrue(result.showEvidenceNotice)
        assertEquals(listOf("0393", "0626", "0123"), result.cardIds)
    }

    @Test
    fun campsitePassageRemainsFirstWithoutEvidenceNotice() {
        val result = SnowflakeResults.rank(listOf("0601", "0821", "0822"), floatArrayOf(0.39410f, 0.38568f, 0.37816f))
        assertFalse(result.showEvidenceNotice)
        assertEquals(listOf("0601", "0821", "0822"), result.cardIds)
    }
}
