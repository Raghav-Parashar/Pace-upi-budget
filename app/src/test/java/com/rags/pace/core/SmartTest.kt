package com.rags.pace.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SmartTest {
    @Test
    fun learnsFromPayeesWithASharedWord() {
        val overrides = mapOf("paradise biryani" to "FOOD", "ravi auto" to "TRAVEL")
        assertEquals("FOOD", Smart.similarCategory("Paradise Biryani Kukatpally", overrides))
        assertNull(Smart.similarCategory("Zepto", overrides))
        // Filler words such as "store" do not count as a match.
        assertNull(Smart.similarCategory("General Store", mapOf("more store" to "GROCERIES")))
    }

    @Test
    fun spotsAnOutingFromAClusterOfPayments() {
        assertTrue(Smart.looksLikeOuting(listOf(43_300, 40_000), 9_000))
        assertFalse(Smart.looksLikeOuting(listOf(43_300), 9_000))
        assertFalse(Smart.looksLikeOuting(listOf(2_000, 3_000), 9_000))
    }

    @Test
    fun forecastsARangeOnceThereIsHistory() {
        assertNull(Smart.forecast(200_000, 10, listOf(9_000, 9_000)))
        // Steady 90 a day for 10 more days from 2000 left: exactly 1100, no spread.
        val steady = Smart.forecast(200_000, 10, List(6) { 9_000L })
        assertEquals(Forecast(110_000, 110_000), steady)
        val uneven = Smart.forecast(200_000, 10, listOf(0, 0, 30_000, 5_000, 20_000, 0))
        assertNotNull(uneven)
        assertTrue(uneven!!.lowPaise < uneven.highPaise)
    }
}

class AskTest {
    // Wednesday 23 December 2026; that week's Monday is the 21st.
    private val today = LocalDate.of(2026, 12, 23)
    private val items = listOf(
        AskItem(LocalDate.of(2026, 12, 23), 43_300, Category.FOOD, "Paradise Biryani"),
        AskItem(LocalDate.of(2026, 12, 22), 6_000, Category.TRAVEL, "Auto"),
        AskItem(LocalDate.of(2026, 12, 21), 40_000, Category.FOOD, "Paradise Biryani"),
        AskItem(LocalDate.of(2026, 12, 10), 29_900, Category.BILLS, "Jio Recharge"),
        AskItem(LocalDate.of(2026, 11, 28), 50_000, Category.SHOPPING, "Amazon"),
    )

    @Test
    fun totalsByCategoryAndPeriod() {
        assertEquals("You spent ₹833 on food this week, across 2 payments.", Ask.answer("How much did I spend on food this week?", items, today))
        assertEquals("You spent ₹433 today, across 1 payment.", Ask.answer("what did i spend today", items, today))
        assertEquals("You spent ₹1,192 this month, across 4 payments.", Ask.answer("total", items, today))
        assertEquals("You spent ₹500 last month, across 1 payment.", Ask.answer("how much last month", items, today))
    }

    @Test
    fun understandsPayeesCountsAndBiggest() {
        assertEquals("2 payments at Paradise Biryani this month, totalling ₹833.", Ask.answer("how many times at paradise biryani", items, today))
        assertEquals("The biggest this month was ₹433 at Paradise Biryani on 23 Dec.", Ask.answer("biggest spend this month", items, today))
        assertEquals("Nothing logged on fun this week.", Ask.answer("fun this week", items, today))
    }
}
