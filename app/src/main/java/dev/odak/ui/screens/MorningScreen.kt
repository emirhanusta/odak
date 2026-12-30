package dev.odak.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.R
import dev.odak.core.Stats
import dev.odak.data.MorningFocus
import dev.odak.data.OdakState
import dev.odak.tr
import dev.odak.trn
import dev.odak.ui.IconTile
import dev.odak.ui.ListCard
import dev.odak.ui.ListRow
import dev.odak.ui.OdakSwitch
import dev.odak.ui.SectionTitle
import dev.odak.ui.SubHeader
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import dev.odak.ui.toast

private val PRESETS = listOf(10, 15, 30)
private const val MAX_MINUTES = 120

/** What the "During focus" list holds, e.g. "6 apps · 2 sites"; empty if there is nothing on it. */
private fun focusListText(s: OdakState): String = listOfNotNull(
    s.focusApps.size.takeIf { it > 0 }?.let { trn(R.plurals.apps_3, it) },
    s.focusSites.size.takeIf { it > 0 }?.let { trn(R.plurals.sites, it) },
    s.focusShorts.size.takeIf { it > 0 }?.let { trn(R.plurals.feeds, it) },
).joinToString(" · ")

/** Settings of the focus that starts by itself after waking up. */
@Composable
fun MorningScreen(state: OdakState, onBack: () -> Unit, onApps: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val m = state.morning
    var custom by rememberSaveable { mutableStateOf(false) }
    var pickingStart by rememberSaveable { mutableStateOf<Boolean?>(null) }

    fun change(transform: (MorningFocus) -> MorningFocus) {
        if (!app.actions.updateMorning(transform)) context.lockedToast(tr(R.string.changing_a_schedule))
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SubHeader(tr(R.string.morning_focus), onBack) { OdakSwitch(m.enabled, { on -> change { it.copy(enabled = on) } }) }
        Text(tr(R.string.starts_the_first_time_you_unlock), fontSize = 14.sp, lineHeight = 20.sp, color = C.Text2)

        SectionTitle(tr(R.string.how_long), color = C.Amber)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PRESETS.forEach { n -> DurationChip(Modifier.weight(1f), tr(R.string.min, n), m.minutes == n) { change { it.copy(minutes = n) } } }
            val other = m.minutes !in PRESETS
            DurationChip(Modifier.weight(1f), if (other) tr(R.string.min, m.minutes) else tr(R.string.custom), other) { custom = true }
        }

        SectionTitle(tr(R.string.between_which_hours), color = C.Amber)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TimeBox(tr(R.string.start), m.fromMin, Modifier.weight(1f)) { pickingStart = true }
            TimeBox(tr(R.string.end), m.toMin, Modifier.weight(1f)) { pickingStart = false }
        }

        SectionTitle(tr(R.string.on_which_days), color = C.Amber)
        DaysRow(m.days, true) { i -> if (m.days xor (1 shl i) != 0) change { it.copy(days = it.days xor (1 shl i)) } }

        SectionTitle(tr(R.string.what_is_blocked), color = C.Amber)
        ListCard {
            ListRow(tr(R.string.your_during_focus_list), focusListText(state).ifEmpty { tr(R.string.the_list_is_empty_nothing_will) },
                textColor = if (state.focusListEmpty) C.Amber else C.Muted,
                leading = { IconTile(Icons.Outlined.Apps, if (state.focusListEmpty) C.Amber else C.Mint, 40.dp) }, onClick = onApps)
        }
        Text(tr(R.string.everything_else_stays_open), fontSize = 13.sp, lineHeight = 18.sp, color = C.Muted)
        Spacer(Modifier.height(8.dp))
    }

    if (custom) DurationSheet(m.minutes, false, onDismiss = { custom = false }, action = tr(R.string.save), max = MAX_MINUTES) { n ->
        custom = false
        change { it.copy(minutes = n) }
    }
    pickingStart?.let { isStart ->
        TimeDialog(if (isStart) m.fromMin else m.toMin, onDismiss = { pickingStart = null }) { v ->
            pickingStart = null
            val from = if (isStart) v else m.fromMin
            val to = if (isStart) m.toMin else v
            if (from < to) change { it.copy(fromMin = from, toMin = to) } else context.toast(tr(R.string.the_end_must_be_after_the))
        }
    }
}
