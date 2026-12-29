package dev.odak.data

import android.content.Context
import dev.odak.core.UsageReader
import dev.odak.core.UsageSlice
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Usage summary of one day. Android keeps the event history for only a few days, so we store these ourselves. */
data class DaySummary(
    val date: LocalDate,
    val apps: Map<String, AppDay>,
    /** Total screen time per hour (ms), 24 items. */
    val hourly: List<Long>,
    val unlocks: Int,
    /** Minute of the first use of the day (after 04:00), or -1. */
    val firstUseMin: Int,
    /** Time spent in the 30 min after the first use (ms). */
    val firstHalfHourMs: Long,
    /** Minute of the last use (after midnight as 24*60+), or -1. */
    val lastUseMin: Int,
    val longestPkg: String?,
    val longestMs: Long,
    val longestStart: Long,
    /** A "pkg@minute" record of every open (for the insight about going back after a block). */
    val starts: List<Pair<String, Int>>,
    val version: Int = VERSION,
) {
    val total: Long get() = apps.values.sumOf { it.ms }
    val opens: Int get() = apps.values.sumOf { it.opens }
}

/** Usage of one app on one day. [hourly] is ms per hour (24), [longestMs] the longest uninterrupted session. */
data class AppDay(val ms: Long, val opens: Int, val hourly: List<Long> = EMPTY_HOURS, val longestMs: Long = 0L)

val EMPTY_HOURS: List<Long> = List(24) { 0L }

const val VERSION = 3

class SummaryStore(context: Context, private val usage: UsageReader) {
    private val file = File(context.filesDir, "summaries.json")
    private val zone = ZoneId.systemDefault()
    private var cache: MutableMap<LocalDate, DaySummary>? = null

