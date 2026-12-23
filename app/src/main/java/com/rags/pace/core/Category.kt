package com.rags.pace.core

import java.time.LocalDateTime

/** What a spend was for. Buckets say which pot paid; categories say where the money went. */
enum class Category(val label: String, val emoji: String) {
    FOOD("Food", "🍔"),
    TRAVEL("Travel", "🚕"),
    GROCERIES("Groceries", "🛒"),
    SHOPPING("Shopping", "🛍️"),
    BILLS("Bills", "📄"),
    FUN("Fun", "🎬"),
    HEALTH("Health", "💊"),
    OTHER("Other", "💸");

    companion object {
        fun of(name: String?): Category? = entries.firstOrNull { it.name == name }
    }
}

/** Guesses a category from a payee name or note. The user's own choice always wins over this. */
object Categorizer {
    private val rules: List<Pair<Category, List<String>>> = listOf(
        Category.FOOD to listOf(
            "swiggy", "zomato", "restaurant", "cafe", "coffee", "biryani", "pizza", "burger", "chai", "tea",
            "bakery", "mess", "canteen", "dhaba", "kitchen", "foods", "food", "kfc", "mcdonald", "dominos",
            "snacks", "juice", "tiffin", "hotel", "bar", "lunch", "dinner", "breakfast", "sweets", "momos",
        ),
        Category.TRAVEL to listOf(
            "uber", "ola", "rapido", "auto", "metro", "irctc", "redbus", "petrol", "fuel", "cab", "taxi",
            "bus", "train", "flight", "toll", "parking", "yulu", "bounce",
        ),
        Category.GROCERIES to listOf(
            "blinkit", "zepto", "instamart", "bigbasket", "dmart", "kirana", "supermarket", "grocery",
            "groceries", "mart", "provision", "general store", "vegetables", "fruits", "dairy", "milk",
        ),
        Category.SHOPPING to listOf(
            "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "decathlon", "clothing", "fashion",
            "electronics", "mall", "stationery", "xerox",
        ),
        Category.BILLS to listOf(
            "recharge", "jio", "airtel", "vi", "bsnl", "electricity", "bill", "netflix", "spotify", "hotstar",
            "subscription", "broadband", "wifi", "rent", "fees", "laundry",
        ),
        Category.FUN to listOf(
            "bookmyshow", "pvr", "inox", "movie", "cinema", "game", "gaming", "bowling", "arcade", "club",
            "concert", "event", "trampoline",
        ),
        Category.HEALTH to listOf(
            "pharmacy", "medical", "medicals", "apollo", "medplus", "hospital", "clinic", "doctor", "lab",
            "gym", "chemist",
        ),
    )

    fun guess(text: String): Category {
        val words = " " + text.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim() + " "
        val squashed = words.replace(" ", "")
        return rules.firstOrNull { (_, keys) ->
            keys.any { key ->
                // Short words must stand alone ("vi", "tea"); longer ones may sit inside a
                // run-together payee name ("paradisebiryani").
                words.contains(" $key ") || (key.length >= 5 && squashed.contains(key.replace(" ", "")))
            }
        }?.first ?: Category.OTHER
    }
}

/** One line of Google Pay history from a Google Takeout export. */
data class GPayEntry(
    val paise: Long,
    val isDebit: Boolean,
    val payee: String,
    val time: LocalDateTime,
    /** True when [time] is in UTC (the JSON export); false when it is local time (the HTML export). */
    val utc: Boolean,
)

/**
 * Reads the "My Activity" file for Google Pay from Google Takeout, in HTML or JSON.
 * Entries look like "Paid ₹199.00 to FRND using Bank Account XXXXXX3092" followed by a time.
 */
object GPayImport {
    private val entry = Regex(
        """(Paid|Sent|Received) ₹ ?([0-9][0-9,]*(?:\.[0-9]{1,2})?)(?: (?:to|from) ([^\n"]+?))?(?= using |"|\n|$)"""
    )
    private val iso = Regex("""(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})""")
    private val monthFirst = Regex("""([A-Z][a-z]{2})[a-z]* (\d{1,2}), (\d{4}), (\d{1,2}):(\d{2}):(\d{2}) ?([AP]M)?""")
    private val dayFirst = Regex("""(\d{1,2}) ([A-Z][a-z]{2})[a-z]* (\d{4}), (\d{1,2}):(\d{2}):(\d{2}) ?([AP]M)?""")
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun parse(raw: String): List<GPayEntry> {
        val text = raw
            .replace("\\u20b9", "₹").replace("\\u202f", " ").replace("\\u00a0", " ")
            .replace("&nbsp;", " ").replace("&#8239;", " ").replace("&amp;", "&")
            .replace('\u202f', ' ').replace('\u00a0', ' ')
            .replace(Regex("<[^>]+>"), "\n")
        return entry.findAll(text).mapNotNull { m ->
            val paise = m.groupValues[2].replace(",", "").toBigDecimalOrNull()
                ?.movePointRight(2)?.toLong()?.takeIf { it > 0 } ?: return@mapNotNull null
            val after = text.substring(m.range.last + 1, minOf(text.length, m.range.last + 400))
            val (time, utc) = timeIn(after) ?: return@mapNotNull null
            GPayEntry(
                paise = paise,
                isDebit = m.groupValues[1] != "Received",
                payee = m.groupValues[3].trim(),
                time = time,
                utc = utc,
            )
        }.toList()
    }

    /** The first timestamp in [text], in whichever of the known formats comes first. */
    private fun timeIn(text: String): Pair<LocalDateTime, Boolean>? {
        val candidates = listOfNotNull(
            iso.find(text)?.let { it.range.first to (runCatching { LocalDateTime.parse(it.groupValues[1]) }.getOrNull() to true) },
            monthFirst.find(text)?.let { m ->
                val g = m.groupValues
                m.range.first to (build(g[3], g[1], g[2], g[4], g[5], g[6], g[7]) to false)
            },
            dayFirst.find(text)?.let { m ->
                val g = m.groupValues
                m.range.first to (build(g[3], g[2], g[1], g[4], g[5], g[6], g[7]) to false)
            },
        )
        val best = candidates.filter { it.second.first != null }.minByOrNull { it.first } ?: return null
        return best.second.first!! to best.second.second
    }

    private fun build(year: String, month: String, day: String, hour: String, minute: String, second: String, half: String): LocalDateTime? {
        val monthNumber = months.indexOf(month.lowercase()) + 1
        if (monthNumber == 0) return null
        var h = hour.toInt()
        if (half == "PM" && h < 12) h += 12
        if (half == "AM" && h == 12) h = 0
        return runCatching {
            LocalDateTime.of(year.toInt(), monthNumber, day.toInt(), h, minute.toInt(), second.toInt())
        }.getOrNull()
    }
}
