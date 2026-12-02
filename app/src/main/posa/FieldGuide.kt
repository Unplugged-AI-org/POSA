package ai.unplugged.posa

import java.text.Normalizer
import java.util.Locale
import org.json.JSONArray

data class FieldCard(
    val id: String,
    val title: String,
    val body: String,
    val summary: String,
)

class FieldGuide(cards: List<FieldCard>) {
    private data class Entry(
        val card: FieldCard,
        val titleTerms: List<String>,
        val title: Map<String, Int>,
        val summary: Map<String, Int>,
        val body: Map<String, Int>,
    )

    private val entries = cards.map { card ->
        val title = words(card.title)
        Entry(
            card, title.filterNot { it in stopWords }, counts(title),
            counts(words(card.summary)), counts(words(card.body)),
        )
    }

    fun search(query: String): List<FieldCard> {
        val terms = words(query).filterNot { it in stopWords }.distinct()
        if (terms.isEmpty()) return emptyList()

        return entries.mapNotNull { entry ->
            var score = 0.0
            for (term in terms) {
                val termScore = 6 * termWeight(entry.title[term]) +
                    3 * termWeight(entry.summary[term]) + termWeight(entry.body[term])
                if (termScore == 0.0) return@mapNotNull null
                score += termScore
            }
            if (entry.titleTerms == terms) score += 10
            entry.card to score
        }.sortedWith(compareByDescending<Pair<FieldCard, Double>> { it.second }
            .thenBy { it.first.title.length }
            .thenBy { it.first.title }
            .thenBy { it.first.id })
            .map { it.first }
    }

    companion object {
        const val ASSET_PATH = "cards/field-guide.json"
        private val accents = Regex("\\p{M}+")
        private val token = Regex("[\\p{L}\\p{N}]+")
        private val stopWords = setOf(
            "a", "an", "and", "are", "at", "be", "can", "do", "does", "for", "from", "how",
            "i", "in", "is", "it", "me", "my", "of", "on", "or", "the", "to", "what", "with",
        )

        private fun counts(terms: List<String>): Map<String, Int> = terms.groupingBy { it }.eachCount()

        // Repetition helps with topicality, with diminishing returns in long cards.
        private fun termWeight(count: Int?): Double = if (count == null) 0.0 else count / (1.2 + count)

        private fun words(text: String): List<String> {
            val normalized = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            return token.findAll(accents.replace(normalized, "")).map { it.value }.toList()
        }

        fun fromJson(text: String): FieldGuide {
            val cards = JSONArray(text)
            return FieldGuide(List(cards.length()) { index ->
                val item = cards.getJSONObject(index)
                FieldCard(
                    item.getString("id"), item.getString("title"), item.getString("body"),
                    item.getString("summary"),
                )
            })
        }
    }
}
