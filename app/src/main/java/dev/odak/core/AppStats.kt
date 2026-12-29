package dev.odak.core

import dev.odak.R
import dev.odak.tr
import dev.odak.trn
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
        val parts = listOf(tr(R.string.night_00_06) to 0..5, tr(R.string.morning_06_12) to 6..11, tr(R.string.afternoon_12_18) to 12..17, tr(R.string.evening_18_24) to 18..23)
            .map { (label, r) ->
                val c = r.sumOf { hourly[it] }
                val p = r.sumOf { prevHourly[it] }
                Part(label, c, if (!hasPrevHourly || p <= 0) null else (((c - p).toDouble() / p) * 100).roundToInt())
            }

        val (barsLabel, bars) = when (period) {
            Period.DAY -> tr(R.string.today_in_2_hour_slots) to (0 until 12).map { Bar("%02d".format(it * 2), hourly[it * 2] + hourly[it * 2 + 1]) }
            Period.WEEK -> tr(R.string.last_7_days) to (0..6).map { i ->
                val d = from.plusDays(i.toLong())
                Bar(Stats.DAY_SHORT[d.dayOfWeek.value - 1], cur.firstOrNull { it.date == d }?.apps?.get(pkg)?.ms ?: 0L)
            }
            Period.MONTH -> tr(R.string.this_month_by_day) to (1..today.lengthOfMonth()).map { dom ->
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

        val prevName = when (period) { Period.DAY -> tr(R.string.the_same_time_yesterday); Period.WEEK -> tr(R.string.the_previous_7_days); Period.MONTH -> tr(R.string.last_month) }
        val insights = mutableListOf<Insight>()
        if (change != null && abs(change) >= 10) insights += if (change > 0)
            Insight(InsightKind.UP, tr(R.string.up, change), tr(R.string.your_daily_average_compared_with, prevName, Stats.duration(prevAvg), Stats.duration(avg)))
        else Insight(InsightKind.DOWN, tr(R.string.down, -change), tr(R.string.your_daily_average_compared_with, prevName, Stats.duration(prevAvg), Stats.duration(avg)))
        if (hasHourly && hourly[peakHour] > 0) insights += Insight(InsightKind.INFO, tr(R.string.most_used_around, Stats.hour(peakHour)),
            tr(R.string.you_use_it_for_a_day, Stats.duration(hourly[peakHour])))
        val night = (0..5).sumOf { hourly[it] }
        if (avg > 0 && night * 100 / avg >= 20) insights += Insight(InsightKind.WARN, tr(R.string.high_night_time_use),
            tr(R.string.of_your_use_is_between_00, night * 100 / avg))
        val maxWd = weekdays.indices.maxByOrNull { weekdays[it] }
        val minWd = weekdays.indices.minByOrNull { weekdays[it] }
        if (maxWd != null && minWd != null && weekdays[maxWd] > 0 && weekdays[maxWd] >= 2 * weekdays[minWd].coerceAtLeast(1) && weekdays[maxWd] >= 10 * 60_000)
            insights += Insight(InsightKind.INFO, tr(R.string.peaks_on_s, Stats.DAY_LONG[maxWd]),
                tr(R.string.over_the_last_4_weeks_s, Stats.DAY_LONG[maxWd], Stats.duration(weekdays[maxWd])) +
                    tr(R.string.s, Stats.DAY_LONG[minWd], Stats.duration(weekdays[minWd])))
        if (opens > 0) {
            val sess = total / opens
            if (sess < 60_000 && opens / n >= 15) insights += Insight(InsightKind.WARN, tr(R.string.frequent_short_opens),
                tr(R.string.you_open_it_times_a_day, opens / n, sess / 1000))
        }
        if (attempts > 0) insights += Insight(InsightKind.GOOD, trn(R.plurals.blocked_times, attempts), trn(R.plurals.the_block_screen_stopped_you_times, attempts))

        return AppReport(
            pkg = pkg,
            label = catalog.label(pkg),
            category = catalog.category(pkg),
            period = period,
            totalMs = total,
            avgPerDayMs = avg,
            change = change,
            changeLabel = tr(R.string.vs, prevName),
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
