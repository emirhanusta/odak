package dev.odak.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.R
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.CheckCircle
import dev.odak.ui.changeColor
import dev.odak.ui.grow
import dev.odak.ui.TintedCard
import dev.odak.ui.SectionTitle
import dev.odak.ui.PercentRing
import dev.odak.ui.IconTile
import dev.odak.ui.HourBars
import dev.odak.ui.CompareBars
import dev.odak.core.Insight
import dev.odak.core.InsightKind
import dev.odak.core.InsightTopic
import dev.odak.core.InsightVisual
import dev.odak.core.Period
import dev.odak.core.Stats
import dev.odak.core.StatsReport
import dev.odak.tr
import dev.odak.ui.AppIcon
import dev.odak.ui.Pill
import dev.odak.ui.theme.C
import kotlin.math.abs

/** Insight filter; all except "All" are the groups in the list themselves. */
internal enum class InsightFilter(private val labelText: () -> String, private val emptyText: () -> String, val kinds: Set<InsightKind>) {
    ALL({ tr(R.string.all) }, { tr(R.string.nothing_stands_out_in_this_period) }, InsightKind.entries.toSet()),
    GOOD({ tr(R.string.going_well) }, { tr(R.string.no_notable_improvement_in_this_period) }, setOf(InsightKind.DOWN, InsightKind.GOOD)),
    ATTENTION({ tr(R.string.watch_out) }, { tr(R.string.nothing_to_watch_out_for_in) }, setOf(InsightKind.UP, InsightKind.WARN)),
    INFO({ tr(R.string.good_to_know) }, { tr(R.string.nothing_else_to_know_in) }, setOf(InsightKind.INFO));

    val label get() = labelText()
    val empty get() = emptyText()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InsightsSection(r: StatsReport, filter: InsightFilter, onFilter: (InsightFilter) -> Unit) {
    if (r.avgMs > 0) SummaryHero(r)

    val list = r.insights
    if (list.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InsightFilter.entries.forEach { f ->
            Pill("${f.label} ${list.count { it.kind in f.kinds }}", selected = f == filter, onClick = { onFilter(f) })
        }
    }
    val shown = list.filter { it.kind in filter.kinds }
    if (shown.isEmpty()) {
        if (list.isNotEmpty() || r.totalChange == null) Text((if (list.isEmpty()) InsightFilter.ALL else filter).empty, color = C.Muted)
        return
    }
    if (filter != InsightFilter.ALL) {
        shown.forEach { InsightCard(it) }
        return
    }
    listOf(InsightFilter.GOOD to C.Mint, InsightFilter.ATTENTION to C.Amber, InsightFilter.INFO to C.Lilac).forEach { (group, color) ->
        val items = shown.filter { it.kind in group.kinds }
        if (items.isNotEmpty()) SectionTitle(group.label, color = color)
        items.forEach { InsightCard(it) }
    }
}

/** Result of the period: how much less or more than the previous one. */
@Composable
private fun SummaryHero(r: StatsReport) {
    val change = r.totalChange
    val color = changeColor(change)
    TintedCard(color, strong = true, radius = 24.dp, padding = 20.dp) {
        Text(when (r.period) {
            Period.DAY -> tr(R.string.vs_the_same_time_yesterday_title)
            Period.WEEK -> tr(R.string.vs_the_previous_week_title)
            Period.MONTH -> tr(R.string.vs_last_month_title)
        }.takeIf { change != null } ?: tr(R.string.daily_average), fontSize = 13.sp, color = C.Text2)
        if (change == null) {
            Text(Stats.duration(r.avgMs), fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold)
            return@TintedCard
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(tr(R.string.percent, abs(change)), fontSize = 52.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, color = color)
            Column {
                Text(tr(if (change <= 0) R.string.less_screen_time else R.string.more_screen_time), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                val diff = abs(r.avgMs - r.prevAvgMs)
                val signed = (if (change <= 0) "−" else "+") + Stats.duration(diff)
                if (diff >= 60_000) Text(if (r.period == Period.DAY) signed else tr(R.string.a_day, signed), fontSize = 13.sp, color = C.Text2)
            }
        }
        CompareBars(r.prevAvgMs, r.avgMs, Stats.duration(r.prevAvgMs), Stats.duration(r.avgMs), color)
    }
}

@Composable
internal fun InsightCard(i: Insight) {
    val color = when (i.kind) {
        InsightKind.UP, InsightKind.WARN -> C.Amber
        InsightKind.DOWN, InsightKind.GOOD -> C.Mint
        InsightKind.INFO -> C.Lilac
    }
    TintedCard(color) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val pkg = i.pkg
            if (pkg != null) AppIcon(pkg, 42.dp)
            else IconTile(icon(i), color)
            Text(i.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            (i.visual as? InsightVisual.Ring)?.let { PercentRing(it.percent, color) }
        }
        when (val v = i.visual) {
            is InsightVisual.Compare -> CompareBars(v.before, v.now, v.beforeText, v.nowText, color)
            is InsightVisual.Hours -> HourBars(v.values, v.peak, color)
            is InsightVisual.Days -> DayDots(v.hits, v.labels, color)
            is InsightVisual.Counts -> CountBars(v.values, v.labels, color)
            is InsightVisual.Ring, null -> Unit
        }
        Text(i.text, fontSize = 13.sp, color = C.Muted, lineHeight = 19.sp)
    }
}

private fun icon(i: Insight): ImageVector = when (i.topic) {
    InsightTopic.NIGHT -> Icons.Outlined.Bedtime
    InsightTopic.HOUR -> Icons.Outlined.Schedule
    InsightTopic.MORNING -> Icons.Outlined.WbSunny
    InsightTopic.REBOUND -> Icons.Outlined.Replay
    InsightTopic.FOCUS -> Icons.Outlined.CenterFocusStrong
    InsightTopic.BREAK -> Icons.Outlined.Coffee
    InsightTopic.UNLOCK -> Icons.Outlined.LockOpen
    InsightTopic.APP, InsightTopic.OTHER -> when (i.kind) {
        InsightKind.UP -> Icons.AutoMirrored.Outlined.TrendingUp
        InsightKind.DOWN -> Icons.AutoMirrored.Outlined.TrendingDown
        InsightKind.WARN -> Icons.Outlined.ErrorOutline
        InsightKind.GOOD -> Icons.Outlined.CheckCircle
        InsightKind.INFO -> Icons.Outlined.Info
    }
}

/** A count per day. Day names do not fit in the month view. */
@Composable
private fun CountBars(values: List<Int>, labels: List<String>, color: Color) {
    val named = values.size <= 7
    val max = values.max().coerceAtLeast(1)
    val g = grow()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (named) 8.dp else 3.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, v ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height((52.dp * (v.toFloat() / max * g)).coerceAtLeast(4.dp)).clip(RoundedCornerShape(5.dp))
                    .background(if (v > 0) color else C.Border))
                if (named) Text(labels[i], fontSize = 11.sp, color = if (v > 0) C.Text2 else C.Muted)
            }
        }
    }
}

/** The days of the period; the days it happened on are coloured. Day names do not fit in the month view. */
@Composable
private fun DayDots(hits: List<Boolean>, labels: List<String>, color: Color) {
    val named = hits.size <= 7
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (named) 8.dp else 3.dp)) {
        hits.forEachIndexed { i, hit ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(if (hit) color else C.Border))
                if (named) Text(labels[i], fontSize = 11.sp, color = if (hit) C.Text2 else C.Muted)
            }
        }
    }
}
