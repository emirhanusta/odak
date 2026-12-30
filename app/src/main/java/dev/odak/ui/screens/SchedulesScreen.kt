package dev.odak.ui.screens

import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Bedtime
import dev.odak.ui.TintedCard
import dev.odak.ui.IconTile
import dev.odak.R
import dev.odak.tr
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.Morning
import dev.odak.core.Permissions
import dev.odak.core.Rules
import dev.odak.core.Stats
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import dev.odak.ui.OdakCard
import dev.odak.ui.OdakSwitch
import dev.odak.ui.ListCard
import dev.odak.ui.ListRow
import dev.odak.ui.SecondaryButton
import dev.odak.ui.SectionTitle
import dev.odak.ui.SubHeader
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun SchedulesScreen(state: OdakState, onMorning: () -> Unit = {}, onBack: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Schedule?>(null) }
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    // Reading two weeks of events is slow, so it runs in the background.
    val bedtime by produceState<Int?>(null) {
        value = withContext(Dispatchers.IO) {
            val t = System.currentTimeMillis()
            if (Permissions.usageAccess(context)) Morning.usualBedtime(app.usage.read(t - 14 * 86_400_000L, t).sessions) else null
        }
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SubHeader(tr(R.string.schedules), onBack) {
            IconButton(
                onClick = { editing = Schedule(name = "", startMin = 9 * 60, endMin = 18 * 60, days = 0b0011111) },
                modifier = Modifier.size(44.dp).clip(CircleShape).background(C.Mint),
            ) { Icon(Icons.Outlined.Add, contentDescription = tr(R.string.new_schedule), tint = C.Bg) }
        }
        Text(tr(R.string.the_during_focus_list_is_also), fontSize = 13.sp, color = C.Muted)

        SectionTitle(tr(R.string.by_your_day), color = C.Amber)
        MorningRow(state, now, onMorning)
        bedtime?.let { usual ->
            val start = Morning.bedtimeStart(usual)
            if (!Morning.nightCovered(state, start)) {
                val suggestion = Schedule(name = tr(R.string.before_bed), startMin = start, endMin = Morning.BEDTIME_END, days = 0b1111111)
                BedtimeCard(usual, start, onAccept = { app.actions.saveSchedule(suggestion) }, onEdit = { editing = suggestion })
            }
        }

        SectionTitle(tr(R.string.at_set_times), color = C.Lilac)
        if (state.schedules.isEmpty()) {
            OdakCard {
                Text(tr(R.string.no_schedules_yet), fontWeight = FontWeight.SemiBold)
                Text(tr(R.string.for_example_work_hours_on_weekdays), fontSize = 13.sp, color = C.Muted)
                SecondaryButton(tr(R.string.add_these_two), onClick = {
                    app.actions.saveSchedule(Schedule(name = tr(R.string.work_hours), startMin = 9 * 60, endMin = 18 * 60, days = 0b0011111))
                    app.actions.saveSchedule(Schedule(name = tr(R.string.sleep), startMin = 23 * 60, endMin = 7 * 60, days = 0b1111111))
                })
            }
        }

        state.schedules.forEach { sc ->
            val active = Rules.scheduleActiveUntil(sc, now) != null
            TintedCard(if (active) C.Mint else null, strong = active, onClick = { editing = sc }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    IconTile(if (sc.endMin <= sc.startMin) Icons.Outlined.Bedtime else Icons.Outlined.Schedule, if (active) C.Mint else if (sc.enabled) C.Lilac else C.Muted)
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(sc.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            if (active) dev.odak.ui.Badge(tr(R.string.active))
                        }
                        Text("${Stats.clock(sc.startMin)} – ${Stats.clock(sc.endMin)}",
                            fontSize = 13.sp, color = C.Text2)
                    }
                    OdakSwitch(sc.enabled, { on -> if (!app.actions.setScheduleEnabled(sc.id, on)) context.lockedToast(tr(R.string.turning_off_a_schedule)) })
                }
                DaysRow(sc.days, sc.enabled)
            }
        }

        Spacer(Modifier.height(8.dp))
    }

    editing?.let { sc -> ScheduleEditor(sc, isNew = state.schedules.none { it.id == sc.id }) { editing = null } }
}

