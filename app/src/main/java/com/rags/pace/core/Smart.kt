package com.rags.pace.core

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.sqrt

/** Range of Daily money likely to be left when the cycle ends. Negative means running short. */
data class Forecast(val lowPaise: Long, val highPaise: Long)

/** One spend as the question answerer sees it. */
data class AskItem(val date: LocalDate, val paise: Long, val category: Category, val label: String)

/** Small on-phone inference. Nothing here leaves the device. */
object Smart {
    // Words too common in payee names to say anything about what the payee sells.
    private val filler = setOf(
        "india", "private", "limited", "store", "stores", "shop", "services", "enterprises", "sons",
        "okaxis", "oksbi", "okhdfcbank", "okicici", "paytm", "paytmqr", "gpay", "bharatpe",
    )

    private fun tokens(text: String): Set<String> =
        text.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length >= 2 && it !in filler }.toSet()

    /**
     * The category the user gave to a payee with nearly the same name: "Paradise Biryani Kukatpally"
     * learns from "Paradise Biryani". One name must contain the whole of the other, and share at least
     * two words with it, so "Lakshmi Medicals" learns nothing from "Lakshmi Tiffins" or "Lakshmi".
     * UPI IDs are left out: "ravi-1@okaxis" and "ravi-2@okaxis" are different people.
     */
    fun similarCategory(label: String, overrides: Map<String, String>): String? {
        val mine = tokens(label)
        if (mine.isEmpty() || '@' in label) return null
        return overrides.entries.filter { '@' !in it.key }.mapNotNull { (key, category) ->
            val theirs = tokens(key)
            val shared = mine intersect theirs
            val extra = (mine union theirs) - shared
            val sameName = shared.size == minOf(mine.size, theirs.size) && (shared.size >= 2 || extra.isEmpty())
            // An extra word that names a trade makes it a different business: "Ravi Kumar Medicals".
            if (shared.isNotEmpty() && sameName && Categorizer.match(extra.joinToString(" ")) == null) {
                shared.size to category
            } else {
                null
            }
        }.maxByOrNull { it.first }?.second
    }

    /** Several payments in a short while adding up to two normal days looks like an outing. */
    fun looksLikeOuting(recentPaise: List<Long>, normalDayPaise: Long): Boolean =
        normalDayPaise > 0 && recentPaise.size >= 2 && recentPaise.sum() >= normalDayPaise * 2

    /**
     * Projects Daily spending over the days after today from the days so far, with a
     * spread of one standard deviation. Null until there are five days to learn from.
     */
    fun forecast(dailyLeftPaise: Long, daysAfterToday: Int, perDayPaise: List<Long>): Forecast? {
        if (perDayPaise.size < 5 || daysAfterToday <= 0) return null
        val mean = perDayPaise.average()
        val sd = sqrt(perDayPaise.map { (it - mean) * (it - mean) }.average())
        val expected = dailyLeftPaise - mean * daysAfterToday
        val spread = sd * sqrt(daysAfterToday.toDouble())
        return Forecast((expected - spread).toLong(), (expected + spread).toLong())
    }
}

/** Answers plain questions about spending, such as "how much on food this week?". */
object Ask {
    private val lastDays = Regex("""last (\d{1,3}) days""")

    fun answer(question: String, items: List<AskItem>, today: LocalDate): String {
        val q = " " + question.lowercase().replace(Regex("[^a-z0-9 ]+"), " ") + " "
        if (q.isBlank()) return "Ask something like: how much did I spend on food this week?"

        val monday = today.with(DayOfWeek.MONDAY)
        val days = lastDays.find(q)?.groupValues?.get(1)?.toLongOrNull()
        val (from, to, period) = when {
            " yesterday " in q -> Triple(today.minusDays(1), today.minusDays(1), "yesterday")
            " today " in q -> Triple(today, today, "today")
            " last week " in q -> Triple(monday.minusDays(7), monday.minusDays(1), "last week")
            " week " in q -> Triple(monday, today, "this week")
            " last month " in q -> {
                val first = today.withDayOfMonth(1).minusMonths(1)
                Triple(first, first.plusMonths(1).minusDays(1), "last month")
            }
            days != null && days > 0 -> Triple(today.minusDays(days - 1), today, "in the last $days days")
            else -> Triple(today.withDayOfMonth(1), today, "this month")
        }
        val inPeriod = items.filter { !it.date.isBefore(from) && !it.date.isAfter(to) }

        // A payee named in the question wins over a category.
        val payee = items.map { it.label }.distinct()
            .filter { it.length >= 3 }
            .sortedByDescending { it.length }
            .firstOrNull { " ${it.lowercase()} " in q || (it.length >= 5 && it.lowercase() in q) }
        val category = if (payee != null) null else
            Category.entries.firstOrNull { it != Category.OTHER && " ${it.label.lowercase()} " in q }
                ?: Categorizer.guess(q).takeIf { it != Category.OTHER }

        val matched = when {
            payee != null -> inPeriod.filter { it.label.equals(payee, ignoreCase = true) }
            category != null -> inPeriod.filter { it.category == category }
            else -> inPeriod
        }
        val scope = when {
            payee != null -> " at $payee"
            category != null -> " on ${category.label.lowercase()}"
            else -> ""
        }
        if (matched.isEmpty()) return "Nothing logged$scope $period."

        val total = matched.sumOf { it.paise }
        val count = matched.size
        val payments = if (count == 1) "1 payment" else "$count payments"
        return when {
            " how many " in q || " times " in q || " count " in q ->
                "$payments$scope $period, totalling ${rupees(total)}."
            " biggest " in q || " largest " in q || " highest " in q || " most expensive " in q -> {
                val top = matched.maxByOrNull { it.paise }!!
                "The biggest$scope $period was ${rupees(top.paise)} at ${top.label} on ${top.date.dayOfMonth} " +
                    top.date.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() } + "."
            }
            " average " in q || " per day " in q || " a day " in q -> {
                val span = ChronoUnit.DAYS.between(from, to) + 1
                "About ${rupees(total / span)} a day$scope $period (${rupees(total)} over $span days)."
            }
            else -> "You spent ${rupees(total)}$scope $period, across $payments."
        }
    }

    /** One decimal place, for sentences. */
    fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)
}
