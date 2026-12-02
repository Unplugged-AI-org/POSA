package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FieldGuideTest {
    private fun card(id: String, title: String, body: String, summary: String = "") =
        FieldCard(id, title, body, summary)

    private val guide = FieldGuide(listOf(
        card("body", "Camp checklist", "Pack shelter and a map."),
        card("title", "Shelter", "Check tent seams."),
        card("summary", "Tents", "Carry a groundsheet.", "shelter"),
        card("compound", "Alpine shelters", "Compare a cabin and a hut."),
    ))

    @Test
    fun titleThenSummaryThenBodyAcrossAllMatches() {
        assertEquals(listOf("title", "summary", "body"), guide.search("Shélter!?").map { it.id })
    }

    @Test
    fun topicAppearingThroughoutCardOutranksIncidentalVerbInShortTitle() {
        val incidental = card("match", "Shelter a match", "A tip for matches.", "Shield a match from wind.")
        val relevant = card(
            "camp", "Choose a shelter for camp", "Compare shelter sites. Find shelter near camp.",
            "Choose a shelter site for the night.",
        )
        assertEquals(listOf("camp", "match"), FieldGuide(listOf(incidental, relevant)).search("shelter").map { it.id })
    }

    @Test
    fun excludesMissingTermsAndWordFragments() {
        assertEquals(listOf("body"), guide.search("the map and shelter").map { it.id })
        assertTrue(guide.search("shelter quasar").isEmpty())
        assertTrue(guide.search("shel").isEmpty())
        assertTrue(guide.search("in the").isEmpty())
        assertTrue(guide.search("").isEmpty())
    }

    @Test
    fun identicalTitlesAreSeparateAndDeterministic() {
        val repeated = FieldGuide(listOf(card("b", "Camp", "Second"), card("a", "Camp", "First")))
        assertEquals(listOf("a", "b"), repeated.search("camp camp").map { it.id })
    }
}
