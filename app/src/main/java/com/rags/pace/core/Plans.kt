package com.rags.pace.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** A known cost that comes every cycle, such as a phone recharge on the 28th. */
data class Planned(val name: String, val paise: Long, val day: Int)

data class PlannedStatus(val item: Planned, val due: LocalDate, val paid: Boolean, val daysUntil: Long)

object Plans {
    /** The date inside the cycle that falls on [day] of the month. Short months clamp to their last day. */
    fun dueDate(day: Int, cycleStart: LocalDate, cycleEnd: LocalDate): LocalDate {
        fun inMonth(base: LocalDate) = base.withDayOfMonth(day.coerceIn(1, base.lengthOfMonth()))
        val first = inMonth(cycleStart)
        if (!first.isBefore(cycleStart) && !first.isAfter(cycleEnd)) return first
        return inMonth(cycleStart.plusMonths(1).withDayOfMonth(1))
    }

    /**
     * Where each planned cost stands this cycle. A cost counts as paid once a spend in
     * the Fixed bucket carries its name; [paidNames] holds those names in lower case.
     */
    fun status(
        planned: List<Planned>,
        paidNames: Set<String>,
        cycleStart: LocalDate,
        cycleEnd: LocalDate,
        today: LocalDate,
    ): List<PlannedStatus> = planned.map {
        val due = dueDate(it.day, cycleStart, cycleEnd)
        PlannedStatus(it, due, it.name.lowercase() in paidNames, ChronoUnit.DAYS.between(today, due))
    }.sortedBy { it.due }

    /**
     * Balance check. Positive means money left the account that Pace never saw;
     * negative means money arrived that Pace never saw.
     */
    fun balanceGap(baselinePaise: Long, outPaise: Long, inPaise: Long, actualPaise: Long): Long =
        baselinePaise - outPaise + inPaise - actualPaise

    /**
     * A split for the next cycle based on what was actually spent in the last one,
     * instead of a guess. Null when there is too little history or the current split
     * is already close.
     */
    fun suggest(config: Config, previous: List<Spend>): Config? {
        if (previous.size < 8) return null
        fun roundUp(paise: Long) = (paise + 4_999) / 5_000 * 5_000
        var daily = roundUp(previous.filter { it.bucket == Bucket.DAILY }.sumOf { it.paise })
        var outing = roundUp(previous.filter { it.bucket == Bucket.OUTING }.sumOf { it.paise })
        val room = config.budgetPaise - config.fixedPaise
        if (room <= 0 || daily + outing <= 0) return null
        if (daily + outing > room) {
            val scale = room.toDouble() / (daily + outing)
            daily = (daily * scale).toLong() / 5_000 * 5_000
            outing = (outing * scale).toLong() / 5_000 * 5_000
        }
        if (abs(daily - config.dailyPaise) < 10_000 && abs(outing - config.outingPaise) < 10_000) return null
        return config.copy(dailyPaise = daily, outingPaise = outing)
    }
}
