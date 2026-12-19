package com.rags.pace.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BudgetEngineTest {
    private val config = Config() // 5000 = 2800 daily + 1500 outing + 700 buffer
    private val dec = { day: Int -> LocalDate.of(2026, 12, day) }

    @Test
    fun freshMonthSpreadsDailyMoneyEvenly() {
        val s = BudgetEngine.snapshot(config, emptyList(), dec(1))
        assertEquals(31, s.daysLeft)
        assertEquals(280_000L / 31, s.todayAllowancePaise)
        assertEquals(s.todayAllowancePaise, s.safeTodayPaise)
        assertEquals(500_000L, s.monthLeftPaise)
        assertNull(s.runOutDate)
    }

    @Test
    fun spendingTodayLowersSafeToSpendAndTomorrow() {
        val spends = listOf(Spend(dec(1), 20_000, Bucket.DAILY))
        val s = BudgetEngine.snapshot(config, spends, dec(1))
        assertEquals(280_000L / 31 - 20_000, s.safeTodayPaise)
        assertEquals((280_000L - 20_000) / 30, s.tomorrowAllowancePaise)
    }

    @Test
    fun underspendingRollsForward() {
        val day2 = BudgetEngine.snapshot(config, emptyList(), dec(2))
        assertEquals(280_000L / 30, day2.todayAllowancePaise)
        assertTrue(day2.todayAllowancePaise > 280_000L / 31)
    }

    @Test
    fun outingWithinItsBucketLeavesDailyPaceAlone() {
        val spends = listOf(Spend(dec(5), 150_000, Bucket.OUTING))
        val s = BudgetEngine.snapshot(config, spends, dec(6))
        assertEquals(0L, s.outingLeftPaise)
        assertEquals(70_000L, s.bufferLeftPaise)
        assertEquals(280_000L / 26, s.todayAllowancePaise)
    }

    @Test
    fun outingOverrunEatsBufferThenDaily() {
        // 1500 allowed, 2500 spent: 1000 over. Buffer absorbs 700, daily loses 300.
        val spends = listOf(Spend(dec(5), 250_000, Bucket.OUTING))
        val s = BudgetEngine.snapshot(config, spends, dec(6))
        assertEquals(-100_000L, s.outingLeftPaise)
        assertEquals(-30_000L, s.bufferLeftPaise)
        assertEquals((280_000L - 30_000) / 26, s.todayAllowancePaise)
    }

    @Test
    fun cycleCanStartMidMonth() {
        val c = config.copy(cycleStartDay = 10)
        assertEquals(LocalDate.of(2026, 11, 10), BudgetEngine.cycleStart(dec(9), 10))
        assertEquals(dec(10), BudgetEngine.cycleStart(dec(10), 10))
        val s = BudgetEngine.snapshot(c, listOf(Spend(dec(9), 10_000, Bucket.DAILY)), dec(10))
        assertEquals(0L, s.spentTotalPaise) // the 9th belongs to the previous cycle
    }

    @Test
    fun runOutDateAppearsWhenPaceIsTooFast() {
        // 1500 spent by day 3 = 500 a day; 3500 left lasts 7 more days.
        val spends = listOf(Spend(dec(3), 150_000, Bucket.OUTING))
        val s = BudgetEngine.snapshot(config, spends, dec(3))
        assertEquals(dec(10), s.runOutDate)
    }

    @Test
    fun rupeesFormatting() {
        assertEquals("₹433", rupees(43_350))
        assertEquals("-₹12", rupees(-1_200))
    }
}

class CaptureParserTest {
    @Test
    fun bankDebitSms() {
        val p = CaptureParser.parse(
            "Your A/c XX1234 is debited for Rs 433.00 on 19-12-26 and credited to paradise@okaxis. UPI Ref no 634512345678"
        )
        assertNotNull(p)
        assertEquals(43_300L, p!!.paise)
        assertTrue(p.isDebit)
        assertEquals("paradise@okaxis", p.payee)
        assertEquals("634512345678", p.ref)
    }

    @Test
    fun upiAppPaidNotification() {
        val p = CaptureParser.parse("You paid ₹1,400 to Paradise Biryani")
        assertNotNull(p)
        assertEquals(140_000L, p!!.paise)
        assertTrue(p.isDebit)
        assertEquals("Paradise Biryani", p.payee)
    }

    @Test
    fun incomingMoneyIsCredit() {
        val p = CaptureParser.parse("Rs.200 credited to your a/c XX1234 from friend@oksbi")
        assertNotNull(p)
        assertFalse(p!!.isDebit)
        val q = CaptureParser.parse("Aman paid you ₹216.50")
        assertNotNull(q)
        assertFalse(q!!.isDebit)
        assertEquals(21_650L, q.paise)
    }

    @Test
    fun otpAndRequestsAreIgnored() {
        assertNull(CaptureParser.parse("OTP for payment of Rs 433 is 123456"))
        assertNull(CaptureParser.parse("Aman requested ₹200 from you"))
        assertNull(CaptureParser.parse("Get 50% off up to Rs 100 on your next order"))
    }
}
