package dev.odak.core

import dev.odak.data.DaySummary
import dev.odak.data.OdakState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

enum class Period(val label: String) { DAY("Gün"), WEEK("Hafta"), MONTH("Ay") }

data class Bar(val label: String, val ms: Long)
data class Part(val label: String, val ms: Long, val change: Int?)
data class CategoryStat(val name: String, val ms: Long, val change: Int?)
data class AppStat(val pkg: String, val label: String, val ms: Long, val opens: Double, val change: Int?)
enum class InsightKind { UP, DOWN, WARN, INFO, GOOD }
data class Insight(val kind: InsightKind, val title: String, val text: String)

data class StatsReport(
    val period: Period,
    val totalLabel: String,
    val totalMs: Long,
    val totalChange: Int?,
    val changeLabel: String,
    val bars: List<Bar>,
    val unlocksPerDay: Double,
    val attempts: Int,
    val focusMs: Long,
    /** Günlük ortalama, saat başına (24). */
    val hourly: List<Long>,
    val peakHour: Int,
    val parts: List<Part>,
    /** Son 4 hafta, haftanın günü (Pzt=0) x 3 saatlik dilim (8), günlük ortalama ms. */
    val heat: List<List<Long>>,
    val heatPeak: Pair<Int, Int>?,
    val insights: List<Insight>,
    val categories: List<CategoryStat>,
    val apps: List<AppStat>,
    val avgFirstUseMin: Int?,
    val avgLastUseMin: Int?,
    val longest: Triple<String, Long, Long>?,
    val avgSessionMs: Long,
    val dayCount: Int,
)

object Stats {
    val DAY_SHORT = listOf("Pt", "Sa", "Ça", "Pe", "Cu", "Ct", "Pz")
    val DAY_LONG = listOf("Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar")

