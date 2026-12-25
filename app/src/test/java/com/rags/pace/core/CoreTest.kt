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
        assertEquals(31, s.totalDays)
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
    fun underspendingRollsForwardAndIsBanked() {
        val day10 = BudgetEngine.snapshot(config, emptyList(), dec(10))
        assertEquals(280_000L / 22, day10.todayAllowancePaise)
        assertTrue(day10.todayAllowancePaise > 280_000L / 31)
        assertEquals(280_000L * 10 / 31, day10.bankedPaise)
    }

    @Test
    fun outingWithinItsBucketLeavesDailyPaceAlone() {
        val spends = listOf(Spend(dec(5), 150_000, Bucket.OUTING))
        val s = BudgetEngine.snapshot(config, spends, dec(6))
        assertEquals(0L, s.outingLeftPaise)
        assertEquals(70_000L, s.bufferLeftPaise)
        assertEquals(280_000L / 26, s.todayAllowancePaise)
        assertNull(s.runOutDate) // an outing paid from its own bucket is not a pace problem
    }

    @Test
    fun outingOverrunEatsBufferThenDaily() {
        // 1500 allowed, 2500 spent: 1000 over. Buffer absorbs 700, daily loses 300.
        val spends = listOf(Spend(dec(5), 250_000, Bucket.OUTING))
        val s = BudgetEngine.snapshot(config, spends, dec(6))
        assertEquals(-100_000L, s.outingLeftPaise)
        assertEquals(-30_000L, s.bufferLeftPaise)
        assertEquals(250_000L, s.dailyPoolPaise)
        assertEquals(250_000L / 26, s.todayAllowancePaise)
    }

    @Test
    fun topUpGrowsTheBufferAndAbsorbsAnOverrun() {
        val spends = listOf(Spend(dec(5), 250_000, Bucket.OUTING))
        val s = BudgetEngine.snapshot(config, spends, dec(6), listOf(Credit(dec(5), 100_000)))
        assertEquals(600_000L, s.budgetPaise)
        assertEquals(70_000L, s.bufferLeftPaise)
        assertEquals(280_000L, s.dailyPoolPaise)
    }

    @Test
    fun fixedCostsHaveTheirOwnBucket() {
        val c = config.copy(fixedPaise = 30_000) // buffer shrinks to 400
        assertEquals(40_000L, c.bufferPaise)
        val s = BudgetEngine.snapshot(c, listOf(Spend(dec(2), 29_900, Bucket.FIXED)), dec(3))
        assertEquals(100L, s.fixedLeftPaise)
        assertEquals(280_000L, s.dailyPoolPaise)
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
    fun runOutDateAppearsWhenDailyPaceIsTooFast() {
        // 300 a day for 3 days; 1900 of Daily money left lasts 6 more days.
        val spends = (1..3).map { Spend(dec(it), 30_000, Bucket.DAILY) }
        val s = BudgetEngine.snapshot(config, spends, dec(3))
        assertEquals(dec(9), s.runOutDate)
        assertTrue(s.bankedPaise < 0)
    }

    @Test
    fun impactPreviewsASpendBeforeItHappens() {
        val i = BudgetEngine.impact(config, emptyList(), dec(1), emptyList(), 43_300, Bucket.OUTING)
        assertEquals(106_700L, i.bucketLeftAfterPaise)
        assertEquals(4.79, i.daysOfPace, 0.01)
        assertEquals(280_000L / 31, i.after.safeTodayPaise) // daily number untouched
    }

    @Test
    fun streakCountsDaysWithinShareBackFromToday() {
        val spends = listOf(Spend(dec(2), 50_000, Bucket.DAILY))
        assertEquals(2, BudgetEngine.streak(config, spends, dec(4)))
        assertEquals(1, BudgetEngine.streak(config, spends, dec(1)))
    }

    @Test
    fun dailyTotalsIncludeEmptyDays() {
        val spends = listOf(Spend(dec(3), 100, Bucket.DAILY), Spend(dec(3), 200, Bucket.OUTING))
        val totals = BudgetEngine.dailyTotals(spends, dec(4), 3)
        assertEquals(listOf(0L, 300L, 0L), totals.map { it.paise })
        assertEquals(dec(2), totals.first().date)
    }

    @Test
    fun rupeesFormatting() {
        assertEquals("₹433", rupees(43_350))
        assertEquals("₹1,400", rupees(140_000))
        assertEquals("-₹12", rupees(-1_200))
    }
}

