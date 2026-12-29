package dev.odak.core

import dev.odak.appLocale
import dev.odak.R
import dev.odak.tr
import dev.odak.trn
import dev.odak.data.DaySummary
import dev.odak.data.OdakState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt

enum class Period(private val text: () -> String) {
    DAY({ tr(R.string.day) }), WEEK({ tr(R.string.week) }), MONTH({ tr(R.string.month) });

    val label get() = text()
}

data class Bar(val label: String, val ms: Long)
data class Part(val label: String, val ms: Long, val change: Int?)
data class CategoryStat(val name: String, val ms: Long, val change: Int?)
data class AppStat(val pkg: String, val label: String, val ms: Long, val opens: Double, val change: Int?)
enum class InsightKind { UP, DOWN, WARN, INFO, GOOD }
/** What the insight is about; decides the icon of the card. */
enum class InsightTopic { APP, NIGHT, HOUR, MORNING, REBOUND, FOCUS, UNLOCK, BREAK, OTHER }

/** The small chart on an insight card. */
sealed interface InsightVisual {
    data class Compare(val before: Long, val now: Long, val beforeText: String, val nowText: String) : InsightVisual
    data class Hours(val values: List<Long>, val peak: Int) : InsightVisual
    data class Days(val hits: List<Boolean>, val labels: List<String>) : InsightVisual
    data class Counts(val values: List<Int>, val labels: List<String>) : InsightVisual
    data class Ring(val percent: Int) : InsightVisual
}

data class Insight(
    val kind: InsightKind,
    val title: String,
    val text: String,
    val topic: InsightTopic = InsightTopic.OTHER,
    val visual: InsightVisual? = null,
    /** The app, if the insight is about a single one. */
    val pkg: String? = null,
)

