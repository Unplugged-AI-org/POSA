package ai.unplugged.posa

import java.io.InputStream
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

data class ReviewedSource(
    val title: String,
    val section: String,
    val publisher: String,
    val url: String,
    val excerpt: String,
)

data class ReviewedCard(
    val id: String,
    val title: String,
    val summary: String,
    val steps: List<String>,
    val source: ReviewedSource,
)

class ReviewedCatalog private constructor(
    val exampleQuestion: String,
    private val questions: Set<String>,
    private val card: ReviewedCard,
) {
    fun match(question: String): ReviewedCard? = card.takeIf { normalize(question) in questions }

    companion object {
        const val ASSET_PATH = "cards/basic-supplies.xml"
        private val separators = Regex("[\\s\\p{Punct}]+")

        private fun normalize(question: String): String =
            question.lowercase(Locale.ROOT).replace(separators, " ").trim()

        fun load(input: InputStream): ReviewedCatalog {
            val root = input.use { DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it).documentElement }
            val questions = root.elements("question").map { it.textContent.trim() }
            val source = root.elements("source").single()
            val card = ReviewedCard(
                id = root.getAttribute("id"),
                title = root.getAttribute("title"),
                summary = root.elements("summary").single().textContent.trim(),
                steps = root.elements("step").map { it.textContent.trim() },
                source = ReviewedSource(
                    title = source.getAttribute("title"),
                    section = source.getAttribute("section"),
                    publisher = source.getAttribute("publisher"),
                    url = source.getAttribute("url"),
                    excerpt = source.elements("excerpt").single().textContent.trim(),
                ),
            )
            return ReviewedCatalog(questions.first(), questions.map(::normalize).toSet(), card)
        }

        private fun Element.elements(tag: String): List<Element> {
            val nodes = getElementsByTagName(tag)
            return List(nodes.length) { nodes.item(it) as Element }
        }
    }
}
