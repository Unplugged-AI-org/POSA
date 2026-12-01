package ai.unplugged.posa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewedCatalogTest {
    private val catalog = ReviewedCatalog.load(
        requireNotNull(javaClass.classLoader?.getResourceAsStream(ReviewedCatalog.ASSET_PATH))
    )

    @Test
    fun sampleQuestionReturnsReviewedAnswerAndReadableSource() {
        assertEquals("What basic items belong in an emergency supply kit?", catalog.exampleQuestion)
        val answer = requireNotNull(catalog.match(catalog.exampleQuestion))
        assertEquals("kit.basic-supplies", answer.id)
        assertTrue(answer.summary.contains("extra batteries"))
        assertEquals(2, answer.steps.size)
        assertEquals("Build A Kit", answer.source.title)
        assertEquals("Ready.gov", answer.source.publisher)
        assertEquals("https://www.ready.gov/kit", answer.source.url)
        assertTrue(answer.source.excerpt.startsWith("To assemble your kit store items in airtight plastic bags"))
        assertTrue(answer.source.excerpt.contains("Extra batteries"))
    }

    @Test
    fun reviewedParaphrasesTolerateCaseSpacingAndPunctuation() {
        val questions = listOf(
            "WHAT should a basic   emergency kit INCLUDE??",
            "Which supplies do I need in a disaster kit?",
            "Give me a basic emergency kit checklist",
            " What should I pack in a general emergency supply kit? ",
        )
        questions.forEach { assertEquals(it, "kit.basic-supplies", catalog.match(it)?.id) }
    }

    @Test
    fun unknownAndMoreSpecificQuestionsHaveNoReviewedAnswer() {
        val questions = listOf(
            "",
            "Where can I refill my water bottle on this trail?",
            "What should a basic emergency kit include for my infant?",
            "What should a basic emergency kit not include?",
            "What basic items belong in an emergency supply kit and where should I store it?",
        )
        questions.forEach { assertNull(it, catalog.match(it)) }
    }
}
