package dev.odak.core

import dev.odak.data.BreakRecord
import dev.odak.data.OdakState
import dev.odak.data.Store
import kotlin.math.roundToInt

/** Uninterrupted use of one app; short gaps are bridged but do not count as use. */
data class Run(val start: Long, val end: Long, val ms: Long)

/** How an app is usually used. [usualMin] is 0 while there is too little data. */
data class Habit(val pkg: String, val usualMin: Int, val weekMs: Long, val weekRuns: List<Run>) {
    /** How many breaks the last 7 days would have had; at most one per run, because the rest of the run is unknown. */
    val weekBreaks: Int get() = weekRuns.count { it.ms >= Breaks.limitMinutes(usualMin) * 60_000L }
}

/** Pure rules of smart breaks: when a break starts and how long it lasts. */
object Breaks {
    const val WARN_MS = 2 * 60_000L
    const val EXTRA_MS = 5 * 60_000L
    /** A shorter gap does not start a new run. */
    private const val GAP_MS = 3 * 60_000L
    private const val WEEK_MS = 7 * 86_400_000L
    private const val MIN_RUNS = 5
    private const val DEFAULT_LIMIT = 15
    private val LENGTHS = listOf(10, 20, 40)

    /** One and a half times the usual run, between 10 and 30 minutes. */
    fun limitMinutes(usualMin: Int): Int =
        if (usualMin <= 0) DEFAULT_LIMIT else (usualMin * 1.5).roundToInt().coerceIn(10, 30)

    /** Runs in the sessions of a single app. */
    fun runs(sessions: List<UsageSession>): List<Run> {
        val out = mutableListOf<Run>()
        for (s in sessions.sortedBy { it.start }) {
            val last = out.lastOrNull()
            if (last != null && s.start - last.end < GAP_MS) {
                out[out.size - 1] = Run(last.start, maxOf(last.end, s.end), last.ms + s.millis)
            } else out += Run(s.start, s.end, s.millis)
        }
        return out
    }

    /**
     * The run going on now. Use before the end of the last break does not count: trying to open the app
     * during a break would otherwise join the runs on both sides of it.
     */
    fun currentRun(sessions: List<UsageSession>, now: Long, since: Long): Run? =
        runs(sessions.filter { it.end > since }.map { if (it.start < since) it.copy(start = since) else it })
            .lastOrNull()?.takeIf { now - it.end < GAP_MS }

    /**
     * Median run in minutes; quick looks under a minute are left out. A median, because runs cut short by a
     * break would pull an average down and make the limit tighter by itself.
     */
    fun usualMinutes(runs: List<Run>): Int {
        val ms = runs.map { it.ms }.filter { it >= 60_000L }.sorted()
        if (ms.size < MIN_RUNS) return 0
        return (ms[ms.size / 2] / 60_000.0).roundToInt()
    }

    fun habits(sessions: List<UsageSession>, now: Long): Map<String, Habit> =
        sessions.groupBy { it.pkg }.mapValues { (pkg, list) ->
            val runs = runs(list)
            val week = runs.filter { it.end > now - WEEK_MS }
            Habit(pkg, usualMinutes(runs), week.sumOf { it.ms }, week)
        }

    fun active(s: OdakState, pkg: String, now: Long): BreakRecord? =
        if (!s.breaks.watches(pkg)) null else s.breaks.records.lastOrNull { it.pkg == pkg && now >= it.startAt && now < it.endAt }

    fun allActive(s: OdakState, now: Long): List<BreakRecord> = s.breaks.apps.keys.mapNotNull { active(s, it, now) }

    /** End of the last break of the app, or 0. */
    fun lastEnd(s: OdakState, pkg: String): Long = s.breaks.records.lastOrNull { it.pkg == pkg }?.endAt ?: 0L

    /** Time left until the break; zero or less means it is due. */
    fun timeLeft(s: OdakState, pkg: String, run: Run): Long = limitMinutes(s.breaks.apps[pkg] ?: 0) * 60_000L - run.ms

    /** Each further break of the app on the same day is longer. */
    fun lengthMinutes(s: OdakState, pkg: String, now: Long): Int {
        val day = Store.dayKey(now)
        return LENGTHS[s.breaks.records.count { it.pkg == pkg && Store.dayKey(it.startAt) == day }.coerceAtMost(LENGTHS.size - 1)]
    }

    /** "5 more minutes" can be used once a day per app and never while strict mode is locked. */
    fun canTakeExtra(s: OdakState, pkg: String, now: Long): Boolean =
        !Rules.strictLocked(s, now) && s.breaks.extras[pkg]?.let { Store.dayKey(it) != Store.dayKey(now) } ?: true
}
