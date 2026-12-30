package dev.odak.ui.screens

import dev.odak.R
import dev.odak.ui.changeColor
import dev.odak.ui.TintedCard
import dev.odak.ui.IconTile
import dev.odak.ui.CompareBars
import dev.odak.tr
import dev.odak.trn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.Breaks
import dev.odak.core.Morning
import dev.odak.core.Permissions
import dev.odak.data.BreakRecord
import dev.odak.core.Rules
import dev.odak.core.Stats
import dev.odak.data.AppLimit
import dev.odak.data.DaySummary
import dev.odak.data.OdakState
import dev.odak.ui.AppIcon
import dev.odak.ui.OdakCard
import dev.odak.ui.PrimaryButton
import dev.odak.ui.ProgressLine
import dev.odak.ui.SectionTitle
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import android.text.format.DateFormat
import dev.odak.appLocale

private data class TodayUsage(val day: DaySummary, val change: Int?, val yesterdayMs: Long)

/** Home page: are the blocks on, how much have I used today, start focusing. */
@Composable
fun TodayScreen(
    state: OdakState,
    needsSetup: Boolean,
    onFocus: () -> Unit,
    onStrict: () -> Unit,
    onSetup: () -> Unit,
    onStats: () -> Unit,
    onBlocks: () -> Unit,
    onBreaks: () -> Unit = {},
    onSchedules: () -> Unit = {},
) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var ruleFor by rememberSaveable { mutableStateOf<String?>(null) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(1000); value = System.currentTimeMillis() }
    }
    val usage by produceState<TodayUsage?>(null, now / 60_000) {
        value = withContext(Dispatchers.IO) {
            if (!Permissions.usageAccess(context)) return@withContext null
            val today = LocalDate.now()
            val days = app.summaries.days(today.minusDays(1), today)
            val t = days.lastOrNull() ?: return@withContext null
            val yesterday = days.firstOrNull { it.date != today }?.hourly?.take(LocalTime.now().hour + 1)?.sum() ?: 0L
            TodayUsage(t, if (yesterday > 0) (((t.total - yesterday).toDouble() / yesterday) * 100).toInt() else null, yesterday)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(LocalDate.now().format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(appLocale, "dMMMMEEEE"), appLocale)), fontSize = 13.sp, color = C.Muted)
                Text(tr(R.string.today), style = MaterialTheme.typography.headlineMedium)
            }
            // Shown while it is off too, so the feature does not stay hidden in Settings.
            val strict = state.strict.enabled
            val tint = if (strict) C.Mint else C.Muted
            Row(
                Modifier.clip(RoundedCornerShape(12.dp)).background(if (strict) C.MintDark else C.Surface).clickable(onClick = onStrict).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(if (strict) Icons.Outlined.Lock else Icons.Outlined.LockOpen, null, tint = tint, modifier = Modifier.size(14.dp))
                Text(if (strict) tr(R.string.strict_mode_on_2) else tr(R.string.strict_mode_off), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tint)
            }
        }

        if (needsSetup) TintedCard(C.Amber, onClick = onSetup) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconTile(Icons.Outlined.WarningAmber, C.Amber)
                Text(tr(R.string.permissions_needed_for_blocking_are_missing), fontSize = 14.sp, color = C.Text)
            }
        }

        val (title, text) = protection(state, now)
        val on = title != NO_BLOCKS && title != WAITING
        TintedCard(if (on) C.Mint else null, onClick = onBlocks) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconTile(Icons.Outlined.Shield, if (on) C.Mint else C.Muted)
                Column(Modifier.weight(1f)) {
                    Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(text, fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp)
                }
                Text("›", fontSize = 20.sp, color = C.Muted)
            }
        }

        Breaks.allActive(state, now).forEach { BreakCard(it, now, onBreaks) }
        FocusCard(state, now, onFocus)
        SchedulesRow(state, now, onSchedules)
        UsageCard(usage, onStats)

        // How much is left in apps with a limit. A limit has no effect on an app that is always blocked.
        val limits = state.limits.values.filter { (it.minutes > 0 || it.opens > 0) && !state.appAlwaysBlocked(it.pkg) }
        val day = usage?.day
        if (limits.isNotEmpty() && day != null) {
            SectionTitle(tr(R.string.limits), color = C.Amber)
            OdakCard(padding = 16.dp, radius = 18.dp) {
                limits.forEach { l -> LimitProgress(l, day) { ruleFor = l.pkg } }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    ruleFor?.let { AppRuleSheet(it, state) { ruleFor = null } }
}

/** The way to the schedules: what is running now, or what comes next. */
@Composable
private fun SchedulesRow(state: OdakState, now: Long, onClick: () -> Unit) {
    val morning = Morning.activeUntil(state, now)
    val running = Rules.activeSchedules(state, now).maxByOrNull { it.second }
    val text = when {
        morning != null -> tr(R.string.morning_focus) + " · " + tr(R.string.running_until, dayAndClock(morning))
        running != null -> running.first.name + " · " + tr(R.string.running_until, dayAndClock(running.second))
        else -> Rules.nextSchedule(state, now)?.let { tr(R.string.next, it.first.name, dayAndClock(it.second)) }
            ?: tr(if (state.morning.enabled) R.string.morning_focus_is_on else R.string.blocks_that_start_by_themselves)
    }
    val color = when { morning != null -> C.Amber; running != null -> C.Mint; else -> null }
    TintedCard(color, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(if (morning != null) Icons.Outlined.WbTwilight else Icons.Outlined.CalendarMonth, color ?: C.Lilac)
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.schedules), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(text, fontSize = 13.sp, color = C.Text2)
            }
            if (morning != null) Text(Stats.countdown(morning - now), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Amber)
            else Text("›", fontSize = 20.sp, color = C.Muted)
        }
    }
}

