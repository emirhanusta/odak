package dev.odak.ui.screens

import dev.odak.R
import dev.odak.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.Bar
import dev.odak.core.InsightKind
import dev.odak.core.Period
import dev.odak.core.Permissions
import dev.odak.core.SinceInstall
import dev.odak.core.Stats
import dev.odak.core.StatsReport
import dev.odak.data.OdakState
import dev.odak.ui.AppIcon
import dev.odak.ui.ChangeText
import dev.odak.ui.OdakCard
import dev.odak.ui.roundCount
import dev.odak.ui.Pill
import dev.odak.ui.ProgressLine
import dev.odak.ui.Segmented
import dev.odak.ui.SectionTabs
import dev.odak.ui.SectionTitle
import dev.odak.ui.rememberResumeTick
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

@Composable
fun StatsScreen(state: OdakState, onApp: (String, Period) -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val resume = rememberResumeTick()
    var period by rememberSaveable { mutableStateOf(Period.WEEK) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var insightFilter by rememberSaveable { mutableStateOf(InsightFilter.ALL) }
    var section by rememberSaveable { mutableStateOf(StatsSection.GENERAL) }
    val report by produceState<StatsReport?>(null, period, resume) {
        value = withContext(Dispatchers.IO) {
            if (!Permissions.usageAccess(context)) null
            else Stats.build(period, app.store.current, { a, b -> app.summaries.days(a, b) }, app.catalog)
        }
    }

    val since by produceState<SinceInstall?>(null, resume) {
        value = withContext(Dispatchers.IO) {
            if (!Permissions.usageAccess(context)) return@withContext null
            val today = LocalDate.now()
            val installed = Instant.ofEpochMilli(context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime)
                .atZone(ZoneId.systemDefault()).toLocalDate()
            SinceInstall.build(installed, today, app.summaries.days(installed.minusDays(10), today.minusDays(1)))
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr(R.string.summary), style = MaterialTheme.typography.headlineMedium)
            SectionTabs(StatsSection.entries.map { it.label }, section.ordinal) { section = StatsSection.entries[it] }
            Segmented(Period.entries.map { it.label }, period.ordinal) { period = Period.entries[it] }
        }
        // Her bölüm kendi başından başlar.
        key(section) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val r = report
                when {
                    !Permissions.usageAccess(context) ->
                        Text(tr(R.string.the_summary_needs_the_usage_access), color = C.Muted)
                    r == null -> Text(tr(R.string.calculating), color = C.Muted)
                    else -> when (section) {
                        StatsSection.GENERAL -> GeneralSection(r, since)
                        StatsSection.APPS -> AppsSection(r, showAll, { showAll = !showAll }, onApp)
                        StatsSection.HOURS -> {
                            HourlyCard(r)
                            SectionTitle(tr(R.string.your_week_at_a_glance))
                            HeatCard(r)
                        }
                        StatsSection.INSIGHTS -> InsightsSection(r, insightFilter) { insightFilter = it }
                    }
                }
            }
        }
    }
}

private enum class StatsSection(private val text: () -> String) {
    GENERAL({ tr(R.string.overview) }), APPS({ tr(R.string.apps) }), HOURS({ tr(R.string.hours) }), INSIGHTS({ tr(R.string.insights) });

    val label get() = text()
}

