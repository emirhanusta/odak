package dev.odak.core

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import dev.odak.ui.BlockActivity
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
class UsageToday(
    private val ms: Map<String, Long>,
    private val openCounts: Map<String, Int>,
    /** Uygulama başına oturum başlangıçları (bugün ve son 1 saat). */
    private val starts: Map<String, List<Long>> = emptyMap(),
) {
    fun millis(pkg: String): Long = ms[pkg] ?: 0L
    fun opens(pkg: String): Int = openCounts[pkg] ?: 0
    fun startsOf(pkg: String): List<Long> = starts[pkg].orEmpty()
}

class UsageReader(private val context: Context) {
    private val usm = context.getSystemService(UsageStatsManager::class.java)
    /** Odak'ın kendisi de ekran süresidir; yalnızca engel ekranı sayılmaz (bkz. [read]). */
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
                    // Aynı uygulamanın yeni ekranı açıldıktan sonra eskisinin "durdu" olayı gelir; o, oturumu bitirmez.
                    if (curPkg == e.packageName && curClass == e.className) close(t)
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
        // Saatlik açılış limiti için gece yarısından önceki son saati de oku.
        val from = minOf(start, now - 3_600_000L)
        val all = read(from, now)
        val todays = all.sessions.filter { it.end > start }.map { if (it.start < start) it.copy(start = start) else it }
        val ms = todays.groupBy { it.pkg }.mapValues { (_, v) -> v.sumOf { it.millis } }
        val opens = todays.groupingBy { it.pkg }.eachCount()
        val starts = all.sessions.filter { it.start >= now - 3_600_000L }.groupBy({ it.pkg }, { it.start })
        return UsageToday(ms, opens, starts).also { cache = now to it }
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
