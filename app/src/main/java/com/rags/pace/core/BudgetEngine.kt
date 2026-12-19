package com.rags.pace.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/** All money is in paise (1 rupee = 100 paise) to avoid floating point errors. */

enum class Bucket(val label: String) {
    DAILY("Daily"),
    OUTING("Outing"),
    FIXED("Fixed"),
    BUFFER("Buffer");

    companion object {
        fun of(name: String?): Bucket = entries.firstOrNull { it.name == name } ?: DAILY
    }
}

data class Config(
    val budgetPaise: Long = 500_000,
    val dailyPaise: Long = 280_000,
    val outingPaise: Long = 150_000,
    /** Known costs for the month (recharge, subscriptions) kept out of the daily number. */
    val fixedPaise: Long = 0,
    val cycleStartDay: Int = 1,
) {
    /** Whatever is not assigned elsewhere is the Buffer. */
    val bufferPaise: Long get() = max(0L, budgetPaise - dailyPaise - outingPaise - fixedPaise)
    val valid: Boolean get() = dailyPaise + outingPaise + fixedPaise <= budgetPaise && cycleStartDay in 1..28
}

/** One spend as the budget sees it: [paise] is the user's own share, not the bill total. */
data class Spend(val date: LocalDate, val paise: Long, val bucket: Bucket)

/** Extra money received during the cycle (a top-up from home). It lands in the Buffer. */
data class Credit(val date: LocalDate, val paise: Long)

data class DayTotal(val date: LocalDate, val paise: Long)

data class Snapshot(
    val cycleStart: LocalDate,
    val cycleEnd: LocalDate,
    val totalDays: Int,
    val dayNumber: Int,
    val daysLeft: Int,
    /** Today's share minus what was already spent today. Negative means over. */
    val safeTodayPaise: Long,
    val todayAllowancePaise: Long,
    val spentTodayPaise: Long,
    val tomorrowAllowancePaise: Long,
    val budgetPaise: Long,
    val monthLeftPaise: Long,
    val spentTotalPaise: Long,
    /** Daily pool after any overrun from other buckets has been taken out of it. */
    val dailyPoolPaise: Long,
    val dailySpentPaise: Long,
    val dailyLeftPaise: Long,
    val outingAllocPaise: Long,
    val outingLeftPaise: Long,
    val fixedAllocPaise: Long,
    val fixedLeftPaise: Long,
    val bufferAllocPaise: Long,
    val bufferLeftPaise: Long,
    /**
     * Daily money an even pace would have used by the end of today, minus what was
     * actually used. Positive is money banked ahead of pace; negative is behind.
     */
    val bankedPaise: Long,
    /** Date the Daily money runs out at the average daily rate so far, if before cycle end. */
    val runOutDate: LocalDate?,
)

/** What a spend would do to the budget, shown before the money leaves. */
data class Impact(
    val after: Snapshot,
    /** The spend expressed in days of normal daily pace. */
    val daysOfPace: Double,
    val bucketLeftAfterPaise: Long,
)

object BudgetEngine {

    fun cycleStart(today: LocalDate, startDay: Int): LocalDate {
        val day = startDay.coerceIn(1, 28)
        val thisMonth = today.withDayOfMonth(day)
        return if (!today.isBefore(thisMonth)) thisMonth else thisMonth.minusMonths(1)
    }

