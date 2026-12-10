package dev.odak.core

import dev.odak.data.DaySummary
import dev.odak.data.OdakState
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

/** Tek bir uygulamanın seçili dönemdeki ayrıntılı özeti. */
data class AppReport(
    val pkg: String,
    val label: String,
    val category: String,
    val period: Period,
    /** Dönem toplamı. */
    val totalMs: Long,
    val avgPerDayMs: Long,
    /** Günlük ortalamanın önceki döneme göre değişimi (%). */
    val change: Int?,
    val changeLabel: String,
    /** Toplam ekran süresi içindeki payı (%). */
    val sharePct: Int,
    val opens: Int,
    val opensPerDay: Double,
    val avgSessionMs: Long,
    val longestMs: Long,
    val longestDate: LocalDate?,
    val barsLabel: String,
    val bars: List<Bar>,
    /** Günlük ortalama, saat başına. Eski kayıtlarda boş olabilir. */
    val hourly: List<Long>,
    val hasHourly: Boolean,
    val peakHour: Int,
    val parts: List<Part>,
    /** Son 4 hafta, haftanın günlerine göre günlük ortalama (Pzt=0). */
    val weekdays: List<Long>,
    val avgFirstOpenMin: Int?,
    val daysUsed: Int,
    val dayCount: Int,
    val attempts: Int,
    val insights: List<Insight>,
)

