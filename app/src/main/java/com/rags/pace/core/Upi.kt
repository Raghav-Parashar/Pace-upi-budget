package com.rags.pace.core

import java.net.URLDecoder
import java.util.Locale

/** A UPI payment code as scanned from a shop or a friend's QR. */
data class UpiLink(
    val raw: String,
    val payeeId: String,
    val payeeName: String,
    /** Present when the QR fixes the amount. */
    val amountPaise: Long?,
    val note: String,
    /** Signed codes must be passed on untouched, or the UPI app may reject them. */
    val signed: Boolean,
    /** The type of business, when the QR states it. See [MerchantCode]. */
    val merchantCode: String? = null,
) {
    val displayName: String get() = payeeName.ifBlank { payeeId }

    /** True when Pace can put the amount into the link, so it need not be typed again. */
    val canCarryAmount: Boolean get() = amountPaise == null && !signed

    /** The link to hand to the UPI app for paying [paise]. */
    fun payUri(paise: Long): String {
        if (!canCarryAmount) return raw
        val amount = String.format(Locale.US, "%.2f", paise / 100.0)
        val currency = if (Upi.params(raw).containsKey("cu")) "" else "&cu=INR"
        return "$raw&am=$amount$currency"
    }
}

enum class UpiStatus { SUCCESS, FAILURE, PENDING, UNKNOWN }

data class UpiResult(val status: UpiStatus, val ref: String?)

object Upi {
    /** Query parameters with lower-cased keys, so "Status" and "status" read the same. */
    fun params(text: String): Map<String, String> =
        text.substringAfter('?', "").split('&').mapNotNull { part ->
            val at = part.indexOf('=')
            if (at <= 0) null else part.substring(0, at).lowercase() to decode(part.substring(at + 1))
        }.toMap()

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (e: IllegalArgumentException) {
        value
    }

    fun parse(text: String): UpiLink? {
        val link = text.trim()
        if (!link.startsWith("upi://pay", ignoreCase = true)) return null
        val p = params(link)
        val payee = p["pa"]?.takeIf { it.isNotBlank() } ?: return null
        return UpiLink(
            raw = link,
            payeeId = payee,
            payeeName = p["pn"].orEmpty(),
            amountPaise = p["am"]?.toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it > 0 },
            note = p["tn"].orEmpty(),
            signed = p.containsKey("sign"),
            merchantCode = MerchantCode.clean(p["mc"]),
        )
    }

    /** Reads what a UPI app hands back after a payment. Apps differ, so this is lenient. */
    fun parseResponse(response: String?): UpiResult {
        if (response.isNullOrBlank()) return UpiResult(UpiStatus.UNKNOWN, null)
        val p = params("?$response")
        val status = when (p["status"]?.lowercase()) {
            "success" -> UpiStatus.SUCCESS
            "failure", "failed" -> UpiStatus.FAILURE
            "submitted", "pending" -> UpiStatus.PENDING
            else -> UpiStatus.UNKNOWN
        }
        val ref = listOf("approvalrefno", "txnid", "txnref")
            .mapNotNull { p[it] }
            .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }
        return UpiResult(status, ref)
    }
}
