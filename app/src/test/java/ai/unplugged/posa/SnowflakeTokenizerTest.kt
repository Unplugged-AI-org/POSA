package ai.unplugged.posa

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class SnowflakeTokenizerTest {
    // A slice of the frozen Arctic Embed vocabulary with the original token IDs.
    private val tokenizer = SnowflakeTokenizer(mapOf(
        "[UNK]" to 100, "[CLS]" to 101, "[SEP]" to 102, "[MASK]" to 103,
        "!" to 999, "?" to 1029, "[" to 1031, "]" to 1033, "a" to 1037, "b" to 1038,
        "水" to 1893, "re" to 2128, "##ting" to 3436, "##dra" to 7265,
        "mask" to 7308, "cafe" to 7668, "##hy" to 10536,
    ))

    @Test
    fun matchesPublishedTokenizerOnAccentsPunctuationAndSubwords() {
        assertArrayEquals(
            longArrayOf(101, 7668, 1029, 2128, 10536, 7265, 3436, 999, 103, 1893, 102),
            tokenizer.encode("CÁFÉ? rehydrating! [MASK]水"),
        )
    }

    @Test
    fun matchesLiteralSpecialTokensBeforeLowercasing() {
        assertArrayEquals(
            longArrayOf(101, 1037, 103, 1038, 1031, 7308, 1033, 102),
            tokenizer.encode("a[MASK]b [mask]"),
        )
    }

    @Test
    fun unknownWordReplacesAllItsPiecesAndTruncationPreservesSeparator() {
        assertArrayEquals(longArrayOf(101, 100, 102), tokenizer.encode("rehydratingxyz"))
        val expected = LongArray(512) { 1037L }
        expected[0] = 101
        expected[511] = 102
        assertArrayEquals(expected, tokenizer.encode("a ".repeat(550)))
    }
}
