package dev.odak.core

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import java.time.LocalDate
import java.time.ZoneId

/** Bir uygulamanın ön planda kaldığı tek bir aralık. */
data class UsageSession(val pkg: String, val start: Long, val end: Long) {
    val millis: Long get() = end - start
}

/** Bir zaman aralığında olaylardan çıkarılan ham kullanım. */
data class UsageSlice(
    val sessions: List<UsageSession>,
    /** Ekran kilidinin açıldığı anlar. */
    val unlocks: List<Long>,
)

/** Bugünün anlık özeti (limit kontrolleri için). */
class UsageToday(private val ms: Map<String, Long>, private val openCounts: Map<String, Int>) {
    fun millis(pkg: String): Long = ms[pkg] ?: 0L
    fun opens(pkg: String): Int = openCounts[pkg] ?: 0
}

class UsageReader(private val context: Context) {
    private val usm = context.getSystemService(UsageStatsManager::class.java)
    private val ignored: Set<String> by lazy { ignoredPackages(context) }

    fun read(from: Long, to: Long): UsageSlice {
        val sessions = mutableListOf<UsageSession>()
        val unlocks = mutableListOf<Long>()
        val events = usm.queryEvents(from, to) ?: return UsageSlice(emptyList(), emptyList())
        val e = UsageEvents.Event()
        var curPkg: String? = null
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
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (curPkg != e.packageName) {
                        close(t)
                        curPkg = e.packageName
                        curStart = t
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    if (curPkg == e.packageName) close(t)
                }
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.KEYGUARD_SHOWN -> close(t)
                UsageEvents.Event.KEYGUARD_HIDDEN -> unlocks += t
            }
        }
        // Şu an açık olan uygulama
        close(to)
        return UsageSlice(merge(sessions), unlocks)
    }

    /** Aynı uygulamanın 2 sn'den kısa aralıklarla bölünmüş oturumlarını birleştirir. */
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

    private var cache: Pair<Long, UsageToday>? = null

    /** Bugünün kullanımını en fazla 15 sn'de bir yeniden hesaplar. */
    @Synchronized
    fun today(now: Long = System.currentTimeMillis()): UsageToday {
        cache?.let { (at, v) -> if (now - at < 15_000) return v }
        val start = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val slice = read(start, now)
        val ms = slice.sessions.groupBy { it.pkg }.mapValues { (_, v) -> v.sumOf { it.millis } }
        val opens = slice.sessions.groupingBy { it.pkg }.eachCount()
        return UsageToday(ms, opens).also { cache = now to it }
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
