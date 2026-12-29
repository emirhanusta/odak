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

/** Bir günün kullanım özeti. Android olay geçmişini yalnızca birkaç gün tuttuğu için bunları biz saklarız. */
data class DaySummary(
    val date: LocalDate,
    val apps: Map<String, AppDay>,
    /** Saat başına toplam ekran süresi (ms), 24 eleman. */
    val hourly: List<Long>,
    val unlocks: Int,
    /** Günün ilk kullanımının dakikası (04:00 sonrası), yoksa -1. */
    val firstUseMin: Int,
    /** İlk kullanımdan sonraki 30 dk'da geçen süre (ms). */
    val firstHalfHourMs: Long,
    /** Son kullanımın dakikası (gece yarısından sonrası 24*60+ olarak), yoksa -1. */
    val lastUseMin: Int,
    val longestPkg: String?,
    val longestMs: Long,
    val longestStart: Long,
    /** Her açılışın "pkg@dakika" kaydı (engel sonrası geri dönme analizi için). */
    val starts: List<Pair<String, Int>>,
    val version: Int = VERSION,
) {
    val total: Long get() = apps.values.sumOf { it.ms }
    val opens: Int get() = apps.values.sumOf { it.opens }
}

/** Bir uygulamanın bir gündeki kullanımı. [hourly] saat başına ms (24), [longestMs] en uzun kesintisiz oturum. */
data class AppDay(val ms: Long, val opens: Int, val hourly: List<Long> = EMPTY_HOURS, val longestMs: Long = 0L)

val EMPTY_HOURS: List<Long> = List(24) { 0L }

const val VERSION = 3

class SummaryStore(context: Context, private val usage: UsageReader) {
    private val file = File(context.filesDir, "summaries.json")
    private val zone = ZoneId.systemDefault()
    private var cache: MutableMap<LocalDate, DaySummary>? = null

    private fun startOf(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    /** [from, to] arasındaki günlerin özetleri; bugün her zaman canlı hesaplanır. */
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
                // v2 öncesinde uygulama başına saatlik veri yok, v3 öncesinde çok ekranlı uygulamalar eksik sayılıyordu;
                // Android verisi duruyorsa yeniden hesapla.
                // Boş kayıt, izin yokken hesaplanmış olabilir; o da yeniden denenir.
                all.containsKey(d) && ((all.getValue(d).version >= VERSION && all.getValue(d).total > 0) || !d.isAfter(today.minusDays(10))) ->
                    out += all.getValue(d)
                // Android olayları ~10 gün tutar; daha eskisini hesaplamaya çalışmayız.
                d.isAfter(today.minusDays(10)) -> {
                    val fresh = compute(d, startOf(d.plusDays(1)))
                    // Android o günün bir kısmını silmişse yeni hesap eksik kalır; eldeki kaydı koru.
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

    /** Biten günleri kaydeder; Özet açılmasa da Android veriyi silmeden saklanmış olurlar. */
    fun saveFinishedDays() {
        val today = LocalDate.now()
        days(today.minusDays(9), today.minusDays(1))
    }

    /** Kayıt altındaki en eski gün (veri ne kadar geriye gidiyor). */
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
        // Son kullanım: ertesi günün 04:00'üne kadar olan oturumlar bu güne sayılmaz; basitçe günün son oturumu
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
