package dev.odak.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import dev.odak.core.AppInfo
import dev.odak.core.Permissions
import dev.odak.core.Rules
import dev.odak.core.Stats
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import dev.odak.ui.AppIcon
import dev.odak.ui.OdakCard
import dev.odak.ui.OdakSwitch
import dev.odak.ui.ProgressLine
import dev.odak.ui.SecondaryButton
import dev.odak.ui.SectionTitle
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun SchedulesScreen(state: OdakState) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Schedule?>(null) }
    var pickLimitApp by remember { mutableStateOf(false) }
    var limitFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(30_000); value = System.currentTimeMillis() } }
    val usage by produceState<Pair<Map<String, Long>, Map<String, Int>>>(emptyMap<String, Long>() to emptyMap(), now) {
        value = withContext(Dispatchers.IO) {
            if (!Permissions.usageAccess(context)) emptyMap<String, Long>() to emptyMap()
            else app.summaries.days(LocalDate.now(), LocalDate.now()).firstOrNull()?.let { d ->
                d.apps.mapValues { it.value.ms } to d.apps.mapValues { it.value.opens }
            } ?: (emptyMap<String, Long>() to emptyMap())
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Programlar", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(
                onClick = { editing = Schedule(name = "", startMin = 9 * 60, endMin = 18 * 60, days = 0b0011111) },
                modifier = Modifier.size(44.dp).clip(CircleShape).background(C.Mint),
            ) { Icon(Icons.Outlined.Add, contentDescription = "Yeni program", tint = C.Bg) }
        }
        Text("Program açıkken Engeller listesindeki tüm uygulamalar ve siteler engellenir.", fontSize = 12.sp, color = C.Muted)

        if (state.schedules.isEmpty()) {
            OdakCard {
                Text("Henüz program yok", fontWeight = FontWeight.SemiBold)
                Text("Örnek: hafta içi 09:00–18:00 \"İş saatleri\" ya da her gün 23:00–07:00 \"Uyku\".", fontSize = 13.sp, color = C.Muted)
                SecondaryButton("Hazır programları ekle", onClick = {
                    app.actions.saveSchedule(Schedule(name = "İş saatleri", startMin = 9 * 60, endMin = 18 * 60, days = 0b0011111))
                    app.actions.saveSchedule(Schedule(name = "Uyku", startMin = 23 * 60, endMin = 7 * 60, days = 0b1111111))
                })
            }
        }

        state.schedules.forEach { sc ->
            val active = Rules.scheduleActiveUntil(sc, now) != null
            OdakCard(padding = 16.dp, radius = 18.dp, onClick = { editing = sc }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(sc.name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            if (active) dev.odak.ui.Badge("AKTİF")
                        }
                        Text("${Stats.clock(sc.startMin)} – ${Stats.clock(sc.endMin)} · ${state.blockedApps.size} uygulama, ${state.blockedSites.size} site",
                            fontSize = 13.sp, color = C.Muted)
                    }
                    OdakSwitch(sc.enabled, { on -> if (!app.actions.setScheduleEnabled(sc.id, on)) context.lockedToast("programı kapatmak") })
                }
                DaysRow(sc.days, sc.enabled)
            }
        }

        SectionTitle("Günlük limitler") {
            Text("+ Ekle", fontSize = 13.sp, color = C.Mint, modifier = Modifier.clickable { pickLimitApp = true })
        }
        Text("Her gün 00:00'da sıfırlanır. Limit dolunca uygulama gün sonuna kadar engellenir.", fontSize = 12.sp, color = C.Muted)
        if (state.limits.isNotEmpty()) {
            OdakCard(padding = 16.dp, radius = 18.dp) {
                state.limits.values.forEachIndexed { i, l ->
                    if (i > 0) HorizontalDivider(color = C.Line)
                    val label = app.catalog.label(l.pkg)
                    Column(Modifier.fillMaxWidth().clickable { limitFor = l.pkg to label }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (l.minutes > 0) {
                            val used = (usage.first[l.pkg] ?: 0L) / 60_000
                            val f = used.toFloat() / l.minutes
                            Row {
                                Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Text("$used / ${l.minutes} dk", fontSize = 14.sp, color = if (f >= 0.8f) C.Amber else C.Muted)
                            }
                            ProgressLine(f, if (f >= 0.8f) C.Amber else C.Mint)
                        }
                        if (l.opens > 0) {
                            val used = usage.second[l.pkg] ?: 0
                            val f = used.toFloat() / l.opens
                            Row {
                                Text(if (l.minutes > 0) "$label · açılış" else "$label · açılış limiti", fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Text("$used / ${l.opens} açılış", fontSize = 14.sp, color = if (f >= 0.8f) C.Amber else C.Muted)
                            }
                            ProgressLine(f, if (f >= 0.8f) C.Amber else C.Mint)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    editing?.let { sc -> ScheduleEditor(sc, isNew = state.schedules.none { it.id == sc.id }) { editing = null } }
    if (pickLimitApp) AppPicker(onDismiss = { pickLimitApp = false }) { a -> pickLimitApp = false; limitFor = a.pkg to a.label }
    limitFor?.let { (pkg, label) -> LimitDialog(pkg, label, state) { limitFor = null } }
}

@Composable
private fun DaysRow(days: Int, enabled: Boolean, onToggle: ((Int) -> Unit)? = null) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleEditor(initial: Schedule, isNew: Boolean, onDismiss: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var start by remember { mutableIntStateOf(initial.startMin) }
    var end by remember { mutableIntStateOf(initial.endMin) }
    var days by remember { mutableIntStateOf(initial.days) }
    var picking by remember { mutableStateOf<Boolean?>(null) } // true = başlangıç

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text(if (isNew) "Yeni program" else "Programı düzenle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Ad") }, placeholder = { Text("ör. İş saatleri") },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border, focusedLabelColor = C.Mint))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TimeBox("Başlangıç", start, Modifier.weight(1f)) { picking = true }
                    TimeBox("Bitiş", end, Modifier.weight(1f)) { picking = false }
                }
                if (end <= start) Text("Bitiş başlangıçtan önce: program gece yarısını geçer.", fontSize = 12.sp, color = C.Muted)
                DaysRow(days, true) { i -> days = days xor (1 shl i) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && days != 0 && start != end, onClick = {
                val ok = app.actions.saveSchedule(initial.copy(name = name.trim(), startMin = start, endMin = end, days = days))
                if (ok) onDismiss() else context.lockedToast("programı değiştirmek")
            }) { Text("Kaydet", color = C.Mint) }
        },
        dismissButton = {
            if (!isNew) TextButton(onClick = {
                if (app.actions.deleteSchedule(initial.id)) onDismiss() else context.lockedToast("programı silmek")
            }) { Text("Sil", color = C.Amber) }
            else TextButton(onClick = onDismiss) { Text("Vazgeç", color = C.Muted) }
        },
    )

    picking?.let { isStart ->
        val v = if (isStart) start else end
        val tp = rememberTimePickerState(v / 60, v % 60, is24Hour = true)
        AlertDialog(
            onDismissRequest = { picking = null },
            containerColor = C.Surface,
            text = {
                TimePicker(tp, colors = TimePickerDefaults.colors(
                    clockDialColor = C.Surface2, selectorColor = C.Mint, timeSelectorSelectedContainerColor = C.MintDark,
                    timeSelectorSelectedContentColor = C.Mint, timeSelectorUnselectedContainerColor = C.Surface2))
            },
            confirmButton = {
                TextButton(onClick = {
                    val m = tp.hour * 60 + tp.minute
                    if (isStart) start = m else end = m
                    picking = null
                }) { Text("Tamam", color = C.Mint) }
            },
        )
    }
}

@Composable
private fun TimeBox(label: String, min: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(C.Surface2).clickable(onClick = onClick).padding(12.dp),
    ) {
        Text(label, fontSize = 12.sp, color = C.Muted)
        Text(Stats.clock(min), fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun AppPicker(onDismiss: () -> Unit, onPick: (AppInfo) -> Unit) {
    val app = OdakApp.instance
    var q by remember { mutableStateOf("") }
    val apps by produceState<List<AppInfo>>(emptyList()) { value = withContext(Dispatchers.IO) { app.catalog.launcherApps() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text("Uygulama seç") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SearchField(q, "Ara") { q = it }
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    items(apps.filter { q.isBlank() || it.label.contains(q, true) }, key = { it.pkg }) { a ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(a) }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AppIcon(a.pkg, 32.dp)
                            Text(a.label, fontSize = 15.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat", color = C.Muted) } },
    )
}