    private fun startOf(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Summaries of the days in [from, to]; today is always calculated live. */
    @Synchronized
    fun days(from: LocalDate, to: LocalDate): List<DaySummary> {
        val all = loadAll()
        val today = LocalDate.now()
        var dirty = false
        val out = mutableListOf<DaySummary>()
        var d = from
        while (!d.isAfter(to)) {
            when {
                d.isAfter(today) -> Unit
                d == today -> out += compute(d, System.currentTimeMillis())
                // Before v2 there is no hourly data per app, and before v3 apps with several screens were undercounted;
                // recalculate if Android still has the data.
                // An empty record may have been calculated without the permission; that one is retried too.
                all.containsKey(d) && ((all.getValue(d).version >= VERSION && all.getValue(d).total > 0) || !d.isAfter(today.minusDays(10))) ->
                    out += all.getValue(d)
                // Android keeps events for ~10 days; we do not try to calculate anything older.
                d.isAfter(today.minusDays(10)) -> {
                    val fresh = compute(d, startOf(d.plusDays(1)))
                    // If Android has deleted part of that day, the new result is incomplete; keep the record we have.
                    val s = all[d]?.takeIf { it.total > fresh.total }?.copy(version = VERSION) ?: fresh
                    all[d] = s
                    out += s
                    dirty = true
                }
            }
            d = d.plusDays(1)
        }
        if (dirty) save(all)
        return out
    }

    /** Saves finished days, so they are kept before Android deletes the data even if Summary is never opened. */
    fun saveFinishedDays() {
        val today = LocalDate.now()
        days(today.minusDays(9), today.minusDays(1))
    }

    /** The oldest recorded day (how far back the data goes). */
    fun earliest(): LocalDate? = loadAll().keys.minOrNull()

    private fun compute(d: LocalDate, end: Long): DaySummary {
        val start = startOf(d)
        val slice: UsageSlice = usage.read(start, end)
        val hourly = LongArray(24)
        val appHourly = mutableMapOf<String, LongArray>()
        for (s in slice.sessions) {
            val ah = appHourly.getOrPut(s.pkg) { LongArray(24) }
            var t = s.start
            while (t < s.end) {
                val h = Instant.ofEpochMilli(t).atZone(zone).hour
                val hourEnd = start + (h + 1) * 3_600_000L
                val segEnd = minOf(s.end, hourEnd.coerceAtLeast(t + 1))
                hourly[h] += segEnd - t
                ah[h] += segEnd - t
                t = segEnd
            }
        }
        val apps = slice.sessions.groupBy { it.pkg }.mapValues { (p, v) ->
            AppDay(v.sumOf { it.millis }, v.size, appHourly.getValue(p).toList(), v.maxOf { it.millis })
        }
        fun minuteOf(t: Long): Int = ((t - start) / 60_000L).toInt()
        val dayUse = slice.sessions.filter { minuteOf(it.start) >= 4 * 60 }
        val first = dayUse.minByOrNull { it.start }
        val firstHalf = first?.let { f ->
            val until = f.start + 30 * 60_000L
            slice.sessions.filter { it.start < until && it.end > f.start }
                .sumOf { minOf(it.end, until) - maxOf(it.start, f.start) }
        } ?: 0L
        // Last use: sessions until 04:00 of the next day do not count for this day; simply the last session of the day
        val last = slice.sessions.maxByOrNull { it.end }
        val longest = slice.sessions.maxByOrNull { it.millis }
        return DaySummary(
            date = d,
            apps = apps,
            hourly = hourly.toList(),
            unlocks = slice.unlocks.size,
            firstUseMin = first?.let { minuteOf(it.start) } ?: -1,
            firstHalfHourMs = firstHalf,
            lastUseMin = last?.let { minuteOf(it.end) } ?: -1,
            longestPkg = longest?.pkg,
            longestMs = longest?.millis ?: 0L,
            longestStart = longest?.start ?: 0L,
            starts = slice.sessions.map { it.pkg to minuteOf(it.start) },
        )
    }

    private fun loadAll(): MutableMap<LocalDate, DaySummary> {
        cache?.let { return it }
        val map = mutableMapOf<LocalDate, DaySummary>()
        try {
            if (file.exists()) {
                val root = JSONObject(file.readText())
                for (key in root.keys()) map[LocalDate.parse(key)] = fromJson(LocalDate.parse(key), root.getJSONObject(key))
            }
        } catch (_: Exception) {
        }
        cache = map
        return map
    }

    private fun save(all: MutableMap<LocalDate, DaySummary>) {
        val cutoff = LocalDate.now().minusDays(400)
        all.keys.removeAll { it.isBefore(cutoff) }
        val root = JSONObject()
        all.forEach { (d, s) -> root.put(d.toString(), toJson(s)) }
        val tmp = File(file.parentFile, "summaries.json.tmp")
        tmp.writeText(root.toString())
        tmp.renameTo(file)
    }

    private fun toJson(s: DaySummary) = JSONObject().apply {
        put("v", s.version)
        put("apps", JSONObject().apply {
            s.apps.forEach { (p, a) -> put(p, JSONArray(listOf(a.ms, a.opens, a.longestMs, JSONArray(a.hourly)))) }
        })
        put("hourly", JSONArray(s.hourly))
        put("unlocks", s.unlocks)
        put("first", s.firstUseMin)
        put("firstHalf", s.firstHalfHourMs)
        put("last", s.lastUseMin)
        put("longestPkg", s.longestPkg ?: "")
        put("longestMs", s.longestMs)
        put("longestStart", s.longestStart)
        put("starts", JSONArray(s.starts.map { "${it.first}@${it.second}" }))
    }

    private fun fromJson(d: LocalDate, o: JSONObject): DaySummary {
        val appsO = o.getJSONObject("apps")
        val hourlyA = o.getJSONArray("hourly")
        val startsA = o.optJSONArray("starts") ?: JSONArray()
        return DaySummary(
            date = d,
            apps = appsO.keys().asSequence().associateWith {
                val a = appsO.getJSONArray(it)
                val h = a.optJSONArray(3)
                AppDay(a.getLong(0), a.getInt(1), if (h != null && h.length() == 24) List(24) { i -> h.getLong(i) } else EMPTY_HOURS, a.optLong(2))
            },
            hourly = List(24) { hourlyA.getLong(it) },
            unlocks = o.optInt("unlocks"),
            firstUseMin = o.optInt("first", -1),
            firstHalfHourMs = o.optLong("firstHalf"),
            lastUseMin = o.optInt("last", -1),
            longestPkg = o.optString("longestPkg").ifEmpty { null },
            longestMs = o.optLong("longestMs"),
            longestStart = o.optLong("longestStart"),
            starts = List(startsA.length()) {
                val v = startsA.getString(it); v.substringBeforeLast('@') to v.substringAfterLast('@').toInt()
            },
            version = o.optInt("v", 1),
        )
    }
}
