package com.rags.pace.core

import java.io.DataInputStream
import java.io.InputStream
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * A small text classifier that reads a payee's name and says how likely each category is.
 * It knows 2 to 5 letter pieces of about 55,000 Indian shop names, so "tiffin" or "medicals" count
 * even in a name it has never seen. Trained by tools/classifier/train.py; runs on the phone.
 */
class PayeeModel private constructor(
    private val labels: List<Category>,
    /** How sure the model must be before Pace files a payment without asking. */
    val cutoff: Float,
    private val bias: FloatArray,
    private val scale: FloatArray,
    private val pieces: Map<String, Int>,
    private val rarity: FloatArray,
    /** One byte per category for each piece, piece after piece. */
    private val weights: ByteArray,
) {
    /** Every category with its probability, most likely first. */
    fun rank(name: String): List<Pair<Category, Float>> {
        val counts = HashMap<Int, Int>()
        eachPiece(normalise(name)) { piece -> pieces[piece]?.let { counts[it] = (counts[it] ?: 0) + 1 } }

        val scores = DoubleArray(labels.size)
        var squares = 0.0
        counts.forEach { (piece, count) ->
            val value = (1 + ln(count.toDouble())) * rarity[piece]
            squares += value * value
            for (c in labels.indices) scores[c] += value * weights[piece * labels.size + c]
        }
        val length = if (squares > 0) sqrt(squares) else 1.0
        for (c in labels.indices) scores[c] = scores[c] * scale[c] / length + bias[c]

        val top = scores.max()
        val powers = scores.map { exp(it - top) }
        val total = powers.sum()
        return labels.mapIndexed { c, label -> label to (powers[c] / total).toFloat() }.sortedByDescending { it.second }
    }

    companion object {
        const val FILE = "payee_model.bin"
        private const val HEADER = "PACE1"

        /** Must match names.normalise in tools/classifier. */
        fun normalise(text: String): String = text.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

        /** The pieces of each word, padded with a space on both sides, exactly as the trainer cuts them. */
        private inline fun eachPiece(text: String, use: (String) -> Unit) {
            for (word in text.split(' ')) {
                if (word.isEmpty()) continue
                val padded = " $word "
                for (size in 2..5) {
                    if (padded.length <= size) {
                        use(padded)
                        break
                    }
                    for (start in 0..padded.length - size) use(padded.substring(start, start + size))
                }
            }
        }

        fun load(stream: InputStream): PayeeModel = DataInputStream(stream.buffered()).run {
            fun text(length: Int): String = ByteArray(length).also { readFully(it) }.toString(Charsets.US_ASCII)
            require(text(HEADER.length) == HEADER) { "Not a payee model" }
            val labelCount = readUnsignedByte()
            val pieceCount = readUnsignedShort()
            val labels = List(labelCount) { Category.valueOf(text(readUnsignedByte())) }
            val cutoff = readFloat()
            val bias = FloatArray(labelCount) { readFloat() }
            val scale = FloatArray(labelCount) { readFloat() }
            val pieces = HashMap<String, Int>(pieceCount * 2)
            val rarity = FloatArray(pieceCount)
            val weights = ByteArray(pieceCount * labelCount)
            for (i in 0 until pieceCount) {
                pieces[text(readUnsignedByte())] = i
                rarity[i] = readFloat()
                readFully(weights, i * labelCount, labelCount)
            }
            PayeeModel(labels, cutoff, bias, scale, pieces, rarity, weights)
        }
    }
}
