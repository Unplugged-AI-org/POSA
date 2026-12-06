package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FieldGuideTest {
    private val creek = FieldCard("0100", "Camp", "Creek sites", "Assess the bank.")
    private val ridge = FieldCard("0101", "Camp", "Ridge sites", "Check exposure.")
    private val trail = FieldCard("0102", "Trail", "Trail sites", "Look for durable ground.")
    private val guide = FieldGuide(listOf(creek, ridge, trail))

    @Test
    fun resolvesSemanticRanksByIdEvenWhenCardTitlesMatch() {
        assertEquals(listOf(trail, ridge, creek), guide.cardsInRankOrder(listOf("0102", "0101", "0100")))
    }

    @Test
    fun unknownRankedCardSignalsCatalogMismatch() {
        assertThrows(NoSuchElementException::class.java) { guide.cardsInRankOrder(listOf("0100", "missing")) }
    }
}
