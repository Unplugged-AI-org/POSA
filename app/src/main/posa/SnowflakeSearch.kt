package ai.unplugged.posa

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.res.AssetManager
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer
import java.nio.channels.FileChannel
import kotlin.math.sqrt
import org.json.JSONObject

class SnowflakeSearch private constructor(
    private val tokenizer: SnowflakeTokenizer,
    private val environment: OrtEnvironment,
    private val session: OrtSession,
    private val vectors: FloatArray,
    private val ids: List<String>,
    private val offsets: IntArray,
) : Closeable {
    private var closed = false

    fun search(query: String): List<String> = searchWithEvidence(query).cardIds

    @Synchronized
    internal fun searchWithEvidence(query: String): SnowflakeResults {
        check(!closed) { "Search session is closed." }
        if (query.isBlank()) return SnowflakeResults(emptyList(), showEvidenceNotice = true)
        val tokens = tokenizer.encode(QUERY_PREFIX + query)
        val vector = encode(tokens)
        val norm = sqrt(vector.fold(0f) { sum, value -> sum + value * value })
        check(norm.isFinite() && norm > 0f) { "The query encoder returned an invalid vector." }
        for (i in vector.indices) vector[i] /= norm

        val scores = FloatArray(ids.size)
        for (card in ids.indices) {
            var best = Float.NEGATIVE_INFINITY
            var opening = 0f
            var window = offsets[card]
            while (window < offsets[card + 1]) {
                var cosine = 0f
                for (i in vector.indices) cosine += vectors[window + i] * vector[i]
                if (window == offsets[card]) opening = cosine
                best = maxOf(best, cosine)
                window += DIMENSIONS
            }
            scores[card] = SnowflakeResults.cardScore(opening, best)
        }
        return SnowflakeResults.rank(ids, scores)
    }

    // A single unpadded query uses only input IDs and an all-ones attention mask.
    // The reference pools the first token of token_embeddings (CLS).
    private fun encode(tokens: LongArray): FloatArray {
        val shape = longArrayOf(1, tokens.size.toLong())
        OnnxTensor.createTensor(environment, LongBuffer.wrap(tokens), shape).use { input ->
            val mask = LongBuffer.wrap(LongArray(tokens.size) { 1L })
            OnnxTensor.createTensor(environment, mask, shape).use { attention ->
                val inputs = mapOf("input_ids" to input, "attention_mask" to attention)
                session.run(inputs, setOf("token_embeddings")).use { result ->
                    val output = result[0] as OnnxTensor
                    val hidden = output.floatBuffer
                    check(hidden.remaining() == tokens.size * DIMENSIONS) { "Unexpected query encoder output shape." }
                    return FloatArray(DIMENSIONS).also { hidden.get(it) }
                }
            }
        }
    }

    @Synchronized
    override fun close() {
        if (!closed) {
            session.close()
            closed = true
        }
    }

    companion object {
        private const val ROOT = "retrieval/snowflake"
        private const val DIMENSIONS = 768
        private const val QUERY_PREFIX = "Represent this sentence for searching relevant passages: "

        @JvmStatic
        fun open(assets: AssetManager): SnowflakeSearch {
            val tokenizer = SnowflakeTokenizer.fromJson(readText(assets, "tokenizer.json"))
            val cards = JSONObject(readText(assets, "cards.json"))
            val cardIds = cards.getJSONArray("ids")
            val ids = List(cardIds.length()) { cardIds.getString(it) }
            val starts = cards.getJSONArray("starts")
            val index = mapAsset(assets, "index.f32").order(ByteOrder.LITTLE_ENDIAN)
            require(ids.size >= 3 && ids.distinct().size == ids.size && starts.length() == ids.size)
            require(index.remaining() % (DIMENSIONS * Float.SIZE_BYTES) == 0)
            val windows = index.remaining() / (DIMENSIONS * Float.SIZE_BYTES)
            val offsets = IntArray(ids.size + 1)
            var previous = -1
            for (i in ids.indices) {
                val row = starts.getInt(i)
                require(row > previous && row < windows && (i != 0 || row == 0)) { "Invalid card window index." }
                offsets[i] = row * DIMENSIONS
                previous = row
            }
            offsets[ids.size] = windows * DIMENSIONS
            val vectors = FloatArray(offsets.last())
            index.asFloatBuffer().get(vectors)

            val environment = OrtEnvironment.getEnvironment()
            val session = OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(2)
                options.setInterOpNumThreads(1)
                environment.createSession(mapAsset(assets, "model_int8.onnx"), options)
            }
            return SnowflakeSearch(tokenizer, environment, session, vectors, ids, offsets)
        }

        private fun readText(assets: AssetManager, name: String): String =
            assets.open("$ROOT/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }

        private fun mapAsset(assets: AssetManager, name: String): ByteBuffer =
            assets.openFd("$ROOT/$name").use { descriptor ->
                descriptor.createInputStream().use { stream ->
                    stream.channel.map(FileChannel.MapMode.READ_ONLY, descriptor.startOffset, descriptor.length)
                }
            }
    }
}
