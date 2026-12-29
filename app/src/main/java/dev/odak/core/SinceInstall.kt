package dev.odak.core

import dev.odak.R
import dev.odak.tr
import dev.odak.data.DaySummary
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/** Compares the daily average screen time before and after Odak was installed. */
data class SinceInstall(
    val beforeMs: Long,
    val beforeDays: Int,
    val afterMs: Long,
    val afterDays: Int,
    val change: Int,
    /** Before, then the daily average of each week after the install (at most the last [MAX_WEEKS]). */
    val bars: List<Bar>,
    /** Apps whose daily time changed the most: package, before, after. */
    val apps: List<AppChange>,
) {
    data class AppChange(val pkg: String, val beforeMs: Long, val afterMs: Long) {
        val change: Int? get() = if (beforeMs == 0L) null else percent(beforeMs, afterMs)
    }

    companion object {
        const val MAX_WEEKS = 5
        private const val MAX_APPS = 3
        private const val MIN_APP_CHANGE_MS = 5 * 60_000L

        private fun percent(before: Long, after: Long) = ((after - before) * 100.0 / before).roundToInt()

        /**
         * The install day and today are partial days, so they do not count. Days with zero time are days without data.
         * Returns null if there is no full day before or after the install.
         */
        fun build(installed: LocalDate, today: LocalDate, days: List<DaySummary>): SinceInstall? {
            val used = days.filter { it.total > 0 }.sortedBy { it.date }
            val old = used.filter { it.date < installed }
            // The oldest day Android keeps is usually partial.
            val before = if (old.size > 1) old.drop(1) else old
            val after = used.filter { it.date > installed && it.date < today }
            if (before.isEmpty() || after.isEmpty()) return null

            fun avg(list: List<DaySummary>) = list.sumOf { it.total } / list.size
            fun appAvg(list: List<DaySummary>, pkg: String) = list.sumOf { it.apps[pkg]?.ms ?: 0L } / list.size
            val b = avg(before)
            val a = avg(after)
            val weeks = after.groupBy { ((ChronoUnit.DAYS.between(installed, it.date) - 1) / 7).toInt() }
                .toSortedMap().entries.toList().takeLast(MAX_WEEKS)
            val apps = (before + after).flatMap { it.apps.keys }.distinct()
                .map { AppChange(it, appAvg(before, it), appAvg(after, it)) }
                .filter { abs(it.afterMs - it.beforeMs) >= MIN_APP_CHANGE_MS }
                .sortedByDescending { abs(it.afterMs - it.beforeMs) }
                .take(MAX_APPS)
            return SinceInstall(
                beforeMs = b, beforeDays = before.size, afterMs = a, afterDays = after.size,
                change = percent(b.coerceAtLeast(1), a),
                bars = listOf(Bar(tr(R.string.before), b)) + weeks.map { (w, list) -> Bar(tr(R.string.w, w + 1), avg(list)) },
                apps = apps,
            )
        }
    }
}
