package ai.unplugged.posa

import org.json.JSONArray

data class FieldCard(
    val id: String,
    val title: String,
    val body: String,
    val summary: String,
)

class FieldGuide(cards: List<FieldCard>) {
    private val cardsById = cards.associateBy { it.id }

    fun cardsInRankOrder(ids: List<String>): List<FieldCard> = ids.map(cardsById::getValue)

    companion object {
        const val ASSET_PATH = "cards/field-guide.json"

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