class CaptureParserTest {
    /** Real message formats, with the numbers and people changed. */
    @Test
    fun readsHdfcAndSliceMessages() {
        val hdfc = "Sent Rs.240.00\nFrom HDFC Bank A/C *0000\nTo LAKSHMI TIFFINS\nOn 23/12/26\nRef 600000000001\n" +
            "Not You?\nCall 18002586161/SMS BLOCK UPI to 7308080808"
        assertEquals(ParsedPayment(24_000, true, "LAKSHMI TIFFINS", "600000000001"), CaptureParser.parse(hdfc))
        assertEquals(CaptureParser.parse(hdfc), CaptureParser.parse(hdfc.replace("\n", " ")))
        val upiId = CaptureParser.parse(hdfc.replace("LAKSHMI TIFFINS", "sbibhim.instant9000000001"))
        assertEquals("sbibhim.instant9000000001", upiId!!.payee)
        val slice = "Rs. 120 sent from a/c xx0000 on 22-Jul-26 to EXAMPLE COFFEE AND CO (UPI Ref: 600000000002). " +
            "Not you? Call 08048329999 - slice"
        assertEquals(ParsedPayment(12_000, true, "EXAMPLE COFFEE AND CO", "600000000002"), CaptureParser.parse(slice))

        val hdfcIn = "Credit Alert!\nRs.10.00 credited to HDFC Bank A/c XX0000 on 23-12-26 from VPA *07-1@okaxis (UPI 600000000003)"
        val sliceIn = "Rs. 3,000 received in A/c xx0000 on 25-Jul-26 from NORTH EAST SMALL FINANCE BANK via IMPS " +
            "(Ref ID: 600000000004). Avl. Bal. Rs. 4,000.00 - slice"
        assertEquals(1_000L to false, CaptureParser.parse(hdfcIn)!!.let { it.paise to it.isDebit })
        assertEquals(300_000L to false, CaptureParser.parse(sliceIn)!!.let { it.paise to it.isDebit })
    }

    /** As Gmail shows them: subject, then the start of the mail on one line, sometimes cut short. */
    @Test
    fun readsHdfcAndSliceEmails() {
        fun payee(text: String) = CaptureParser.parse(text)!!.also { assertTrue(it.isDebit) }.payee
        val start = "You have done a UPI txn. Check details! Dear Customer, Greetings from HDFC Bank! Rs.130.00 is debited from your account ending 0000"
        val hdfc = CaptureParser.parse("$start towards VPA *********1.bd@axisbank (Google Play) on 23-12-26. UPI transaction reference no.: 600000000001. If you")
        assertEquals(ParsedPayment(13_000, true, "Google Play", "600000000001"), hdfc)
        assertEquals("EXAMPLE EDUCATIONAL TRUST AND UNIVERSITY HYDERABAD", payee("$start towards VPA **al@pay (EXAMPLE EDUCATIONAL TRUST AND UNIVERSITY HYDERABAD) on"))
        val older = "Dear Customer, Rs.59.00 has been debited from account 0000 to VPA"
        assertEquals("Google Play", payee("$older playstore@axisbank Google Play on 29-04-26. Your UPI transaction reference number is 600000000002"))
        assertEquals("friend@okaxis", payee("$older friend@okaxis friend@okaxis on 11-02-26. Your UPI"))
        assertEquals("friend@okaxis", payee("$older friend@okaxis on 11-02-26. Your UPI"))
        val slice = "Hi RAVI, ₹25 debited from your slice account xx0000 via UPI. Transaction date 18-Dec-26 To Lucky tea shop " +
            "RRN 600000000003 Best, Team slice Digital safety tips To talk to us, drop an email"
        assertEquals(ParsedPayment(2_500, true, "Lucky tea shop", "600000000003"), CaptureParser.parse(slice))
        assertNull(CaptureParser.parse("Borrow order confirmed! You have transferred ₹300 to your bank account via slice borrow."))
    }

    @Test
    fun readsCreditCardEmails() {
        val email = "A payment was made using your Credit Card\nDear Customer, Greetings from HDFC Bank. We would like to inform you that " +
            "Rs. 399.00 has been debited from your HDFC Bank Credit Card ending 0000 towards "
        assertEquals(ParsedPayment(39_900, true, "SOMEAPP *PRO SUBSCR", null), CaptureParser.parse(email + "SOMEAPP *PRO SUBSCR on 04 Dec, 2026 at 19:08"))
        assertEquals("CITY BOOKS", CaptureParser.parse(email + "CITY BOOKS on 04 Dec, 2026 at 19:08")!!.payee)
        assertEquals(null, CaptureParser.parse("Rs.50.00 is debited from your account ending 0000 towards VPA ****00@ybl on 04-12-26")!!.payee)
    }

