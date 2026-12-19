package com.rags.pace.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/** All money is in paise (1 rupee = 100 paise) to avoid floating point errors. */

enum class Bucket(val label: String) {
    DAILY("Daily"),
    OUTING("Outing"),
    BUFFER("Buffer");

    companion object {
        fun of(name: String?): Bucket = entries.firstOrNull { it.name == name } ?: DAILY
    }
}

data class Config(
    val budgetPaise: Long = 500_000,
    val dailyPaise: Long = 280_000,
    val outingPaise: Long = 150_000,
    val cycleStartDay: Int = 1,
) {
    /** Whatever is not assigned to Daily or Outing is the Buffer. */
    val bufferPaise: Long get() = max(0L, budgetPaise - dailyPaise - outingPaise)
}

data class Spend(val date: LocalDate, val paise: Long, val bucket: Bucket)

data class Snapshot(
    val cycleStart: LocalDate,
    val cycleEnd: LocalDate,
    val daysLeft: Int,
    /** Today's allowance minus what was already spent today. Negative means over. */
    val safeTodayPaise: Long,
    val todayAllowancePaise: Long,
    val spentTodayPaise: Long,
    val tomorrowAllowancePaise: Long,
    val monthLeftPaise: Long,
    val spentTotalPaise: Long,
    val dailyLeftPaise: Long,
    val outingLeftPaise: Long,
    val bufferLeftPaise: Long,
    /** Date the whole budget runs out at the average rate so far, if before cycle end. */
    val runOutDate: LocalDate?,
)

object BudgetEngine {

    fun cycleStart(today: LocalDate, startDay: Int): LocalDate {
        val day = startDay.coerceIn(1, 28)
        val thisMonth = today.withDayOfMonth(day)
        return if (!today.isBefore(thisMonth)) thisMonth else thisMonth.minusMonths(1)
    }

    /**
     * Daily money is paced evenly over the days left, so underspending rolls forward
     * and overspending lowers the coming days. Outings draw from their own bucket.
     * An outing overrun eats the Buffer first, then the Daily pool.
     */
    fun snapshot(config: Config, spends: List<Spend>, today: LocalDate): Snapshot {
        val start = cycleStart(today, config.cycleStartDay)
        val end = start.plusMonths(1).minusDays(1)
        val inCycle = spends.filter { !it.date.isBefore(start) && !it.date.isAfter(end) }
        val daysLeft = (ChronoUnit.DAYS.between(today, end) + 1).toInt().coerceAtLeast(1)

        val outingSpent = inCycle.filter { it.bucket == Bucket.OUTING }.sumOf { it.paise }
        val bufferSpent = inCycle.filter { it.bucket == Bucket.BUFFER }.sumOf { it.paise }
        val daily = inCycle.filter { it.bucket == Bucket.DAILY }
        val dailyBefore = daily.filter { it.date.isBefore(today) }.sumOf { it.paise }
        val dailyToday = daily.filter { !it.date.isBefore(today) }.sumOf { it.paise }

        val overOuting = max(0L, outingSpent - config.outingPaise)
        val bufferUsed = bufferSpent + overOuting
        val overBuffer = max(0L, bufferUsed - config.bufferPaise)
        val dailyPool = config.dailyPaise - overBuffer

        val todayAllowance = max(0L, dailyPool - dailyBefore) / daysLeft
        val dailyLeft = dailyPool - dailyBefore - dailyToday
        val tomorrowAllowance = if (daysLeft > 1) max(0L, dailyLeft) / (daysLeft - 1) else 0L

        val spentTotal = inCycle.sumOf { it.paise }
        val monthLeft = config.budgetPaise - spentTotal

        val runOut: LocalDate? = when {
            monthLeft <= 0 -> today
            spentTotal <= 0 -> null
            else -> {
                val daysElapsed = ChronoUnit.DAYS.between(start, today) + 1
                val perDay = spentTotal.toDouble() / daysElapsed
                val date = today.plusDays(floor(monthLeft / perDay).toLong())
                if (date.isAfter(end)) null else date
            }
        }

        return Snapshot(
            cycleStart = start,
            cycleEnd = end,
            daysLeft = daysLeft,
            safeTodayPaise = todayAllowance - dailyToday,
            todayAllowancePaise = todayAllowance,
            spentTodayPaise = dailyToday,
            tomorrowAllowancePaise = tomorrowAllowance,
            monthLeftPaise = monthLeft,
            spentTotalPaise = spentTotal,
            dailyLeftPaise = dailyLeft,
            outingLeftPaise = config.outingPaise - outingSpent,
            bufferLeftPaise = config.bufferPaise - bufferUsed,
            runOutDate = runOut,
        )
    }
}

/** Whole rupees, rounded toward zero: 43350 -> "₹433", -1200 -> "-₹12". */
fun rupees(paise: Long): String = (if (paise < 0) "-₹" else "₹") + abs(paise / 100)