@Composable
private fun GeneralSection(r: StatsReport, since: SinceInstall?) {
    TotalCard(r)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Tile(Modifier.weight(1f), r.unlocksPerDay.roundToInt().toString(), if (r.period == Period.DAY) tr(R.string.unlocks) else tr(R.string.unlocks_day))
        Tile(Modifier.weight(1f), r.attempts.toString(), tr(R.string.blocked), C.Amber)
        Tile(Modifier.weight(1f), Stats.duration(r.focusMs).ifEmpty { tr(R.string.n_0_min) }, tr(R.string.in_focus), C.Mint)
    }
    if (r.period == Period.MONTH && r.dayCount < 10) {
        Text(tr(R.string.note_android_keeps_old_usage_data),
            fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
    }

    if (since != null) {
        SectionTitle(tr(R.string.since_odak))
        SinceInstallCard(since)
    }

    SectionTitle(tr(R.string.habits))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Habit(Modifier.weight(1f), tr(R.string.first_unlock), r.avgFirstUseMin?.let { Stats.clock(it) } ?: "–", tr(R.string.average))
        Habit(Modifier.weight(1f), tr(R.string.last_use), r.avgLastUseMin?.let { Stats.clock(it) } ?: "–", tr(R.string.average),
            amber = (r.avgLastUseMin ?: 0) >= 23 * 60)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val l = r.longest
        Habit(Modifier.weight(1f), tr(R.string.longest_session_2), l?.let { Stats.duration(it.second) } ?: "–",
            l?.let {
                val t = Instant.ofEpochMilli(it.third).atZone(ZoneId.systemDefault())
                "${OdakApp.instance.catalog.label(it.first).take(14)}, ${Stats.DAY_SHORT[t.dayOfWeek.value - 1]} %02d:%02d".format(t.hour, t.minute)
            } ?: "")
        val s = r.avgSessionMs / 1000
        Habit(Modifier.weight(1f), tr(R.string.average_session_2), if (s >= 60) tr(R.string.min_s, s / 60, s % 60) else tr(R.string.s_2, s), tr(R.string.per_open))
    }
}

