package ai.unplugged.posa

internal data class SnowflakeResults(val cardIds: List<String>, val showEvidenceNotice: Boolean) {
    companion object {
        // The opening window includes the card's goal and method. Keep a detailed passage
        // relevant even when its own wording differs from that overview.
        fun cardScore(opening: Float, best: Float): Float = 0.25f * opening + 0.75f * best

        fun rank(ids: List<String>, scores: FloatArray): SnowflakeResults {
            val top = ids.indices.sortedWith(compareByDescending<Int> { scores[it] }.thenBy { ids[it] }).take(3)
            if (top.isEmpty()) return SnowflakeResults(emptyList(), showEvidenceNotice = true)
            // A modest match to one related card can still leave the question unsupported.
            // Preserve a strong standalone match even if its neighbours are weak.
            val strongMatch = scores[top.first()] >= 0.45f
            val meanScore = top.map { scores[it] }.average()
            return SnowflakeResults(top.map { ids[it] }, !strongMatch && meanScore < 0.36)
        }
    }
}