    @Test
    fun namesWhoSentTheMoney() {
        fun from(text: String) = CaptureParser.parse(text)!!.also { assertFalse(it.isDebit) }
        val hdfc = "View: Account update for your HDFC Bank A/c\nDear Customer, Greetings from HDFC Bank! We're writing to inform you that " +
            "Rs.500.00 has been successfully credited to your HDFC Bank account ending in 0000. Transaction Details: a. Date: 07-12-26"
        assertEquals(ParsedPayment(50_000, false, null, null), from("$hdfc b"))
        assertEquals(
            ParsedPayment(50_000, false, "ASHA RAO", "600000000001"),
            from("$hdfc b. Sender: ASHA RAO (VPA: ******0000@waaxis) c. UPI Reference No.: 600000000001 Need Help?"),
        )
        val slice = "Received ₹19 in your slice account\nHi RAVI, You have received ₹19 via UPI in your slice bank account xx0000. " +
            "Avl. Bal. ₹700.15 Transaction date 07-Dec-26 From RAGHU RAO RRN 600000000002 Best, Team slice"
        assertEquals(ParsedPayment(1_900, false, "RAGHU RAO", "600000000002"), from(slice))
        assertEquals("slice", from("You have received ₹300 in your slice bank a/c xx0000. Sender Name slice Ref No. 600000000003 Reach out to our team").payee)
        assertEquals(
            ParsedPayment(1_000, false, "*07-1@okaxis", "600000000004"),
            from("Credit Alert!\nRs.10.00 credited to HDFC Bank A/c XX0000 on 23-12-26 from VPA *07-1@okaxis (UPI 600000000004)"),
        )
        assertEquals(
            "NORTH EAST SMALL FINANCE BANK",
            from("Rs. 3,000 received in A/c xx0000 on 25-Jul-26 from NORTH EAST SMALL FINANCE BANK via IMPS (Ref ID: 600000000005)").payee,
        )
        assertEquals("friend@oksbi", from("Rs.200 credited to your a/c XX1234 from friend@oksbi").payee)
        assertEquals("Aman", from("Google Pay\nAman paid you ₹216.50").payee)
    }

    @Test
    fun shopReceiptsAndOffersAreNotMoneyIn() {
        assertNull(CaptureParser.parse("We have received your payment of ₹433. UPI Ref 600000000006"))
        assertNull(CaptureParser.parse("Payment received! ₹433 for order 12"))
        assertNotNull(CaptureParser.parse("Payment received from Aman ₹433"))
        assertNull(CaptureParser.parse("₹100 cashback will be credited to your account"))
        assertFalse(CaptureParser.namesAccount("You have received a ₹100 voucher in your account"))
        assertTrue(CaptureParser.namesAccount("credited to your HDFC Bank account ending in 0000"))
        assertTrue(CaptureParser.namesAccount("in your slice bank a/c xx0000."))
    }

    @Test
    fun knowsTheUsersOwnAccounts() {
        fun mine(name: String, upi: String = "", marked: Set<String> = emptySet(), me: String = "Ravi Rao") = OwnAccounts.isMine(name, upi, marked, me)
        assertTrue(mine("RAVI  RAO"))
        assertTrue(mine("Rao Ravi"))
        assertFalse(mine("Ravi Kumar Rao"))
        assertFalse("a first name alone is shared by too many people", mine("Ravi", me = "Ravi"))
        assertFalse(mine("", me = ""))
        assertTrue(mine("My Savings", marked = setOf("my savings")))
        assertTrue(mine("Anyone", upi = "ravi@slc", marked = setOf("ravi@slc")))
    }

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

class MailFilterTest {
    @org.junit.Test
    fun onlyTheChosenMailboxIsRead() {
        org.junit.Assert.assertTrue(MailFilter.allowed("me@gmail.com", "Me@Gmail.com"))
        org.junit.Assert.assertFalse(MailFilter.allowed("me@gmail.com", "brother@gmail.com"))
        org.junit.Assert.assertTrue(MailFilter.allowed("", "brother@gmail.com"))
        org.junit.Assert.assertTrue(MailFilter.allowed("me@gmail.com", null))
    }
}