    fun build(
        period: Period,
        state: OdakState,
        days: (LocalDate, LocalDate) -> List<DaySummary>,
        catalog: AppCatalog,
        today: LocalDate = LocalDate.now(),
    ): StatsReport {
        val (from, to, prevFrom, prevTo) = when (period) {
            Period.DAY -> listOf(today, today, today.minusDays(1), today.minusDays(1))
            Period.WEEK -> listOf(today.minusDays(6), today, today.minusDays(13), today.minusDays(7))
            Period.MONTH -> listOf(today.withDayOfMonth(1), today, today.withDayOfMonth(1).minusMonths(1), today.withDayOfMonth(1).minusDays(1))
        }
        val cur = days(from, to)
        var prev = days(prevFrom, prevTo)
        if (period == Period.DAY && prev.isNotEmpty()) {
            // Bugünü dünün aynı saatine kadarki kısmıyla karşılaştır
            val nowH = LocalTime.now().hour
            prev = prev.map { truncateHours(it, nowH) }
        }
        val n = cur.size.coerceAtLeast(1)
        val pn = prev.size.coerceAtLeast(1)
        val hasPrev = prev.any { it.total > 0 }

        fun avg(list: List<DaySummary>, f: (DaySummary) -> Long) =
            if (list.isEmpty()) 0L else list.sumOf(f) / list.size
        fun change(curV: Double, prevV: Double): Int? =
            if (!hasPrev || prevV <= 0.0) null else (((curV - prevV) / prevV) * 100).roundToInt()

        val curTotal = cur.sumOf { it.total }
        val totalMs = if (period == Period.WEEK) curTotal / n else curTotal
        val curAvg = curTotal.toDouble() / n
        val prevAvg = prev.sumOf { it.total }.toDouble() / pn
        val totalChange = change(curAvg, prevAvg)

        val bars = when (period) {
            Period.DAY -> {
                val h = cur.firstOrNull()?.hourly ?: List(24) { 0L }
                (0 until 12).map { Bar("%02d".format(it * 2), h[it * 2] + h[it * 2 + 1]) }
            }
            Period.WEEK -> (0..6).map { i ->
                val d = from.plusDays(i.toLong())
                Bar(DAY_SHORT[d.dayOfWeek.value - 1], cur.firstOrNull { it.date == d }?.total ?: 0L)
            }
            Period.MONTH -> {
                val weeks = (today.lengthOfMonth() + 6) / 7
                (0 until weeks).map { w ->
                    Bar("${w + 1}. hf", cur.filter { (it.date.dayOfMonth - 1) / 7 == w }.sumOf { it.total })
                }
            }
        }

        val hourly = List(24) { h -> cur.sumOf { it.hourly[h] } / n }
        val prevHourly = List(24) { h -> prev.sumOf { it.hourly[h] } / pn }
        val peakHour = hourly.indices.maxByOrNull { hourly[it] } ?: 0
        val partDefs = listOf("Gece 00–06" to 0..5, "Sabah 06–12" to 6..11, "Öğle 12–18" to 12..17, "Akşam 18–24" to 18..23)
        val parts = partDefs.map { (label, r) ->
            val c = r.sumOf { hourly[it] }
            val p = r.sumOf { prevHourly[it] }
            Part(label, c, change(c.toDouble(), p.toDouble()))
        }

        // Isı haritası: son 28 gün
        val heatDays = days(today.minusDays(27), today)
        val heat = (0..6).map { wd ->
            val ds = heatDays.filter { it.date.dayOfWeek.value - 1 == wd }
            (0..7).map { slot ->
                if (ds.isEmpty()) 0L else ds.sumOf { d -> (0..2).sumOf { d.hourly[slot * 3 + it] } } / ds.size
            }
        }
        var heatPeak: Pair<Int, Int>? = null
        var heatMax = 0L
        heat.forEachIndexed { d, row -> row.forEachIndexed { s, v -> if (v > heatMax) { heatMax = v; heatPeak = d to s } } }

        // Uygulamalar
        fun appTotals(list: List<DaySummary>): Map<String, Pair<Long, Int>> {
            val m = mutableMapOf<String, Pair<Long, Int>>()
            list.forEach { d -> d.apps.forEach { (p, a) -> val o = m[p] ?: (0L to 0); m[p] = (o.first + a.ms) to (o.second + a.opens) } }
            return m
        }
        val curApps = appTotals(cur)
        val prevApps = appTotals(prev)
        val divisor = if (period == Period.DAY) 1 else n
        val apps = curApps.entries
            .map { (p, v) ->
                val pv = prevApps[p]?.first ?: 0L
                AppStat(p, catalog.label(p), v.first / divisor, v.second.toDouble() / divisor,
                    if (pv == 0L) null else change(v.first.toDouble() / n, pv.toDouble() / pn))
            }
            .filter { it.ms >= 30_000 }
            .sortedByDescending { it.ms }

        val catCur = mutableMapOf<String, Long>()
        val catPrev = mutableMapOf<String, Long>()
        curApps.forEach { (p, v) -> catCur.merge(catalog.category(p), v.first, Long::plus) }
        prevApps.forEach { (p, v) -> catPrev.merge(catalog.category(p), v.first, Long::plus) }
        val categories = catCur.entries.sortedByDescending { it.value }.map { (c, ms) ->
            CategoryStat(c, ms / divisor, change(ms.toDouble() / n, (catPrev[c] ?: 0L).toDouble() / pn))
        }

        // Denemeler ve odak
        val dayKeys = cur.map { it.date.toString() }.toSet()
        val attempts = state.attempts.filterKeys { it in dayKeys }.values.sumOf { it.values.sum() }
        val zone = ZoneId.systemDefault()
        fun dateOf(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        val focusRecords = state.focusHistory.filter { !dateOf(it.startAt).isBefore(from) && !dateOf(it.startAt).isAfter(to) }
        val focusMs = focusRecords.sumOf { it.endedAt - it.startAt } +
            (state.focus?.let { f -> if (!dateOf(f.startAt).isBefore(from)) minOf(System.currentTimeMillis(), f.endAt) - f.startAt else 0L } ?: 0L)

        val firstUses = cur.map { it.firstUseMin }.filter { it >= 0 }
        val lastUses = cur.map { it.lastUseMin }.filter { it >= 0 }
        val longestDay = cur.maxByOrNull { it.longestMs }?.takeIf { it.longestMs > 0 && it.longestPkg != null }
        val totalOpens = cur.sumOf { it.opens }

        val insights = insights(period, state, cur, prev, hasPrev, hourly, prevHourly, peakHour, curApps, prevApps,
            n, pn, catalog, focusRecords, totalChange)

        return StatsReport(
            period = period,
            totalLabel = when (period) {
                Period.DAY -> "Bugün, 2 saatlik dilimler"
                Period.WEEK -> "Son 7 gün, günlük ortalama"
                Period.MONTH -> "Bu ay toplam, haftalara göre"
            },
            totalMs = totalMs,
            totalChange = totalChange,
            changeLabel = when (period) { Period.DAY -> "dünün aynı saatine göre"; Period.WEEK -> "önceki 7 güne göre"; Period.MONTH -> "geçen ayın günlük ortalamasına göre" },
            bars = bars,
            unlocksPerDay = cur.sumOf { it.unlocks }.toDouble() / n,
            attempts = attempts,
            focusMs = focusMs,
            hourly = hourly,
            peakHour = peakHour,
            parts = parts,
            heat = heat,
            heatPeak = heatPeak,
            insights = insights,
            categories = categories,
            apps = apps,
            avgFirstUseMin = firstUses.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            avgLastUseMin = lastUses.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            longest = longestDay?.let { Triple(it.longestPkg!!, it.longestMs, it.longestStart) },
            avgSessionMs = if (totalOpens == 0) 0 else curTotal / totalOpens,
            dayCount = cur.size,
        )
    }

    internal fun truncateHours(d: DaySummary, untilHour: Int): DaySummary {
        val keep = d.hourly.take(untilHour + 1).sum()
        val ratio = if (d.total == 0L) 0.0 else keep.toDouble() / d.total
        return d.copy(
            hourly = d.hourly.mapIndexed { i, v -> if (i <= untilHour) v else 0L },
            apps = d.apps.mapValues { (pkg, a) ->
                if (a.hourly.any { it > 0 }) a.copy(
                    ms = a.hourly.take(untilHour + 1).sum(),
                    hourly = a.hourly.mapIndexed { i, v -> if (i <= untilHour) v else 0L },
                    opens = d.starts.count { (p, m) -> p == pkg && m < (untilHour + 1) * 60 },
                )
                else a.copy(ms = (a.ms * ratio).toLong(), opens = (a.opens * ratio).roundToInt())
            },
        )
    }

    private fun insights(
        period: Period, state: OdakState, cur: List<DaySummary>, prev: List<DaySummary>, hasPrev: Boolean,
        hourly: List<Long>, prevHourly: List<Long>, peakHour: Int,
        curApps: Map<String, Pair<Long, Int>>, prevApps: Map<String, Pair<Long, Int>>,
        n: Int, pn: Int, catalog: AppCatalog, focus: List<dev.odak.data.FocusRecord>, totalChange: Int?,
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        val prevName = when (period) { Period.DAY -> "düne"; Period.WEEK -> "önceki haftaya"; Period.MONTH -> "geçen aya" }
        if (cur.all { it.total == 0L }) return listOf(Insight(InsightKind.INFO, "Henüz yeterli veri yok",
            "Odak kullanım verisini topladıkça burada alışkanlıklarına dair analizler göreceksin."))

        // Genel değişim
        if (totalChange != null && kotlin.math.abs(totalChange) >= 10) {
            out += if (totalChange < 0) Insight(InsightKind.DOWN, "Ekran süren %${-totalChange} azaldı",
                "Günlük ortalaman ${prevName} göre düştü. Böyle devam!")
            else Insight(InsightKind.UP, "Ekran süren %$totalChange arttı", "Günlük ortalaman ${prevName} göre yükseldi.")
        }

        // Gece kullanımı
        val night = (0..5).sumOf { hourly[it] }
        val prevNight = (0..5).sumOf { prevHourly[it] }
        if (hasPrev && prevNight > 0 && kotlin.math.abs(night - prevNight) >= 5 * 60_000) {
            val pct = (((night - prevNight).toDouble() / prevNight) * 100).roundToInt()
            if (kotlin.math.abs(pct) >= 20) out += if (pct > 0)
                Insight(InsightKind.UP, "Gece kullanımın arttı",
                    "00:00–06:00 arası kullanım ${prevName} göre %$pct arttı (günde ortalama ${duration(night)}). Uyku kuralını biraz öne almayı düşünebilirsin.")
            else Insight(InsightKind.DOWN, "Gece kullanımın azaldı",
                "00:00–06:00 arası kullanım ${prevName} göre %${-pct} azaldı.")
        }

        // En çok artan ve azalan uygulama
        if (hasPrev) {
            val diffs = (curApps.keys + prevApps.keys).map { p ->
                val c = (curApps[p]?.first ?: 0L) / n
                val pv = (prevApps[p]?.first ?: 0L) / pn
                Triple(p, c, pv)
            }
            diffs.filter { it.third > 0 && it.second - it.third >= 10 * 60_000 }
                .maxByOrNull { it.second - it.third }?.let { (p, c, pv) ->
                    val pct = (((c - pv).toDouble() / pv) * 100).roundToInt()
                    out += Insight(InsightKind.UP, "${catalog.label(p)} %$pct arttı",
                        "Günlük ortalama ${duration(pv)} iken ${duration(c)} oldu. Bir günlük limit koymak işe yarayabilir.")
                }
            diffs.filter { it.third > 0 && it.third - it.second >= 10 * 60_000 }
                .maxByOrNull { it.third - it.second }?.let { (p, c, pv) ->
                    val pct = (((pv - c).toDouble() / pv) * 100).roundToInt()
                    val limited = state.limits.containsKey(p) || p in state.blockedApps
                    out += Insight(InsightKind.DOWN, "${catalog.label(p)} %$pct azaldı",
                        "Günlük ortalama ${duration(pv)} iken ${duration(c)} oldu" + if (limited) "; kuralların işe yarıyor." else ".")
                }
        }

        // Yoğun saat
        if (hourly[peakHour] > 0) out += Insight(InsightKind.INFO, "En yoğun saatin %02d:00".format(peakHour),
            "Bu saatte günde ortalama ${duration(hourly[peakHour])} telefondasın. Odak oturumu için iyi bir aday.")

        // Sabah
        val mornings = cur.filter { it.firstUseMin >= 0 }
        if (mornings.isNotEmpty()) {
            val avgHalf = mornings.sumOf { it.firstHalfHourMs } / mornings.size
            if (avgHalf >= 5 * 60_000) {
                val top = mornings.flatMap { d -> d.starts.filter { it.second in d.firstUseMin..d.firstUseMin + 30 }.map { it.first } }
                    .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(2).map { catalog.label(it.key) }
                out += Insight(InsightKind.INFO, "Sabahları ilk iş telefon",
                    "İlk açılıştan sonraki 30 dk'da ortalama ${duration(avgHalf)} ekrandasın" +
                        (if (top.isNotEmpty()) "; en çok ${top.joinToString(" ve ")}." else "."))
            }
        }

        // Engel biter bitmez geri dönme
        if (state.blockedApps.isNotEmpty() && state.schedules.isNotEmpty()) {
            var rebounds = 0
            var firstApp: String? = null
            for (d in cur) {
                val wd = d.date.dayOfWeek.value - 1
                val hit = state.schedules.filter { it.enabled && it.days and (1 shl wd) != 0 }.firstNotNullOfOrNull { sc ->
                    d.starts.firstOrNull { (p, m) -> p in state.blockedApps && m in sc.endMin..sc.endMin + 10 }
                }
                if (hit != null) { rebounds++; if (firstApp == null) firstApp = hit.first }
            }
            if (rebounds >= 2) out += Insight(InsightKind.WARN, "Engel biter bitmez geri dönüş",
                "${cur.size} günün $rebounds gününde bir kural biter bitmez ilk 10 dk içinde engelli bir uygulamayı açtın" +
                    (firstApp?.let { " (ör. ${catalog.label(it)})" } ?: "") + ".")
        }

        // Odak başarısı
        if (focus.size >= 3) {
            val done = focus.count { it.completed }
            val pct = done * 100 / focus.size
            val zone = ZoneId.systemDefault()
            val best = focus.groupBy { Instant.ofEpochMilli(it.startAt).atZone(zone).hour }
                .filter { it.value.size >= 2 }
                .maxByOrNull { e -> e.value.count { it.completed }.toDouble() / e.value.size }?.key
            out += Insight(if (pct >= 70) InsightKind.GOOD else InsightKind.WARN, "Odak başarın %$pct",
                "${focus.size} odak oturumunun $done tanesini tamamladın." +
                    (best?.let { " En başarılı olduğun saat %02d:00.".format(it) } ?: ""))
        }

        // Ekran açma
        val un = cur.sumOf { it.unlocks }.toDouble() / n
        val pun = prev.sumOf { it.unlocks }.toDouble() / pn
        if (hasPrev && pun > 0) {
            val pct = (((un - pun) / pun) * 100).roundToInt()
            if (kotlin.math.abs(pct) >= 20) out += Insight(if (pct > 0) InsightKind.UP else InsightKind.DOWN,
                "Telefonu açma sayın %${kotlin.math.abs(pct)} " + if (pct > 0) "arttı" else "azaldı",
                "Günde ortalama ${un.roundToInt()} kez ekran kilidini açıyorsun.")
        }
        return out.take(7)
    }

    fun duration(ms: Long): String {
        val m = (ms / 60_000).toInt()
        return when {
            ms in 1 until 60_000 -> "<1 dk"
            m >= 60 -> if (m % 60 == 0) "${m / 60} sa" else "${m / 60} sa ${m % 60} dk"
            else -> "$m dk"
        }
    }

    fun clock(min: Int): String = "%02d:%02d".format((min / 60) % 24, min % 60)
}
