package ai.unplugged.posa

internal data class SnowflakeResults(val cardIds: List<String>, val showEvidenceNotice: Boolean) {
    companion object {
        // Calibrated on the bundled Snowflake index. The notice never removes related cards.
        private const val EVIDENCE_NOTICE_COSINE = 0.35f

        fun rank(ids: List<String>, scores: FloatArray): SnowflakeResults {
            val top = ids.indices.sortedWith(compareByDescending<Int> { scores[it] }.thenBy { ids[it] }).take(3)
            val bestScore = top.firstOrNull()?.let { scores[it] } ?: Float.NEGATIVE_INFINITY
            return SnowflakeResults(top.map { ids[it] }, bestScore < EVIDENCE_NOTICE_COSINE)
        }
    }
}
