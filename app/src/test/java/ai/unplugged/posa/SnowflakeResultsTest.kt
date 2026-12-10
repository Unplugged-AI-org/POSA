package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnowflakeResultsTest {
    @Test
    fun juniperShelfReservationShowsEvidenceNoticeAndKeepsRelatedCards() {
        // Top three card IDs and cosine scores for the frozen Day 9 reservation question.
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