/** A break that is going on; it leaves the page when the break ends. */
@Composable
private fun BreakCard(b: BreakRecord, now: Long, onClick: () -> Unit) {
    val left = b.endAt - now
    TintedCard(C.Amber, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AppIcon(b.pkg, 42.dp)
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.on_a_break, OdakApp.instance.catalog.label(b.pkg)), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(tr(R.string.opens_at, dayAndClock(b.endAt)), fontSize = 13.sp, color = C.Text2)
            }
            Text(Stats.countdown(left), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Amber)
        }
        ProgressLine(1f - left.toFloat() / (b.endAt - b.startAt).coerceAtLeast(1), C.Amber)
    }
}

private val NO_BLOCKS get() = tr(R.string.no_blocks_yet)
private val WAITING get() = tr(R.string.blocks_are_waiting)

/** Title and description of the protection state. */
private fun protection(state: OdakState, now: Long): Pair<String, String> {
    val breaks = state.breaks.enabled && state.breaks.apps.isNotEmpty()
    if (state.blockedApps.isEmpty() && state.blockedSites.isEmpty() && state.keywords.isEmpty() && state.shortsBlocked.isEmpty() && !breaks) {
        return NO_BLOCKS to tr(R.string.tap_to_choose_apps_or_sites)
    }
    // Only blocks that are really active right now count.
    val all = Rules.blockingActive(state, now)
    val apps = state.blockedApps.count { all || it !in state.focusApps }
    val sites = (state.blockedSites + state.keywords).count { all || it !in state.focusSites }
    val shorts = state.shortsBlocked.count { all || it !in state.focusShorts }
    val counts = listOfNotNull(
        apps.takeIf { it > 0 }?.let { trn(R.plurals.apps_3, it) },
        sites.takeIf { it > 0 }?.let { trn(R.plurals.sites, it) },
        shorts.takeIf { it > 0 }?.let { trn(R.plurals.feeds, it) },
        tr(R.string.smart_breaks).takeIf { breaks },
    ).joinToString(" · ")
    return when {
        counts.isNotEmpty() -> tr(R.string.blocks_are_on) to counts
        else -> {
            val next = Rules.nextSchedule(state, now)
            WAITING to (next?.let { tr(R.string.next, it.first.name, dayAndClock(it.second)) } ?: tr(R.string.they_apply_when_you_start_a))
        }
    }
}

private val FOCUS_PRESETS = listOf(25, 45, 60)

@Composable
private fun FocusCard(state: OdakState, now: Long, onFocus: () -> Unit) {
    val f = state.focus
    if (f != null && Rules.focusActive(state, now)) {
        val left = (f.endAt - now).coerceAtLeast(0)
        TintedCard(C.Mint, strong = true, radius = 24.dp, padding = 20.dp, spacing = 10.dp, onClick = onFocus) {
            Text(tr(R.string.focus_session_running), fontSize = 13.sp, color = C.Text2)
            Text(tr(R.string.left, Stats.countdown(left)), fontSize = 34.sp, fontWeight = FontWeight.Bold)
            ProgressLine(left.toFloat() / (f.endAt - f.startAt).coerceAtLeast(1), C.Mint, 8.dp)
        }
        return
    }
    val app = OdakApp.instance
    val minutes = state.focusMinutes
    var picking by rememberSaveable { mutableStateOf(false) }
    OdakCard {
        Text(tr(R.string.focus), style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FOCUS_PRESETS.forEach { m -> DurationChip(Modifier.weight(1f), tr(R.string.min, m), minutes == m) { app.store.update { it.copy(focusMinutes = m) } } }
            CustomChip(Modifier.weight(1f), minutes.takeIf { it !in FOCUS_PRESETS }) { picking = true }
        }
        PrimaryButton(tr(R.string.start_2), onClick = {
            app.actions.startFocus(minutes)
            onFocus()
        })
    }
    if (picking) DurationSheet(minutes, state.strict.enabled && state.strict.lockSession, onDismiss = { picking = false }) { m ->
        picking = false
        app.actions.startFocus(m)
        onFocus()
    }
}

