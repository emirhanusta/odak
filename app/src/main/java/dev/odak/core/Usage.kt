package dev.odak.core

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dev.odak.ui.BlockActivity
import java.time.LocalDate
import java.time.ZoneId

/** A single interval in which an app was in the foreground. */
data class UsageSession(val pkg: String, val start: Long, val end: Long) {
    val millis: Long get() = end - start
}

/** Raw usage read from the events of a time range. */
data class UsageSlice(
    val sessions: List<UsageSession>,
    /** The times the screen was unlocked. */
    val unlocks: List<Long>,
)

/** Live summary of today (for limit checks). */
class UsageToday(
    private val ms: Map<String, Long>,
    private val openCounts: Map<String, Int>,
    /** Session starts per app (today and the last hour). */
    private val starts: Map<String, List<Long>> = emptyMap(),
    /** All sessions of today and the last hour. */
    private val sessions: List<UsageSession> = emptyList(),
) {
    fun millis(pkg: String): Long = ms[pkg] ?: 0L
    fun opens(pkg: String): Int = openCounts[pkg] ?: 0
    fun startsOf(pkg: String): List<Long> = starts[pkg].orEmpty()
    fun currentRun(pkg: String, now: Long, since: Long): Run? = Breaks.currentRun(sessions.filter { it.pkg == pkg }, now, since)
}

class UsageReader(private val context: Context) {
    private val usm = context.getSystemService(UsageStatsManager::class.java)
    /** Odak itself is screen time too; only the block screen does not count (see [read]). */
    private val ignored: Set<String> by lazy { ignoredPackages(context) - context.packageName }
    private val blockScreen = BlockActivity::class.java.name

    fun read(from: Long, to: Long): UsageSlice {
        val sessions = mutableListOf<UsageSession>()
        val unlocks = mutableListOf<Long>()
        val events = usm.queryEvents(from, to) ?: return UsageSlice(emptyList(), emptyList())
        val e = UsageEvents.Event()
        var curPkg: String? = null
        var curClass: String? = null
        var curStart = 0L
        fun close(at: Long) {
            val p = curPkg ?: return
            if (at > curStart && p !in ignored) sessions += UsageSession(p, maxOf(curStart, from), minOf(at, to))
            curPkg = null
        }
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val t = e.timeStamp
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> if (e.className == blockScreen) close(t) else {
                    curClass = e.className
                    if (curPkg != e.packageName) {
                        close(t)
                        curPkg = e.packageName
                        curStart = t
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    // The old screen's "stopped" event arrives after a new screen of the same app has opened; it does not end the session.
                    if (curPkg == e.packageName && curClass == e.className) close(t)
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> close(t)
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks += t
            }
        }
        // The app that is open right now
        close(to)
        return UsageSlice(merge(sessions), unlocks)
    }

    /** Merges sessions of the same app that are less than 2 s apart. */
    private fun merge(list: List<UsageSession>): List<UsageSession> {
        val out = mutableListOf<UsageSession>()
        for (s in list.sortedBy { it.start }) {
            val last = out.lastOrNull()
            if (last != null && last.pkg == s.pkg && s.start - last.end < 2_000) {
                out[out.size - 1] = last.copy(end = maxOf(last.end, s.end))
            } else out += s
        }
        return out
    }

    /** Habits from the last two weeks, or as far back as Android still has the events. Slow: call it in the background. */
    fun habits(now: Long = System.currentTimeMillis()): Map<String, Habit> = Breaks.habits(read(now - 14 * 86_400_000L, now).sessions, now)

    private var cache: Pair<Long, UsageToday>? = null

    /** Recalculates today's usage at most every 15 s. */
    @Synchronized
    fun today(now: Long = System.currentTimeMillis()): UsageToday {
        cache?.let { (at, v) -> if (now - at < 15_000) return v }
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // Also read the last hour before midnight, for the opens-per-hour limit.
        val from = minOf(start, now - 3_600_000L)
        val all = read(from, now)
        val todays = all.sessions.filter { it.end > start }.map { if (it.start < start) it.copy(start = start) else it }
        val ms = todays.groupBy { it.pkg }.mapValues { (_, v) -> v.sumOf { it.millis } }
        val opens = todays.groupingBy { it.pkg }.eachCount()
        val starts = all.sessions.filter { it.start >= now - 3_600_000L }.groupBy({ it.pkg }, { it.start })
        return UsageToday(ms, opens, starts, all.sessions).also { cache = now to it }
    }

    fun invalidate() { cache = null }

    companion object {
        fun ignoredPackages(context: Context): Set<String> {
            val pm = context.packageManager
            val homes = pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL
            ).map { it.activityInfo.packageName }
            return homes.toSet() + setOf(context.packageName, "com.android.systemui", "android")
        }
    }
}
