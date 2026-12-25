package com.rags.pace.core

import java.util.concurrent.ConcurrentHashMap

/** How Pace arrived at a category, strongest evidence first. */
enum class CategorySource {
    /** The user chose it for this payee. */
    YOU,

    /** The user chose it for a payee with nearly the same name. */
    SIMILAR,

    /** The shop's QR code states its type of business. */
    QR,

    /** A known brand or a telling word in the name or note. */
    NAME,

    /** The payee model was sure enough. */
    MODEL,

    /** Nothing was sure enough. The category is Other until the user says. */
    UNSURE,
}

data class CategoryGuess(
    val category: Category,
    val source: CategorySource,
    val confidence: Float = 1f,
    /** When unsure, the two likeliest categories, to offer as buttons. */
    val options: List<Category> = emptyList(),
)

/** Decides what a payment was for. [model] is null until it has loaded, or if it could not be read. */
class Classifier(private val model: PayeeModel?) {
    private data class Payment(val payee: String, val payeeId: String, val note: String, val merchantCode: String?)
    private class Memory(val choices: Map<String, String>) {
        val guesses = ConcurrentHashMap<Payment, CategoryGuess>()
    }

    // Screens ask about every payment many times over, so answers are kept until the user's choices change.
    @Volatile private var memory = Memory(emptyMap())
    private val ranked = ConcurrentHashMap<String, List<Pair<Category, Float>>>()

    /** [choices] are the user's own categories, keyed by lower-cased UPI ID, payee or note. */
    fun decide(
        payee: String,
        payeeId: String = "",
        note: String = "",
        merchantCode: String? = null,
        choices: Map<String, String> = emptyMap(),
    ): CategoryGuess {
        val known = memory.takeIf { it.choices === choices } ?: Memory(choices).also { memory = it }
        return known.guesses.getOrPut(Payment(payee, payeeId, note, merchantCode)) {
            workOut(payee, payeeId, note, merchantCode, choices)
        }
    }

    private fun workOut(
        payee: String,
        payeeId: String,
        note: String,
        merchantCode: String?,
        choices: Map<String, String>,
    ): CategoryGuess {
        val label = payee.ifBlank { note }
        val chosen = keysFor(label.ifBlank { NAMELESS }, payeeId).firstNotNullOfOrNull { Category.of(choices[it]) }
        if (chosen != null) return CategoryGuess(chosen, CategorySource.YOU)
        Category.of(Smart.similarCategory(label, choices))?.let { return CategoryGuess(it, CategorySource.SIMILAR) }
        MerchantCode.category(merchantCode)?.let { return CategoryGuess(it, CategorySource.QR) }
        Categorizer.match("$payee $note")?.let { return CategoryGuess(it, CategorySource.NAME) }

        if (label.isBlank() || model == null) return CategoryGuess(Category.OTHER, CategorySource.UNSURE, 0f)
        val ranking = readable(label).let { name -> ranked.getOrPut(name) { model.rank(name) } }
        val (best, confidence) = ranking.first()
        return if (confidence >= model.cutoff && best != Category.OTHER) {
            CategoryGuess(best, CategorySource.MODEL, confidence)
        } else {
            CategoryGuess(Category.OTHER, CategorySource.UNSURE, confidence, ranking.take(2).map { it.first })
        }
    }

    companion object {
        /** What an entry with neither payee nor note is called, and so where a choice for it is stored. */
        const val NAMELESS = "Spend"

        private val upiId = Regex("""[A-Za-z0-9._-]{2,}@[A-Za-z][A-Za-z0-9]+""")
        private val counterId = Regex("""(?i)(paytmqr|paytm|bharatpe|gpay|phonepe|q)[-.]?[0-9a-z]*[0-9]{4,}[0-9a-z]*""")

        /** Where a choice for this payee is stored. The UPI ID comes first because names are shared. */
        fun keysFor(label: String, payeeId: String): List<String> =
            listOf(payeeId, label).map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct()

        /** The payee itself when a notification names it by UPI ID instead of by name. */
        fun upiIdIn(payee: String): String = payee.trim().takeIf { upiId.matches(it) }.orEmpty()

        /** Drops the bank handle, and IDs such as "paytmqr28100505" that say nothing about the shop. */
        private fun readable(label: String): String {
            if (!upiId.matches(label.trim())) return label
            val name = label.trim().substringBefore('@')
            return if (counterId.matches(name) || name.none(Char::isLetter)) "" else name
        }
    }
}
