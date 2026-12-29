package dev.odak.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Replay
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.R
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

/** Analiz filtresi; bilgi türündekiler ne iyi ne kötü olduğu için yalnızca "Tümü"nde görünür. */
internal enum class InsightFilter(private val labelText: () -> String, private val emptyText: () -> String, val kinds: Set<InsightKind>) {
    ALL({ tr(R.string.all) }, { tr(R.string.nothing_stands_out_in_this_period) }, InsightKind.entries.toSet()),
    GOOD({ tr(R.string.going_well) }, { tr(R.string.no_notable_improvement_in_this_period) }, setOf(InsightKind.DOWN, InsightKind.GOOD)),
    ATTENTION({ tr(R.string.watch_out) }, { tr(R.string.nothing_to_watch_out_for_in) }, setOf(InsightKind.UP, InsightKind.WARN));

    val label get() = labelText()
    val empty get() = emptyText()
}

@Composable
internal fun InsightsSection(r: StatsReport, filter: InsightFilter, onFilter: (InsightFilter) -> Unit) {
    if (r.avgMs > 0) SummaryHero(r)

    val list = r.insights
    if (list.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
    Group(InsightFilter.GOOD.label, C.Mint, shown.filter { it.kind in InsightFilter.GOOD.kinds })
    Group(InsightFilter.ATTENTION.label, C.Amber, shown.filter { it.kind in InsightFilter.ATTENTION.kinds })
    Group(tr(R.string.good_to_know), C.Lilac, shown.filter { it.kind == InsightKind.INFO })
}

@Composable
private fun Group(title: String, color: Color, items: List<Insight>) {
    if (items.isEmpty()) return
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Text2, letterSpacing = 0.3.sp)
    }
    items.forEach { InsightCard(it) }
}

/** Dönemin sonucu: önceki döneme göre ne kadar az ya da fazla. */
@Composable
private fun SummaryHero(r: StatsReport) {
    val change = r.totalChange
    val color = if (change == null) C.Lilac else if (change <= 0) C.Mint else C.Amber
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
private fun InsightCard(i: Insight) {
    val color = when (i.kind) {
        InsightKind.UP, InsightKind.WARN -> C.Amber
        InsightKind.DOWN, InsightKind.GOOD -> C.Mint
        InsightKind.INFO -> C.Lilac
    }
    TintedCard(color) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val pkg = i.pkg
            if (pkg != null) AppIcon(pkg, 42.dp)
            else Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon(i), null, tint = color, modifier = Modifier.size(22.dp))
            }
            Text(i.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            (i.visual as? InsightVisual.Ring)?.let { Ring(it.percent, color) }
        }
        when (val v = i.visual) {
            is InsightVisual.Compare -> CompareBars(v.before, v.now, v.beforeText, v.nowText, color)
            is InsightVisual.Hours -> HourBars(v.values, v.peak, color)
            is InsightVisual.Days -> DayDots(v.hits, v.labels, color)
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
    InsightTopic.UNLOCK -> Icons.Outlined.LockOpen
    InsightTopic.APP ->
        if (i.kind == InsightKind.UP) Icons.AutoMirrored.Outlined.TrendingUp else Icons.AutoMirrored.Outlined.TrendingDown
    InsightTopic.OTHER -> Icons.Outlined.Info
}

/** Sol üstten hafifçe renklenen, ince çerçeveli kart. */
@Composable
private fun TintedCard(color: Color, strong: Boolean = false, radius: Dp = 20.dp, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(C.Surface)
            .background(Brush.linearGradient(listOf(color.copy(alpha = if (strong) 0.26f else 0.09f), Color.Transparent)))
            .border(1.dp, Brush.linearGradient(listOf(color.copy(alpha = if (strong) 0.45f else 0.25f), C.Line)), shape)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/** Kart açılırken grafiklerin 0'dan dolması için 0..1. */
@Composable
private fun grow(): Float {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
    return a.value
}

/** Önceki dönem ile şimdiki, aynı ölçekte iki çubuk. */
@Composable
private fun CompareBars(before: Long, now: Long, beforeText: String, nowText: String, color: Color) {
    val max = maxOf(before, now, 1)
    val g = grow()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(Triple(tr(R.string.before), before to beforeText, false), Triple(tr(R.string.now), now to nowText, true)).forEach { (label, v, current) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(label, fontSize = 12.sp, color = C.Muted, maxLines = 1, modifier = Modifier.width(46.dp))
                Box(Modifier.weight(1f)) {
                    Box(Modifier.fillMaxWidth((v.first.toFloat() / max * g).coerceAtLeast(0.03f)).height(10.dp).clip(CircleShape).background(
                        if (current) Brush.horizontalGradient(listOf(color.copy(alpha = 0.55f), color)) else Brush.horizontalGradient(listOf(C.Muted.copy(alpha = 0.35f), C.Muted.copy(alpha = 0.5f)))))
                }
                Text(v.second, fontSize = 13.sp, fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1,
                    color = if (current) C.Text else C.Muted, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
            }
        }
    }
}

@Composable
private fun HourBars(values: List<Long>, peak: Int, color: Color) {
    val max = values.max().coerceAtLeast(1)
    val g = grow()
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            values.forEachIndexed { h, v ->
                Box(Modifier.weight(1f).height((52 * v.toFloat() / max * g).coerceAtLeast(3f).dp).clip(RoundedCornerShape(3.dp))
                    .background(if (h == peak) color else color.copy(alpha = if (v > 0) 0.28f else 0.10f)))
            }
        }
        Row {
            listOf("00", "06", "12", "18").forEach { Text(it, fontSize = 11.sp, color = C.Muted, modifier = Modifier.weight(1f)) }
        }
    }
}

/** Dönemin günleri; olayın yaşandığı günler renkli. Ay görünümünde gün adları sığmaz. */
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

@Composable
private fun Ring(percent: Int, color: Color) {
    val g = grow()
    Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(progress = { percent / 100f * g }, modifier = Modifier.size(54.dp), color = color, trackColor = C.Border,
            strokeWidth = 5.dp, strokeCap = StrokeCap.Round, gapSize = 0.dp)
        Text(tr(R.string.percent, percent), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}
