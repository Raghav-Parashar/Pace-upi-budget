package com.rags.pace.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PlansTest {
    private val d = { m: Int, day: Int -> LocalDate.of(2026, m, day) }

    @Test
    fun dueDateFallsInsideTheCycle() {
        assertEquals(d(12, 28), Plans.dueDate(28, d(12, 1), d(12, 31)))
        // Cycle 10 Dec to 9 Jan: the 5th belongs to January.
        assertEquals(LocalDate.of(2027, 1, 5), Plans.dueDate(5, d(12, 10), LocalDate.of(2027, 1, 9)))
        // Day 31 in a 28-day February clamps to the 28th.
        assertEquals(d(2, 28), Plans.dueDate(31, d(2, 1), d(2, 28)))
    }

    @Test
    fun statusMarksPaidAndCountsDays() {
        val planned = listOf(Planned("Recharge", 29_900, 28), Planned("Spotify", 11_900, 5))
        val status = Plans.status(planned, setOf("spotify"), d(12, 1), d(12, 31), d(12, 23))
        assertEquals("Spotify", status[0].item.name)
        assertTrue(status[0].paid)
        assertEquals("Recharge", status[1].item.name)
        assertFalse(status[1].paid)
        assertEquals(5L, status[1].daysUntil)
    }

    @Test
    fun balanceGapShowsUntrackedMoney() {
        // Started at 4000, Pace saw 600 out and 100 in, bank now shows 3270: 230 went unseen.
        assertEquals(23_000L, Plans.balanceGap(400_000, 60_000, 10_000, 327_000))
        assertEquals(0L, Plans.balanceGap(400_000, 60_000, 10_000, 350_000))
        assertEquals(-50_000L, Plans.balanceGap(400_000, 60_000, 10_000, 400_000))
    }

    @Test
    fun suggestionFollowsActualSpending() {
        val config = Config() // daily 2800, outing 1500
        val few = (1..5).map { Spend(d(11, it), 10_000, Bucket.DAILY) }
        assertNull(Plans.suggest(config, few))

        // Daily 2230 and outing 2010 last cycle: rounded up to 2250 and 2050.
        val last = (1..10).map { Spend(d(11, it), 22_300, Bucket.DAILY) } +
            listOf(Spend(d(11, 12), 201_000, Bucket.OUTING))
        val s = Plans.suggest(config, last)!!
        assertEquals(225_000L, s.dailyPaise)
        assertEquals(205_000L, s.outingPaise)

        // Spending above the budget is scaled down to fit it.
        val heavy = (1..10).map { Spend(d(11, it), 40_000, Bucket.DAILY) } +
            listOf(Spend(d(11, 12), 400_000, Bucket.OUTING))
        val fit = Plans.suggest(config, heavy)!!
        assertTrue(fit.dailyPaise + fit.outingPaise <= config.budgetPaise)
        assertTrue(fit.valid)
    }
}