@Composable
private fun MorningRow(state: OdakState, now: Long, onClick: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val m = state.morning
    val until = Morning.activeUntil(state, now)
    ListCard {
        ListRow(
            tr(R.string.morning_focus),
            if (until != null) tr(R.string.running_until, dayAndClock(until)) else tr(R.string.min_after_you_wake_up, m.minutes),
            textColor = if (until != null) C.Amber else C.Muted,
            leading = { IconTile(Icons.Outlined.WbTwilight, if (m.enabled) C.Amber else C.Muted) },
            onClick = onClick,
            trailing = { OdakSwitch(m.enabled, { on ->
                if (!app.actions.updateMorning { it.copy(enabled = on) }) context.lockedToast(tr(R.string.turning_off_a_schedule))
                // With an empty list it would block nothing; the page shows what to add.
                else if (on && state.focusListEmpty) onClick()
            }) },
        )
    }
}

/** Odak cannot see that the user is about to sleep, so it suggests a fixed time learned from the last nights. */
@Composable
private fun BedtimeCard(usual: Int, start: Int, onAccept: () -> Unit, onEdit: () -> Unit) {
    TintedCard(C.Lilac) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(Icons.Outlined.Bedtime, C.Lilac)
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.before_bed), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(tr(R.string.you_usually_put_the_phone_down, Stats.clock(usual / 10 * 10)), fontSize = 13.sp, lineHeight = 18.sp, color = C.Text2)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DurationChip(Modifier.weight(1f), tr(R.string.start_at, Stats.clock(start)), true, onAccept)
            DurationChip(Modifier.weight(1f), tr(R.string.choose_a_time), false, onEdit)
        }
    }
}

@Composable
internal fun DaysRow(days: Int, enabled: Boolean, onToggle: ((Int) -> Unit)? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Stats.DAY_SHORT.forEachIndexed { i, label ->
            val on = days and (1 shl i) != 0
            Box(
                Modifier.weight(1f).height(if (onToggle != null) 40.dp else 28.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (on) (if (enabled) C.MintDark else C.Border) else C.Surface2)
                    .let { if (onToggle != null) it.clickable { onToggle(i) } else it },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = if (on) (if (enabled) C.Mint else C.Text2) else C.Muted)
            }
        }
    }
}

@Composable
private fun ScheduleEditor(initial: Schedule, isNew: Boolean, onDismiss: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var start by remember { mutableIntStateOf(initial.startMin) }
    var end by remember { mutableIntStateOf(initial.endMin) }
    var days by remember { mutableIntStateOf(initial.days) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true = start

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text(if (isNew) tr(R.string.new_schedule) else tr(R.string.edit_schedule)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(tr(R.string.name)) }, placeholder = { Text(tr(R.string.e_g_work_hours)) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border, focusedLabelColor = C.Mint))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TimeBox(tr(R.string.start), start, Modifier.weight(1f)) { picking = true }
                    TimeBox(tr(R.string.end), end, Modifier.weight(1f)) { picking = false }
                }
                if (end <= start) Text(tr(R.string.the_end_is_before_the_start), fontSize = 12.sp, color = C.Muted)
                DaysRow(days, true) { i -> days = days xor (1 shl i) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && days != 0 && start != end, onClick = {
                val ok = app.actions.saveSchedule(initial.copy(name = name.trim(), startMin = start, endMin = end, days = days))
                if (ok) onDismiss() else context.lockedToast(tr(R.string.changing_a_schedule))
            }) { Text(tr(R.string.save), color = C.Mint) }
        },
        dismissButton = {
            if (!isNew) TextButton(onClick = {
                if (app.actions.deleteSchedule(initial.id)) onDismiss() else context.lockedToast(tr(R.string.deleting_a_schedule))
            }) { Text(tr(R.string.delete), color = C.Amber) }
            else TextButton(onClick = onDismiss) { Text(tr(R.string.cancel), color = C.Muted) }
        },
    )

    picking?.let { isStart ->
        TimeDialog(if (isStart) start else end, onDismiss = { picking = null }) { m ->
            if (isStart) start = m else end = m
            picking = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(minute: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val tp = rememberTimePickerState(minute / 60, minute % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        text = {
            TimePicker(tp, colors = TimePickerDefaults.colors(
                clockDialColor = C.Surface2, selectorColor = C.Mint, timeSelectorSelectedContainerColor = C.MintDark,
                timeSelectorSelectedContentColor = C.Mint, timeSelectorUnselectedContainerColor = C.Surface2))
        },
        confirmButton = { TextButton(onClick = { onPick(tp.hour * 60 + tp.minute) }) { Text(tr(R.string.ok), color = C.Mint) } },
    )
}

@Composable
internal fun TimeBox(label: String, min: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(C.Surface2).clickable(onClick = onClick).padding(12.dp),
    ) {
        Text(label, fontSize = 12.sp, color = C.Muted)
        Text(Stats.clock(min), fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}