object AppStats {
    fun build(
        pkg: String,
        period: Period,
        state: OdakState,
        days: (LocalDate, LocalDate) -> List<DaySummary>,
        catalog: AppCatalog,
        today: LocalDate = LocalDate.now(),
        nowHour: Int = LocalTime.now().hour,
    ): AppReport {
        val (from, to, prevFrom, prevTo) = when (period) {
            Period.DAY -> listOf(today, today, today.minusDays(1), today.minusDays(1))
            Period.WEEK -> listOf(today.minusDays(6), today, today.minusDays(13), today.minusDays(7))
            Period.MONTH -> listOf(today.withDayOfMonth(1), today, today.withDayOfMonth(1).minusMonths(1), today.withDayOfMonth(1).minusDays(1))
        }
        val cur = days(from, to)
        var prev = days(prevFrom, prevTo)
        if (period == Period.DAY) prev = prev.map { Stats.truncateHours(it, nowHour) }
        val n = cur.size.coerceAtLeast(1)
        val pn = prev.size.coerceAtLeast(1)

        val total = cur.sumOf { it.apps[pkg]?.ms ?: 0L }
        val prevTotal = prev.sumOf { it.apps[pkg]?.ms ?: 0L }
        val avg = total / n
        val prevAvg = prevTotal / pn
        val change = if (prevAvg <= 0L) null else (((avg - prevAvg).toDouble() / prevAvg) * 100).roundToInt()
        val allTotal = cur.sumOf { it.total }
        val opens = cur.sumOf { it.apps[pkg]?.opens ?: 0 }

        val longestDay = cur.maxByOrNull { it.apps[pkg]?.longestMs ?: 0L }?.takeIf { (it.apps[pkg]?.longestMs ?: 0L) > 0 }

        val hourly = List(24) { h -> cur.sumOf { it.apps[pkg]?.hourly?.get(h) ?: 0L } / n }
        val prevHourly = List(24) { h -> prev.sumOf { it.apps[pkg]?.hourly?.get(h) ?: 0L } / pn }
        val hasHourly = hourly.any { it > 0 }
        val hasPrevHourly = prevHourly.any { it > 0 }
        val peakHour = hourly.indices.maxByOrNull { hourly[it] } ?: 0
        val parts = listOf("Gece 00–06" to 0..5, "Sabah 06–12" to 6..11, "Öğle 12–18" to 12..17, "Akşam 18–24" to 18..23)
            .map { (label, r) ->
                val c = r.sumOf { hourly[it] }
                val p = r.sumOf { prevHourly[it] }
                Part(label, c, if (!hasPrevHourly || p <= 0) null else (((c - p).toDouble() / p) * 100).roundToInt())
            }

        val (barsLabel, bars) = when (period) {
            Period.DAY -> "Bugün, 2 saatlik dilimler" to (0 until 12).map { Bar("%02d".format(it * 2), hourly[it * 2] + hourly[it * 2 + 1]) }
            Period.WEEK -> "Son 7 gün" to (0..6).map { i ->
                val d = from.plusDays(i.toLong())
                Bar(Stats.DAY_SHORT[d.dayOfWeek.value - 1], cur.firstOrNull { it.date == d }?.apps?.get(pkg)?.ms ?: 0L)
            }
            Period.MONTH -> "Bu ay, günlere göre" to (1..today.lengthOfMonth()).map { dom ->
                Bar(if (dom == 1 || dom % 5 == 0) "$dom" else "", cur.firstOrNull { it.date.dayOfMonth == dom }?.apps?.get(pkg)?.ms ?: 0L)
            }
        }

        val heatDays = days(today.minusDays(27), today)
        val weekdays = (0..6).map { wd ->
            val ds = heatDays.filter { it.date.dayOfWeek.value - 1 == wd }
            if (ds.isEmpty()) 0L else ds.sumOf { it.apps[pkg]?.ms ?: 0L } / ds.size
        }

        val firstOpens = cur.mapNotNull { d -> d.starts.filter { it.first == pkg && it.second >= 4 * 60 }.minOfOrNull { it.second } }
        val dayKeys = cur.map { it.date.toString() }.toSet()
        val attempts = state.attempts.filterKeys { it in dayKeys }.values.sumOf { it[pkg] ?: 0 }

        val prevName = when (period) { Period.DAY -> "dünün aynı saatine"; Period.WEEK -> "önceki 7 güne"; Period.MONTH -> "geçen aya" }
        val insights = mutableListOf<Insight>()
        if (change != null && abs(change) >= 10) insights += if (change > 0)
            Insight(InsightKind.UP, "%$change arttı", "Günlük ortalaman ${prevName} göre ${Stats.duration(prevAvg)} → ${Stats.duration(avg)}.")
        else Insight(InsightKind.DOWN, "%${-change} azaldı", "Günlük ortalaman ${prevName} göre ${Stats.duration(prevAvg)} → ${Stats.duration(avg)}.")
        if (hasHourly && hourly[peakHour] > 0) insights += Insight(InsightKind.INFO, "En çok %02d:00 civarında".format(peakHour),
            "Bu saatte günde ortalama ${Stats.duration(hourly[peakHour])} kullanıyorsun.")
        val night = (0..5).sumOf { hourly[it] }
        if (avg > 0 && night * 100 / avg >= 20) insights += Insight(InsightKind.WARN, "Gece kullanımı yüksek",
            "Kullanımının %${night * 100 / avg} kadarı 00:00–06:00 arasında.")
        val maxWd = weekdays.indices.maxByOrNull { weekdays[it] }
        val minWd = weekdays.indices.minByOrNull { weekdays[it] }
        if (maxWd != null && minWd != null && weekdays[maxWd] > 0 && weekdays[maxWd] >= 2 * weekdays[minWd].coerceAtLeast(1) && weekdays[maxWd] >= 10 * 60_000)
            insights += Insight(InsightKind.INFO, "${Stats.DAY_LONG[maxWd]} günleri zirve",
                "Son 4 haftada ${Stats.DAY_LONG[maxWd].lowercase()} günleri ortalama ${Stats.duration(weekdays[maxWd])}, " +
                    "${Stats.DAY_LONG[minWd].lowercase()} günleri ${Stats.duration(weekdays[minWd])}.")
        if (opens > 0) {
            val sess = total / opens
            if (sess < 60_000 && opens / n >= 15) insights += Insight(InsightKind.WARN, "Sık ve kısa açılışlar",
                "Günde ortalama ${opens / n} kez açıp her seferinde ${sess / 1000} sn kalıyorsun; refleks kontrol olabilir.")
        }
        if (attempts > 0) insights += Insight(InsightKind.GOOD, "$attempts kez engellendi", "Bu dönemde engel ekranı $attempts kez seni durdurdu.")

        return AppReport(
            pkg = pkg,
            label = catalog.label(pkg),
            category = catalog.category(pkg),
            period = period,
            totalMs = total,
            avgPerDayMs = avg,
            change = change,
            changeLabel = "$prevName göre",
            sharePct = if (allTotal == 0L) 0 else (total * 100 / allTotal).toInt(),
            opens = opens,
            opensPerDay = opens.toDouble() / n,
            avgSessionMs = if (opens == 0) 0 else total / opens,
            longestMs = longestDay?.apps?.get(pkg)?.longestMs ?: 0L,
            longestDate = longestDay?.date,
            barsLabel = barsLabel,
            bars = bars,
            hourly = hourly,
            hasHourly = hasHourly,
            peakHour = peakHour,
            parts = parts,
            weekdays = weekdays,
            avgFirstOpenMin = firstOpens.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            daysUsed = cur.count { (it.apps[pkg]?.ms ?: 0L) > 0 },
            dayCount = cur.size,
            attempts = attempts,
            insights = insights,
        )
    }
}