@Composable
private fun AppsSection(r: StatsReport, showAll: Boolean, onToggleAll: () -> Unit, onApp: (String, Period) -> Unit) {
    OdakCard(padding = 16.dp, radius = 18.dp) {
        val max = r.apps.maxOfOrNull { it.ms }?.coerceAtLeast(1) ?: 1
        if (r.apps.isEmpty()) Text(tr(R.string.no_usage_in_this_period), color = C.Muted, fontSize = 13.sp)
        r.apps.take(if (showAll) r.apps.size else TOP_APPS).forEachIndexed { i, a ->
            Row(Modifier.clickable { onApp(a.pkg, r.period) }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIcon(a.pkg, 38.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row {
                        Text(a.label, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(Stats.duration(a.ms) + perDay(r), fontSize = 13.sp, color = C.Text2)
                    }
                    ProgressLine(a.ms.toFloat() / max, C.Palette[i % C.Palette.size], 5.dp)
                    Row {
                        val opens = roundCount(a.opens)
                        Text(tr(R.string.opened_times, opens) + perDay(r), fontSize = 11.sp, color = C.Muted, modifier = Modifier.weight(1f))
                        ChangeText(a.change, 11)
                    }
                }
                Text("›", fontSize = 18.sp, color = C.Muted)
            }
        }
        if (r.apps.size > TOP_APPS) Text(if (showAll) tr(R.string.show_less) else tr(R.string.show_all, r.apps.size),
            color = C.Mint, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.fillMaxWidth().clickable { onToggleAll() }.padding(top = 4.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }

    if (r.categories.isNotEmpty()) {
        SectionTitle(tr(R.string.categories))
        OdakCard {
            val total = r.categories.sumOf { it.ms }.coerceAtLeast(1)
            Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                r.categories.forEachIndexed { i, c ->
                    if (c.ms > 0) Box(Modifier.weight(c.ms.toFloat() / total).fillMaxHeight().background(C.Palette[i % C.Palette.size]))
                }
            }
            r.categories.forEachIndexed { i, c ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(C.Palette[i % C.Palette.size]))
                    Text(c.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text(Stats.duration(c.ms) + perDay(r), fontSize = 14.sp, color = C.Text2)
                    ChangeText(c.change)
                }
            }
        }
    }
}

/** Analiz filtresi; bilgi türündekiler ne iyi ne kötü olduğu için yalnızca "Tümü"nde görünür. */
private enum class InsightFilter(private val labelText: () -> String, private val emptyText: () -> String, val kinds: Set<InsightKind>) {
    ALL({ tr(R.string.all) }, { tr(R.string.nothing_stands_out_in_this_period) }, InsightKind.entries.toSet()),
    GOOD({ tr(R.string.going_well) }, { tr(R.string.no_notable_improvement_in_this_period) }, setOf(InsightKind.DOWN, InsightKind.GOOD)),
    ATTENTION({ tr(R.string.watch_out) }, { tr(R.string.nothing_to_watch_out_for_in) }, setOf(InsightKind.UP, InsightKind.WARN));

    val label get() = labelText()
    val empty get() = emptyText()
}

@Composable
private fun InsightsSection(r: StatsReport, filter: InsightFilter, onFilter: (InsightFilter) -> Unit) {
    if (r.insights.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InsightFilter.entries.forEach { f ->
            Pill("${f.label} ${r.insights.count { it.kind in f.kinds }}", selected = f == filter, onClick = { onFilter(f) })
        }
    }
    val shown = r.insights.filter { it.kind in filter.kinds }
    if (shown.isEmpty()) Text((if (r.insights.isEmpty()) InsightFilter.ALL else filter).empty, color = C.Muted)
    shown.forEach { ins ->
        val (fg, bg, glyph) = when (ins.kind) {
            InsightKind.UP -> Triple(C.Amber, C.AmberDark, "↑")
            InsightKind.DOWN -> Triple(C.Mint, C.MintDark, "↓")
            InsightKind.WARN -> Triple(C.Amber, C.AmberDark, "!")
            InsightKind.GOOD -> Triple(C.Mint, C.MintDark, "✓")
            InsightKind.INFO -> Triple(C.Lilac, C.LilacDark, "i")
        }
        OdakCard(padding = 14.dp, radius = 16.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(bg), contentAlignment = Alignment.Center) {
                    Text(glyph, color = fg, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(ins.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(ins.text, fontSize = 13.sp, color = C.Muted, lineHeight = 19.sp)
                }
            }
        }
    }
}

/** "Tümünü göster"e dokunmadan listelenen uygulama sayısı. */
private const val TOP_APPS = 8

private fun perDay(r: StatsReport) = if (r.period == Period.DAY) "" else tr(R.string.day_2)

@Composable
private fun TotalCard(r: StatsReport) {
    OdakCard {
        Text(r.totalLabel, fontSize = 13.sp, color = C.Muted)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(Stats.duration(r.totalMs).ifEmpty { tr(R.string.n_0_min) }, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            r.totalChange?.let {
                Text((if (it <= 0) "↓ " else "↑ ") + tr(R.string.percent, kotlin.math.abs(it)) + " " + r.changeLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = if (it <= 0) C.Mint else C.Amber, modifier = Modifier.padding(bottom = 6.dp))
            }
        }
        val max = r.bars.maxOfOrNull { it.ms }?.coerceAtLeast(1) ?: 1
        Bars(r.bars, 150) { b -> if (b.ms == max && b.ms > 0) C.Amber else if (b.ms > 0) C.Mint else C.Border }
    }
}

/** Yüklemeden önceki günlük ortalama ile sonrası; seçili dönemden bağımsızdır. */
@Composable
private fun SinceInstallCard(s: SinceInstall) {
    OdakCard {
        Text(tr(R.string.average_daily_screen_time), fontSize = 13.sp, color = C.Muted)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(Stats.duration(s.beforeMs), fontSize = 18.sp, color = C.Muted, modifier = Modifier.padding(bottom = 2.dp))
            Text("→", fontSize = 18.sp, color = C.Muted, modifier = Modifier.padding(bottom = 2.dp))
            Text(Stats.duration(s.afterMs), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Box(Modifier.padding(bottom = 4.dp)) { if (s.change != 0) ChangeText(s.change, 14) }
        }
        Bars(s.bars, 110) { b -> if (b === s.bars.first()) C.Muted else if (b.ms > s.beforeMs) C.Amber else C.Mint }
        s.apps.forEach { a ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppIcon(a.pkg, 26.dp)
                Text(OdakApp.instance.catalog.label(a.pkg), fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Text("${dur(a.beforeMs)} → ${dur(a.afterMs)}", fontSize = 13.sp, color = C.Text2)
                ChangeText(a.change)
            }
        }
        Text(tr(R.string.compares_the_days_before_with_the, s.beforeDays, s.afterDays), fontSize = 12.sp, color = C.Muted)
    }
}

private fun dur(ms: Long) = Stats.duration(ms).ifEmpty { tr(R.string.n_0_min) }

@Composable
private fun Bars(bars: List<Bar>, height: Int, color: (Bar) -> Color) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val max = bars.maxOfOrNull { it.ms }?.coerceAtLeast(1) ?: 1
        Row(Modifier.fillMaxWidth().height(height.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            bars.forEach { b ->
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                    Text(if (b.ms > 0) Stats.shortDuration(b.ms) else "–", fontSize = 10.sp, color = C.Muted, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier.width(26.dp).height(((height - 32) * b.ms.toFloat() / max).coerceAtLeast(3f).dp)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                            .background(color(b)),
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            bars.forEach { Text(it.label, fontSize = 11.sp, color = C.Muted, modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
    }
}

@Composable
private fun HourlyCard(r: StatsReport) {
    OdakCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(C.AmberDark), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.TrendingUp, null, tint = C.Amber, modifier = Modifier.size(20.dp))
            }
            Column {
                Text(tr(R.string.busiest_hour), fontSize = 12.sp, color = C.Muted)
                Text("${Stats.hour(r.peakHour)} – ${Stats.hour(r.peakHour + 1)} · " +
                    (if (r.period == Period.DAY) "" else tr(R.string.avg)) + Stats.duration(r.hourly[r.peakHour]).ifEmpty { tr(R.string.n_0_min) },
                    fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        val max = r.hourly.max().coerceAtLeast(1)
        Row(Modifier.fillMaxWidth().height(110.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            r.hourly.forEachIndexed { h, v ->
                Box(
                    Modifier.weight(1f).height((104 * v.toFloat() / max).coerceAtLeast(2f).dp)
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(if (h == r.peakHour && v > 0) C.Amber else if (v > 0) Color(0xFF3FA37D) else C.Border),
                )
            }
        }
        Row { listOf("00", "06", "12", "18", "23").forEachIndexed { i, l ->
            Text(l, fontSize = 11.sp, color = C.Muted, modifier = Modifier.weight(1f),
                textAlign = if (i == 4) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Start)
        } }
        r.parts.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { p ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(C.Surface2).padding(horizontal = 12.dp, vertical = 10.dp)) {
                        Text(p.label, fontSize = 11.sp, color = C.Muted)
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(Stats.duration(p.ms).ifEmpty { tr(R.string.n_0_min) }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            ChangeText(p.change)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatCard(r: StatsReport) {
    OdakCard(padding = 16.dp) {
        val max = r.heat.flatten().max().coerceAtLeast(1)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Spacer(Modifier.width(26.dp))
            (0..7).forEach { Text("%02d".format(it * 3), fontSize = 10.sp, color = C.Muted, modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            r.heat.forEachIndexed { d, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(Stats.DAY_SHORT[d], fontSize = 11.sp, color = C.Muted, modifier = Modifier.width(26.dp))
                    row.forEachIndexed { s, v ->
                        val peak = r.heatPeak == (d to s)
                        val level = if (v == 0L) 0 else (1 + (3 * v.toFloat() / max).toInt()).coerceAtMost(4)
                        Box(
                            Modifier.weight(1f).height(22.dp).clip(RoundedCornerShape(5.dp))
                                .background(if (peak) C.Amber else C.Heat[level]),
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val peak = r.heatPeak
            Text(
                if (peak != null) tr(R.string.busiest_last_4_weeks, Stats.DAY_LONG[peak.first], Stats.hour(peak.second * 3)) else tr(R.string.no_data_yet),
                fontSize = 12.sp, color = C.Muted, modifier = Modifier.weight(1f),
            )
            Text(tr(R.string.less), fontSize = 11.sp, color = C.Muted)
            C.Heat.forEach { Box(Modifier.padding(start = 3.dp).size(12.dp).clip(RoundedCornerShape(3.dp)).background(it)) }
            Text(tr(R.string.more), fontSize = 11.sp, color = C.Muted)
        }
    }
}

@Composable
private fun Tile(modifier: Modifier, value: String, label: String, color: Color = C.Text) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(C.Surface).padding(12.dp)) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        Text(label, fontSize = 12.sp, color = C.Muted, lineHeight = 15.sp)
    }
}

@Composable
private fun Habit(modifier: Modifier, label: String, value: String, sub: String, amber: Boolean = false) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(C.Surface).padding(14.dp)) {
        Text(label, fontSize = 12.sp, color = C.Muted)
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (amber) C.Amber else C.Text, maxLines = 1)
        Text(sub, fontSize = 11.sp, color = C.Muted, maxLines = 1)
    }
}
