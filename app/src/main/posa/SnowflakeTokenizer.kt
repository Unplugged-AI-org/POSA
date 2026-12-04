package ai.unplugged.posa

import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

/** The uncased BERT normalizer and WordPiece vocabulary shipped with Arctic Embed M v1.5. */
internal class SnowflakeTokenizer(private val vocab: Map<String, Int>) {
    private val unknown = vocab.getValue("[UNK]")

    fun encode(text: String): LongArray {
        val tokens = mutableListOf(vocab.getValue("[CLS]"))
        var start = 0
        // Added special tokens are matched on the original, case-sensitive input.
        for (special in specialTokens.findAll(text)) {
            appendText(text.substring(start, special.range.first), tokens)
            if (tokens.size == MAX_LENGTH - 1) break
            tokens.add(vocab.getValue(special.value))
            start = special.range.last + 1
        }
        if (tokens.size < MAX_LENGTH - 1) appendText(text.substring(start), tokens)
        tokens.add(vocab.getValue("[SEP]"))
        return LongArray(tokens.size) { tokens[it].toLong() }
    }

    private fun appendText(text: String, tokens: MutableList<Int>) {
        val clean = buildString {
            text.codePoints().forEach { cp ->
                when {
                    cp == '\t'.code || cp == '\r'.code || cp == '\n'.code -> append(' ')
                    cp == 0xfffd || Character.getType(cp) in otherCategories -> Unit
                    Character.isWhitespace(cp) || Character.isSpaceChar(cp) -> append(' ')
                    isChinese(cp) -> append(' ').appendCodePoint(cp).append(' ')
                    else -> appendCodePoint(cp)
                }
            }
        }
        val normalized = buildString {
            Normalizer.normalize(clean, Normalizer.Form.NFD).codePoints().forEach { cp ->
                if (Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) {
                    if (isPunctuation(cp)) append(' ')
                    append(String(Character.toChars(cp)).lowercase(Locale.ROOT))
                    if (isPunctuation(cp)) append(' ')
                }
            }
        }
        for (word in normalized.splitToSequence(' ').filter { it.isNotEmpty() }) {
            for (id in wordPieces(word)) {
                if (tokens.size == MAX_LENGTH - 1) return
                tokens.add(id)
            }
        }
    }

    private fun wordPieces(word: String): List<Int> {
        if (word.codePointCount(0, word.length) > 100) return listOf(unknown)
        vocab[word]?.let { return listOf(it) }
        val pieces = mutableListOf<Int>()
        var start = 0
        while (start < word.length) {
            var end = word.length
            var id: Int? = null
            while (end > start) {
                val part = word.substring(start, end)
                id = vocab[if (start == 0) part else "##$part"]
                if (id != null) break
                end = word.offsetByCodePoints(end, -1)
            }
            pieces.add(id ?: return listOf(unknown))
            start = end
        }
        return pieces
    }

    companion object {
        private const val MAX_LENGTH = 512
        private val specialTokens = Regex("""\[(?:PAD|UNK|CLS|SEP|MASK)]""")
        private val otherCategories = setOf(
            Character.CONTROL.toInt(), Character.FORMAT.toInt(), Character.PRIVATE_USE.toInt(),
            Character.SURROGATE.toInt(), Character.UNASSIGNED.toInt(),
        )
        private val punctuationCategories = setOf(
            Character.CONNECTOR_PUNCTUATION.toInt(), Character.DASH_PUNCTUATION.toInt(),
            Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt(),
            Character.INITIAL_QUOTE_PUNCTUATION.toInt(), Character.FINAL_QUOTE_PUNCTUATION.toInt(),
            Character.OTHER_PUNCTUATION.toInt(),
        )

        private fun isPunctuation(cp: Int): Boolean =
            cp in 0x21..0x2f || cp in 0x3a..0x40 || cp in 0x5b..0x60 || cp in 0x7b..0x7e ||
                Character.getType(cp) in punctuationCategories

        private fun isChinese(cp: Int): Boolean =
            cp in 0x4e00..0x9fff || cp in 0x3400..0x4dbf || cp in 0x20000..0x2a6df ||
                cp in 0x2a700..0x2b73f || cp in 0x2b740..0x2b81f || cp in 0x2b820..0x2ceaf ||
                cp in 0xf900..0xfaff || cp in 0x2f800..0x2fa1f

        fun fromJson(json: String): SnowflakeTokenizer {
            val model = JSONObject(json).getJSONObject("model")
            require(model.getString("type") == "WordPiece")
            val vocab = model.getJSONObject("vocab")
            return SnowflakeTokenizer(vocab.keys().asSequence().associateWith { vocab.getInt(it) })
        }
    }
}
