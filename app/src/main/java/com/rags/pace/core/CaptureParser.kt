package com.rags.pace.core

import java.math.BigDecimal

data class ParsedPayment(
    val paise: Long,
    val isDebit: Boolean,
    val payee: String?,
    val ref: String?,
)

/**
 * Pulls a payment out of the text of a bank SMS, bank email subject or UPI app
 * notification. Deliberately generic: the exact formats used by DCB Bank and
 * Google Pay get tuned from the in-app capture log once real samples exist.
 */
object CaptureParser {

    private val amount = Regex("""(?i)(?<![A-Za-z])(?:rs\.?|inr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""")
    private val credit = Regex("""(?i)\b(credited|received|paid you|sent you|refund(?:ed)?)\b""")
    private val debit = Regex("""(?i)\b(debited|you paid|paid|sent|spent|withdrawn|payment of)\b""")
    private val notAPayment = Regex("""(?i)\b(otp|one time password|requested|request from|will be debited|is due|due on)\b""")
    private val payee = Regex("""(?i)\b(?:to|towards|at)\s+(?:VPA\s+)?([A-Za-z0-9][A-Za-z0-9 .&@_'-]{1,39}?)(?=\s+(?:on|via|ref|rrn|upi|using|from|for|thru|through)\b|\s*[,;:|(]|\.(?:\s|$)|\s*$)""")
    /** HDFC emails give the name after the UPI ID: "towards VPA ****2265@ybl (SRI TRADERS) on", or without brackets. */
    private val nameAfterVpa = Regex("""(?i)\b(?:to|towards)\s+VPA\s+[A-Za-z0-9.*_-]+@[A-Za-z0-9]+\s+(?:\(([^()\n]{1,80})\)|(?!on\b)([^()\n]{1,80}?)(?=\s+on\b))""")
    private val ref = Regex("""(?i)(?:upi\s*ref(?:erence)?(?:\s*no)?|ref(?:erence)?(?:\s*(?:no|id))?|rrn|utr)\.?[:\s-]*([0-9]{9,14})""")
    private val bankWords = Regex("""(?i)\b(debited|credited|upi|a/c|acct|account|txn|transaction)\b""")

    fun parse(text: String): ParsedPayment? {
        if (notAPayment.containsMatchIn(text)) return null
        val amountMatch = amount.find(text) ?: return null
        val paise = try {
            BigDecimal(amountMatch.groupValues[1].replace(",", "")).movePointRight(2).toLong()
        } catch (e: NumberFormatException) {
            return null
        }
        if (paise <= 0) return null

        val creditAt = credit.find(text)?.range?.first
        val debitAt = debit.find(text)?.range?.first
        val isDebit = when {
            debitAt == null && creditAt == null -> return null
            debitAt == null -> false
            creditAt == null -> true
            else -> debitAt < creditAt
        }
        return ParsedPayment(
            paise = paise,
            isDebit = isDebit,
            payee = (nameAfterVpa.find(text)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }
                ?: payee.find(text)?.groupValues?.get(1))?.trim()?.takeIf { it.isNotBlank() },
            ref = ref.find(text)?.groupValues?.get(1),
        )
    }

    /** True when text has an amount and banking vocabulary, even if parse() gave up. */
    fun looksLikeBanking(text: String): Boolean =
        amount.containsMatchIn(text) && bankWords.containsMatchIn(text)
}

/** Which mailbox an email notification belongs to, when the phone has more than one Gmail account. */
object MailFilter {
    /**
     * [wanted] is the address the user chose, blank for "any". [account] is what Gmail printed on the
     * notification; it names the mailbox whenever more than one account is signed in.
     */
    fun allowed(wanted: String, account: String?): Boolean {
        val want = wanted.trim().lowercase()
        if (want.isEmpty()) return true
        val got = account?.trim()?.lowercase().orEmpty()
        // A phone with a single Gmail account shows no account line, so there is nothing to tell apart.
        if (got.isEmpty()) return true
        return got.contains(want)
    }
}