@Composable
private fun UsageCard(usage: TodayUsage?, onStats: () -> Unit) {
    val app = OdakApp.instance
    TintedCard(usage?.let { changeColor(it.change) }, strong = usage != null, radius = 24.dp, padding = 20.dp, onClick = onStats) {
        Row {
            Text(tr(R.string.screen_time), fontSize = 13.sp, color = C.Text2, modifier = Modifier.weight(1f))
            Text("›", fontSize = 20.sp, color = C.Muted)
        }
        if (usage == null) {
            Text(if (Permissions.usageAccess(LocalContext.current)) tr(R.string.calculating) else tr(R.string.usage_access_is_needed), fontSize = 14.sp, color = C.Muted)
            return@TintedCard
        }
        val total = Stats.duration(usage.day.total).ifEmpty { tr(R.string.n_0_min) }
        Column {
            Text(total, fontSize = 44.sp, lineHeight = 50.sp, fontWeight = FontWeight.Bold)
            usage.change?.let {
                Text(if (it <= 0) tr(R.string.less_than_yesterday, -it) else tr(R.string.more_than_yesterday, it), fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold, color = changeColor(it))
            }
        }
        if (usage.change != null) CompareBars(usage.yesterdayMs, usage.day.total, Stats.duration(usage.yesterdayMs), total, changeColor(usage.change),
            tr(R.string.yesterday_label), tr(R.string.today), labelWidth = 98.dp)
        usage.day.apps.entries.filter { it.value.ms >= 60_000 }.sortedByDescending { it.value.ms }.take(3).forEach { (pkg, d) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppIcon(pkg, 24.dp)
                Text(app.catalog.label(pkg), fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Text(Stats.duration(d.ms), fontSize = 14.sp, color = C.Text2)
            }
        }
    }
}

@Composable
private fun LimitProgress(l: AppLimit, day: DaySummary, onClick: () -> Unit) {
    val used = day.apps[l.pkg]
    val min = ((used?.ms ?: 0L) / 60_000).toInt()
    val opens = used?.opens ?: 0
    // If both limits are set, the one closer to running out is shown.
    val time = if (l.minutes > 0) min.toFloat() / l.minutes else -1f
    val count = if (l.opens > 0) opens.toFloat() / l.opens else -1f
    val f = maxOf(time, count)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppIcon(l.pkg, 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Text(OdakApp.instance.catalog.label(l.pkg), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
                Text(if (time >= count) tr(R.string.min_3, min, l.minutes) else tr(R.string.opens_2, opens, l.opens), fontSize = 13.sp,
                    color = if (f >= 0.8f) C.Amber else C.Muted)
            }
            ProgressLine(f, if (f >= 0.8f) C.Amber else C.Mint)
        }
    }
}

@Composable
internal fun DurationChip(modifier: Modifier, label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) C.MintDark else C.Surface2).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (selected) C.Mint else C.Text)
    }
}

/** Last in a row of lengths: a plus, or the length picked with it. */
@Composable
internal fun CustomChip(modifier: Modifier, minutes: Int?, onClick: () -> Unit) {
    if (minutes != null) return DurationChip(modifier, Stats.duration(minutes * 60_000L), true, onClick)
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(C.Surface2).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Outlined.Add, contentDescription = tr(R.string.custom_time), tint = C.Text, modifier = Modifier.size(20.dp)) }
}

internal fun dayAndClock(t: Long): String {
    val z = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault())
    val c = "%02d:%02d".format(z.hour, z.minute)
    return when (ChronoUnit.DAYS.between(LocalDate.now(), z.toLocalDate())) {
        0L -> c
        1L -> tr(R.string.tomorrow, c)
        else -> "${Stats.DAY_SHORT[z.dayOfWeek.value - 1]} $c"
    }
}