    /**
     * Daily money is paced evenly over the days left, so underspending rolls forward
     * and overspending lowers the coming days. Outings and fixed costs draw from their
     * own buckets. An overrun in either eats the Buffer first, then the Daily pool.
     */
    fun snapshot(
        config: Config,
        spends: List<Spend>,
        today: LocalDate,
        credits: List<Credit> = emptyList(),
    ): Snapshot {
        val start = cycleStart(today, config.cycleStartDay)
        val end = start.plusMonths(1).minusDays(1)
        val inCycle = spends.filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
        val topUps = credits.filter { !it.date.isBefore(start) && !it.date.isAfter(end) }.sumOf { it.paise }
        val totalDays = (ChronoUnit.DAYS.between(start, end) + 1).toInt()
        val dayNumber = (ChronoUnit.DAYS.between(start, today) + 1).toInt().coerceIn(1, totalDays)
        val daysLeft = (totalDays - dayNumber + 1).coerceAtLeast(1)

        fun spentIn(bucket: Bucket) = inCycle.filter { it.bucket == bucket }.sumOf { it.paise }
        val outingSpent = spentIn(Bucket.OUTING)
        val fixedSpent = spentIn(Bucket.FIXED)
        val bufferSpent = spentIn(Bucket.BUFFER)
        val daily = inCycle.filter { it.bucket == Bucket.DAILY }
        val dailyBefore = daily.filter { it.date.isBefore(today) }.sumOf { it.paise }
        val dailyToday = daily.filter { !it.date.isBefore(today) }.sumOf { it.paise }

        val bufferAlloc = config.bufferPaise + topUps
        val overOuting = max(0L, outingSpent - config.outingPaise)
        val overFixed = max(0L, fixedSpent - config.fixedPaise)
        val bufferUsed = bufferSpent + overOuting + overFixed
        val overBuffer = max(0L, bufferUsed - bufferAlloc)
        val dailyPool = config.dailyPaise - overBuffer

        val todayAllowance = max(0L, dailyPool - dailyBefore) / daysLeft
        val dailySpent = dailyBefore + dailyToday
        val dailyLeft = dailyPool - dailySpent
        val tomorrowAllowance = if (daysLeft > 1) max(0L, dailyLeft) / (daysLeft - 1) else 0L

        val budget = config.budgetPaise + topUps
        val spentTotal = inCycle.sumOf { it.paise }
        val expectedDaily = max(0L, dailyPool) * dayNumber / totalDays

        val runOut: LocalDate? = when {
            dailyLeft <= 0 -> today
            dailySpent <= 0 -> null
            else -> {
                val perDay = dailySpent.toDouble() / dayNumber
                val date = today.plusDays(floor(dailyLeft / perDay).toLong())
                if (date.isAfter(end)) null else date
            }
        }

        return Snapshot(
            cycleStart = start,
            cycleEnd = end,
            totalDays = totalDays,
            dayNumber = dayNumber,
            daysLeft = daysLeft,
            safeTodayPaise = todayAllowance - dailyToday,
            todayAllowancePaise = todayAllowance,
            spentTodayPaise = dailyToday,
            tomorrowAllowancePaise = tomorrowAllowance,
            budgetPaise = budget,
            monthLeftPaise = budget - spentTotal,
            spentTotalPaise = spentTotal,
            dailyPoolPaise = dailyPool,
            dailySpentPaise = dailySpent,
            dailyLeftPaise = dailyLeft,
            outingAllocPaise = config.outingPaise,
            outingLeftPaise = config.outingPaise - outingSpent,
            fixedAllocPaise = config.fixedPaise,
            fixedLeftPaise = config.fixedPaise - fixedSpent,
            bufferAllocPaise = bufferAlloc,
            bufferLeftPaise = bufferAlloc - bufferUsed,
            bankedPaise = expectedDaily - dailySpent,
            runOutDate = runOut,
        )
    }

    /** Preview of the budget if [paise] were spent from [bucket] right now. */
    fun impact(
        config: Config,
        spends: List<Spend>,
        today: LocalDate,
        credits: List<Credit>,
        paise: Long,
        bucket: Bucket,
    ): Impact {
        val after = snapshot(config, spends + Spend(today, paise, bucket), today, credits)
        val normalDay = config.dailyPaise.toDouble() / after.totalDays
        return Impact(
            after = after,
            daysOfPace = if (normalDay > 0) paise / normalDay else 0.0,
            bucketLeftAfterPaise = when (bucket) {
                Bucket.DAILY -> after.dailyLeftPaise
                Bucket.OUTING -> after.outingLeftPaise
                Bucket.FIXED -> after.fixedLeftPaise
                Bucket.BUFFER -> after.bufferLeftPaise
            },
        )
    }

    /** Total spent on each of the last [days] days, oldest first, including empty days. */
    fun dailyTotals(spends: List<Spend>, today: LocalDate, days: Int): List<DayTotal> {
        val byDate = spends.groupBy { it.date }.mapValues { (_, list) -> list.sumOf { it.paise } }
        return (days - 1 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            DayTotal(date, byDate[date] ?: 0L)
        }
    }

    /** Days in a row, ending today, on which Daily spending stayed within that day's share. */
    fun streak(config: Config, spends: List<Spend>, today: LocalDate): Int {
        val start = cycleStart(today, config.cycleStartDay)
        var count = 0
        var day = today
        while (!day.isBefore(start)) {
            val s = snapshot(config, spends.filter { !it.date.isAfter(day) }, day)
            if (s.safeTodayPaise < 0) break
            count++
            day = day.minusDays(1)
        }
        return count
    }
}

/** Whole rupees, rounded toward zero: 43350 -> "₹433", 140000 -> "₹1,400", -1200 -> "-₹12". */
fun rupees(paise: Long): String =
    (if (paise < 0) "-₹" else "₹") + String.format(Locale.US, "%,d", abs(paise / 100))
