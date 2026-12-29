package dev.odak.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.R
import dev.odak.core.Breaks
import dev.odak.core.Habit
import dev.odak.core.Permissions
import dev.odak.data.OdakState
import dev.odak.tr
import dev.odak.trn
import dev.odak.ui.AppIcon
import dev.odak.ui.ListCard
import dev.odak.ui.OdakSwitch
import dev.odak.ui.RowDivider
import dev.odak.ui.SectionTitle
import dev.odak.ui.SubHeader
import dev.odak.ui.SwitchRow
import dev.odak.ui.TintedCard
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val WEEK_MS = 7 * 86_400_000L
private const val MAX_SUGGESTIONS = 4
/** Less use than this in a week is not worth a suggestion. */
private const val MIN_WEEK_MS = 60 * 60_000L

/** The habits of the last two weeks, or null while they are being read. */
@Composable
private fun rememberHabits(): Map<String, Habit>? {
    val context = LocalContext.current
    val habits by produceState<Map<String, Habit>?>(null) {
        value = withContext(Dispatchers.IO) { if (Permissions.usageAccess(context)) OdakApp.instance.usage.habits() else emptyMap() }
    }
    return habits
}

/** Apps made for endless use that were used a lot this week; most breaks first. */
private fun suggest(habits: Map<String, Habit>, state: OdakState): List<Habit> {
    val catalog = OdakApp.instance.catalog
    return habits.values.filter { it.weekMs >= MIN_WEEK_MS && catalog.isPastime(it.pkg) && !state.appAlwaysBlocked(it.pkg) }
        .sortedWith(compareByDescending<Habit> { it.weekBreaks }.thenByDescending { it.weekMs }).take(MAX_SUGGESTIONS)
}

/** Smart breaks: what they would have done, and which apps get them. */
@Composable
fun BreaksScreen(state: OdakState, onBack: () -> Unit, onAdd: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val habits = rememberHabits()
    val b = state.breaks
    // Fixed when the page opens, so a row does not move when its switch is tapped.
    val suggested = remember(habits) { habits?.let { suggest(it, state) }.orEmpty() }
    val added = b.apps.keys.filter { p -> suggested.none { it.pkg == p } }.sortedBy { app.catalog.label(it).lowercase() }

    @Composable
    fun row(pkg: String) {
        val usual = habits?.get(pkg)?.usualMin?.takeIf { it > 0 } ?: b.apps[pkg] ?: 0
        val limit = tr(R.string.break_after_min, Breaks.limitMinutes(usual))
        SwitchRow(app.catalog.label(pkg), if (usual > 0) tr(R.string.usually_min, usual) + " · " + limit else limit, pkg in b.apps,
            leading = { AppIcon(pkg) }) { on ->
            if (!app.actions.setBreakApp(pkg, on, usual)) context.lockedToast(tr(R.string.loosening_a_limit))
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SubHeader(tr(R.string.smart_breaks), onBack) {
            OdakSwitch(b.enabled, { if (!app.actions.setBreaksEnabled(it)) context.lockedToast(tr(R.string.loosening_a_limit)) })
        }
        Text(tr(R.string.when_you_stay_in_an_app), fontSize = 14.sp, lineHeight = 20.sp, color = C.Text2)
        if (b.enabled && b.apps.isEmpty()) Text(tr(R.string.choose_at_least_one_app_below), fontSize = 13.sp, color = C.Amber)

        when {
            habits == null -> Text(tr(R.string.calculating), color = C.Muted)
            !Permissions.usageAccess(context) -> Text(tr(R.string.usage_access_is_needed), color = C.Amber)
            else -> WeekCard(state, habits, suggested)
        }
        if (suggested.isNotEmpty()) {
            SectionTitle(tr(R.string.suggested_by_odak), color = C.Mint)
            ListCard { suggested.forEachIndexed { i, h -> if (i > 0) RowDivider(); row(h.pkg) } }
        }
        if (habits != null) {
            SectionTitle(tr(R.string.added_by_you), color = C.Mint)
            ListCard {
                added.forEach { row(it); RowDivider() }
                AddRow(tr(R.string.add_an_app), onAdd)
            }
        }
        Text(tr(R.string.the_first_break_is_10_minutes), fontSize = 12.sp, lineHeight = 17.sp, color = C.Muted)
    }
}

/** The breaks of the last 7 days; until there is one, how many there would have been. */
@Composable
private fun WeekCard(state: OdakState, habits: Map<String, Habit>, suggested: List<Habit>) {
    val b = state.breaks
    val since = System.currentTimeMillis() - WEEK_MS
    val real = b.records.filter { it.startAt > since }.groupingBy { it.pkg }.eachCount()
    val preview = !b.enabled || real.isEmpty()
    val counts = (if (preview) (b.apps.keys.ifEmpty { suggested.map { it.pkg }.toSet() }).associateWith { habits[it]?.weekBreaks ?: 0 } else real)
        .filterValues { it > 0 }.entries.sortedByDescending { it.value }
    TintedCard(C.Mint, strong = true, spacing = 6.dp) {
        Text(tr(if (preview) R.string.if_it_had_been_on_in else R.string.in_the_last_7_days), fontSize = 13.sp, color = C.Text2)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(trn(R.plurals.breaks, counts.sumOf { it.value }), fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, color = C.Mint)
            Text(counts.take(3).joinToString(" · ") { "${OdakApp.instance.catalog.label(it.key)} ${it.value}" }, fontSize = 13.sp, lineHeight = 18.sp,
                color = C.Text2, modifier = Modifier.weight(1f))
        }
    }
}

/** Every app; the switch adds it to smart breaks. */
@Composable
fun BreakAppsScreen(state: OdakState, onBack: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val habits = rememberHabits()
    AppPicker(tr(R.string.smart_breaks), tr(R.string.the_switch_adds_the_app_to), onBack) { a, _ ->
        val usual = habits?.get(a.pkg)?.usualMin ?: 0
        SwitchRow(a.label, if (usual > 0) tr(R.string.usually_min, usual) else null, a.pkg in state.breaks.apps, leading = { AppIcon(a.pkg) }) { on ->
            if (!app.actions.setBreakApp(a.pkg, on, usual)) context.lockedToast(tr(R.string.loosening_a_limit))
        }
    }
}