data class StatsReport(
    val period: Period,
    val totalLabel: String,
    val totalMs: Long,
    val totalChange: Int?,
    /** Daily average, and the daily average of the previous period. */
    val avgMs: Long,
    val prevAvgMs: Long,
    val changeLabel: String,
    val bars: List<Bar>,
    val unlocksPerDay: Double,
    val attempts: Int,
    val focusMs: Long,
    /** Daily average per hour (24). */
    val hourly: List<Long>,
    val peakHour: Int,
    val parts: List<Part>,
    /** Last 4 weeks, weekday (Mon=0) x 3-hour slot (8), daily average in ms. */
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
    val DAY_SHORT get() = listOf(tr(R.string.mo), tr(R.string.tu), tr(R.string.we), tr(R.string.th), tr(R.string.fr), tr(R.string.sa), tr(R.string.su))
    val DAY_LONG get() = listOf(tr(R.string.monday), tr(R.string.tuesday), tr(R.string.wednesday), tr(R.string.thursday), tr(R.string.friday), tr(R.string.saturday), tr(R.string.sunday))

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
            // Compare today with yesterday up to the same hour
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
                    Bar(tr(R.string.w, w + 1), cur.filter { (it.date.dayOfMonth - 1) / 7 == w }.sumOf { it.total })
                }
            }
        }

        val hourly = List(24) { h -> cur.sumOf { it.hourly[h] } / n }
        val prevHourly = List(24) { h -> prev.sumOf { it.hourly[h] } / pn }
        val peakHour = hourly.indices.maxByOrNull { hourly[it] } ?: 0
        val partDefs = listOf(tr(R.string.night_00_06) to 0..5, tr(R.string.morning_06_12) to 6..11, tr(R.string.afternoon_12_18) to 12..17, tr(R.string.evening_18_24) to 18..23)
        val parts = partDefs.map { (label, r) ->
            val c = r.sumOf { hourly[it] }
            val p = r.sumOf { prevHourly[it] }
            Part(label, c, change(c.toDouble(), p.toDouble()))
        }

        // Heat map: last 28 days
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

        // Apps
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

        // Attempts and focus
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
            n, pn, catalog, focusRecords)

        return StatsReport(
            period = period,
            totalLabel = when (period) {
                Period.DAY -> tr(R.string.today_in_2_hour_slots)
                Period.WEEK -> tr(R.string.last_7_days_daily_average)
                Period.MONTH -> tr(R.string.this_month_in_total_by_week)
            },
            totalMs = totalMs,
            totalChange = totalChange,
            avgMs = curAvg.toLong(),
            prevAvgMs = prevAvg.toLong(),
            changeLabel = when (period) { Period.DAY -> tr(R.string.vs_the_same_time_yesterday); Period.WEEK -> tr(R.string.vs_the_previous_7_days); Period.MONTH -> tr(R.string.vs_last_months_daily_average) },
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
        n: Int, pn: Int, catalog: AppCatalog, focus: List<dev.odak.data.FocusRecord>,
    ): List<Insight> {
        val out = mutableListOf<Insight>()
        val prevName = when (period) { Period.DAY -> tr(R.string.yesterday); Period.WEEK -> tr(R.string.the_previous_week); Period.MONTH -> tr(R.string.last_month) }
        if (cur.all { it.total == 0L }) return listOf(Insight(InsightKind.INFO, tr(R.string.not_enough_data_yet),
            tr(R.string.as_odak_collects_usage_data_you)))

        // Smart breaks
        breakInsight(period, state, cur)?.let { out += it }

        // Night use
        val night = (0..5).sumOf { hourly[it] }
        val prevNight = (0..5).sumOf { prevHourly[it] }
        if (hasPrev && prevNight > 0 && kotlin.math.abs(night - prevNight) >= 5 * 60_000) {
            val pct = (((night - prevNight).toDouble() / prevNight) * 100).roundToInt()
            val bars = compare(prevNight, night)
            if (kotlin.math.abs(pct) >= 20) out += if (pct > 0)
                Insight(InsightKind.UP, tr(R.string.your_night_time_use_is_up),
                    tr(R.string.use_between_00_00_and_06, prevName, pct, duration(night)), InsightTopic.NIGHT, bars)
            else Insight(InsightKind.DOWN, tr(R.string.your_night_time_use_is_down),
                tr(R.string.use_between_00_00_and_06_2, prevName, -pct), InsightTopic.NIGHT, bars)
        }

        // The apps that went up and down the most
        if (hasPrev) {
            val diffs = (curApps.keys + prevApps.keys).map { p ->
                val c = (curApps[p]?.first ?: 0L) / n
                val pv = (prevApps[p]?.first ?: 0L) / pn
                Triple(p, c, pv)
            }
            diffs.filter { !catalog.isOdak(it.first) && it.third > 0 && it.second - it.third >= 10 * 60_000 }
                .maxByOrNull { it.second - it.third }?.let { (p, c, pv) ->
                    val pct = (((c - pv).toDouble() / pv) * 100).roundToInt()
                    out += Insight(InsightKind.UP, tr(R.string.is_up, catalog.label(p), pct),
                        tr(R.string.that_is_more_a_day, duration(c - pv)), InsightTopic.APP, compare(pv, c), p)
                }
            diffs.filter { it.third > 0 && it.third - it.second >= 10 * 60_000 }
                .maxByOrNull { it.third - it.second }?.let { (p, c, pv) ->
                    val pct = (((pv - c).toDouble() / pv) * 100).roundToInt()
                    val limited = state.limits.containsKey(p) || p in state.blockedApps
                    out += Insight(InsightKind.DOWN, tr(R.string.is_down, catalog.label(p), pct),
                        tr(R.string.that_is_less_a_day, duration(pv - c)) + (if (limited) tr(R.string.your_rules_are_working) else "."), InsightTopic.APP, compare(pv, c), p)
                }
        }

        // Busiest hour
        if (hourly[peakHour] > 0) out += Insight(InsightKind.INFO, tr(R.string.your_busiest_hour_is, hour(peakHour)),
            tr(R.string.you_spend_on_your_phone_at, duration(hourly[peakHour])), InsightTopic.HOUR, InsightVisual.Hours(hourly, peakHour))

        // Morning
        val mornings = cur.filter { it.firstUseMin >= 0 }
        if (mornings.isNotEmpty()) {
            val avgHalf = mornings.sumOf { it.firstHalfHourMs } / mornings.size
            if (avgHalf >= 5 * 60_000) {
                val top = mornings.flatMap { d -> d.starts.filter { it.second in d.firstUseMin..d.firstUseMin + 30 }.map { it.first } }
                    .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(2).map { catalog.label(it.key) }
                out += Insight(InsightKind.INFO, tr(R.string.phone_first_thing_in_the_morning),
                    tr(R.string.in_the_30_minutes_after_your, duration(avgHalf)) +
                        (if (top.isNotEmpty()) tr(R.string.mostly, top.joinToString(tr(R.string.and))) else "."), InsightTopic.MORNING)
            }
        }

        // Going back as soon as a block ends
        if (state.blockedApps.isNotEmpty() && state.schedules.isNotEmpty()) {
            val hits = mutableListOf<Boolean>()
            var firstApp: String? = null
            for (d in cur) {
                val wd = d.date.dayOfWeek.value - 1
                val hit = state.schedules.filter { it.enabled && it.days and (1 shl wd) != 0 }.firstNotNullOfOrNull { sc ->
                    d.starts.firstOrNull { (p, m) -> p in state.blockedApps && m in sc.endMin..sc.endMin + 10 }
                }
                hits += hit != null
                if (hit != null && firstApp == null) firstApp = hit.first
            }
            val rebounds = hits.count { it }
            if (rebounds >= 2) out += Insight(InsightKind.WARN, tr(R.string.back_as_soon_as_the_block),
                tr(R.string.on_of_days_you_opened_a, cur.size, rebounds) +
                    (firstApp?.let { tr(R.string.e_g, catalog.label(it)) } ?: "") + ".",
                InsightTopic.REBOUND, InsightVisual.Days(hits, cur.map { DAY_SHORT[it.date.dayOfWeek.value - 1] }))
        }

        // Focus success
        if (focus.size >= 3) {
            val done = focus.count { it.completed }
            val pct = done * 100 / focus.size
            val zone = ZoneId.systemDefault()
            val best = focus.groupBy { Instant.ofEpochMilli(it.startAt).atZone(zone).hour }
                .filter { it.value.size >= 2 }
                .maxByOrNull { e -> e.value.count { it.completed }.toDouble() / e.value.size }?.key
            out += Insight(if (pct >= 70) InsightKind.GOOD else InsightKind.WARN, tr(R.string.your_focus_success_rate_is, pct),
                tr(R.string.you_completed_of_focus_sessions, focus.size, done) +
                    (best?.let { tr(R.string.your_most_successful_hour_is, hour(it)) } ?: ""), InsightTopic.FOCUS, InsightVisual.Ring(pct))
        }

        // Unlocks. Their hours are unknown, so half of today is not compared with all of yesterday.
        val un = cur.sumOf { it.unlocks }.toDouble() / n
        val pun = prev.sumOf { it.unlocks }.toDouble() / pn
        if (period != Period.DAY && hasPrev && pun > 0) {
            val pct = (((un - pun) / pun) * 100).roundToInt()
            if (kotlin.math.abs(pct) >= 20) out += Insight(if (pct > 0) InsightKind.UP else InsightKind.DOWN,
                if (pct > 0) tr(R.string.you_unlock_your_phone_more, pct) else tr(R.string.you_unlock_your_phone_less, -pct),
                tr(R.string.you_unlock_the_screen_times_a, un.roundToInt()), InsightTopic.UNLOCK,
                InsightVisual.Compare(pun.roundToInt().toLong(), un.roundToInt().toLong(), "${pun.roundToInt()}", "${un.roundToInt()}"))
        }
        return out.take(7)
    }

    /** The breaks of the period, and whether the app was opened again right after them. */
    internal fun breakInsight(period: Period, state: OdakState, cur: List<DaySummary>, now: Long = System.currentTimeMillis()): Insight? {
        val zone = ZoneId.systemDefault()
        val byDay = state.breaks.records.groupBy { Instant.ofEpochMilli(it.startAt).atZone(zone).toLocalDate() }
        val counts = cur.map { byDay[it.date].orEmpty().size }
        val total = counts.sum()
        if (total == 0) return null
        val days = cur.associateBy { it.date }
        // Only breaks that ended long enough ago to know.
        val ended = cur.flatMap { byDay[it.date].orEmpty() }.filter { it.endAt + RETURN_MIN * 60_000L < now }
        val calm = ended.count { b ->
            val end = Instant.ofEpochMilli(b.endAt).atZone(zone)
            val min = end.hour * 60 + end.minute
            days[end.toLocalDate()]?.starts.orEmpty().none { (p, m) -> p == b.pkg && m in min..min + RETURN_MIN }
        }
        val title = when (period) {
            Period.DAY -> trn(R.plurals.breaks_today, total)
            Period.WEEK -> trn(R.plurals.breaks_this_week, total)
            Period.MONTH -> trn(R.plurals.breaks_this_month, total)
        }
        val text = when {
            ended.isEmpty() -> tr(R.string.the_break_is_still_new)
            calm == 0 -> tr(R.string.you_went_back_right_after_each)
            else -> tr(R.string.after_of_breaks_you_did_not, ended.size, calm)
        }
        return Insight(if (ended.isEmpty() || calm * 2 >= ended.size) InsightKind.GOOD else InsightKind.INFO, title, text, InsightTopic.BREAK,
            if (period == Period.DAY) null else InsightVisual.Counts(counts, cur.map { DAY_SHORT[it.date.dayOfWeek.value - 1] }))
    }

    /** Opening the app within this many minutes after a break counts as going right back. */
    private const val RETURN_MIN = 10

    private fun compare(before: Long, now: Long): InsightVisual {
        fun text(ms: Long) = duration(ms).ifEmpty { tr(R.string.n_0_min) }
        return InsightVisual.Compare(before, now, text(before), text(now))
    }

    fun duration(ms: Long): String {
        val m = (ms / 60_000).toInt()
        return when {
            ms in 1 until 60_000 -> tr(R.string.n_1_min)
            m >= 60 -> if (m % 60 == 0) tr(R.string.h, m / 60) else tr(R.string.h_min, m / 60, m % 60)
            else -> tr(R.string.min, m)
        }
    }

    /** Short duration for chart labels, e.g. "1.5h" or "25m". */
    fun shortDuration(ms: Long): String {
        val m = ms / 60_000
        return if (m >= 60) tr(R.string.h_2, "%.1f".format(appLocale, m / 60.0)) else tr(R.string.m, m)
    }

    fun hour(h: Int): String = clock(h % 24 * 60)

    /** Countdown as minutes:seconds; hours:minutes:seconds if longer than an hour. */
    fun countdown(ms: Long): String = if (ms >= 3_600_000) "%d:%02d:%02d".format(ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60)
        else "%02d:%02d".format(ms / 60_000, (ms / 1000) % 60)

    fun clock(min: Int): String = "%02d:%02d".format((min / 60) % 24, min % 60)
}
