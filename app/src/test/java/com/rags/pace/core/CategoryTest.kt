package com.rags.pace.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class CategorizerTest {
    @Test
    fun guessesFromPayeeNamesAndNotes() {
        assertEquals(Category.FOOD, Categorizer.guess("Paradise Biryani"))
        assertEquals(Category.FOOD, Categorizer.guess("paradisebiryani@okaxis"))
        assertEquals(Category.FOOD, Categorizer.guess("Chai"))
        assertEquals(Category.TRAVEL, Categorizer.guess("Auto"))
        assertEquals(Category.TRAVEL, Categorizer.guess("Uber India Systems"))
        assertEquals(Category.GROCERIES, Categorizer.guess("Zepto"))
        assertEquals(Category.BILLS, Categorizer.guess("Jio Recharge"))
        assertEquals(Category.FUN, Categorizer.guess("PVR Cinemas"))
        assertEquals(Category.HEALTH, Categorizer.guess("Apollo Pharmacy"))
        // SmartQ, which runs canteens. "Lab" alone would make it Health.
        assertEquals(Category.FOOD, Categorizer.guess("Bottle Lab Technologies Private Limited"))
    }

    @Test
    fun shortWordsMustStandAlone() {
        // "vi" inside "Ravi" and "tea" inside "Team" are not matches.
        assertEquals(Category.OTHER, Categorizer.guess("Ravi Kumar"))
        assertEquals(Category.OTHER, Categorizer.guess("Team dues"))
        assertEquals(Category.OTHER, Categorizer.guess("Aman"))
    }
}

class GPayImportTest {
    @Test
    fun readsTheHtmlExport() {
        val html = """
            <div class="content-cell">Paid ₹199.00 to FRND using Bank Account XXXXXX3092<br>Oct 16, 2024, 8:25:11 AM GMT+05:30<br></div>
            <div class="content-cell">Sent ₹4,400.00 using Bank Account XXXXXX3092<br>Oct 20, 2024, 7:37:02 PM GMT+05:30</div>
            <div class="content-cell">Received ₹500.00<br>Dec 28, 2024, 12:05:00 AM GMT+05:30</div>
            <div class="content-cell">Paid ₹505.00 to BEHTAR TECHNOLOGY PRIVATE LIMITED<br>9 Mar 2025, 09:14:00 GMT+05:30</div>
        """.trimIndent()
        val entries = GPayImport.parse(html)
        assertEquals(4, entries.size)

        assertEquals(19_900L, entries[0].paise)
        assertTrue(entries[0].isDebit)
        assertEquals("FRND", entries[0].payee)
        assertEquals(LocalDateTime.of(2024, 10, 16, 8, 25, 11), entries[0].time)
        assertFalse(entries[0].utc)

        assertEquals(440_000L, entries[1].paise)
        assertEquals("", entries[1].payee)
        assertEquals(LocalDateTime.of(2024, 10, 20, 19, 37, 2), entries[1].time)

        assertFalse(entries[2].isDebit)
        assertEquals(LocalDateTime.of(2024, 12, 28, 0, 5, 0), entries[2].time)

        assertEquals("BEHTAR TECHNOLOGY PRIVATE LIMITED", entries[3].payee)
        assertEquals(LocalDateTime.of(2025, 3, 9, 9, 14, 0), entries[3].time)
    }

    @Test
    fun readsTheJsonExport() {
        val json = """
            [{"header": "Google Pay", "title": "Paid \u20b9433.00 to Paradise Biryani using Bank Account XXXXXX1234",
              "time": "2026-12-19T08:03:20.123Z", "products": ["Google Pay"]}]
        """.trimIndent()
        val entries = GPayImport.parse(json)
        assertEquals(1, entries.size)
        assertEquals(43_300L, entries[0].paise)
        assertEquals("Paradise Biryani", entries[0].payee)
        assertEquals(LocalDateTime.of(2026, 12, 19, 8, 3, 20), entries[0].time)
        assertTrue(entries[0].utc)
    }

    @Test
    fun readsApostrophesInNames() {
        val html = "<div>Paid ₹349.00 to Domino&#39;s Pizza using Bank Account XXXXXX3092<br>Oct 16, 2024, 8:25:11 AM GMT+05:30</div>"
        assertEquals("Domino's Pizza", GPayImport.parse(html).single().payee)
    }

    @Test
    fun ignoresFilesWithoutPayments() {
        assertTrue(GPayImport.parse("<html><body>Searched for budget apps</body></html>").isEmpty())
    }
}
