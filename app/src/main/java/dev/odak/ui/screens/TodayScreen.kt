package dev.odak.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import dev.odak.core.Permissions
import dev.odak.core.Rules
import dev.odak.core.Stats
import dev.odak.data.OdakState
import dev.odak.ui.Badge
import dev.odak.ui.OdakCard
import dev.odak.ui.OdakSwitch
import dev.odak.ui.Pill
import dev.odak.ui.PrimaryButton
import dev.odak.ui.SectionTitle
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class TodayUsage(val total: Long, val change: Int?, val top: List<Pair<String, Long>>)

@Composable
fun TodayScreen(
    state: OdakState,
    needsSetup: Boolean,
    onFocus: () -> Unit,
    onStrict: () -> Unit,
    onSetup: () -> Unit,
    onStats: () -> Unit,
    onSchedules: () -> Unit,
) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var minutes by remember { mutableIntStateOf(45) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(1000); value = System.currentTimeMillis() }
    }
    val usage by produceState<TodayUsage?>(null, now / 60_000) {
        value = withContext(Dispatchers.IO) {
            if (!Permissions.usageAccess(context)) return@withContext null
            val today = LocalDate.now()
            val days = app.summaries.days(today.minusDays(1), today)
            val t = days.lastOrNull() ?: return@withContext null
            val y = days.firstOrNull { it.date != today }
            val h = LocalTime.now().hour
            val yUntilNow = y?.hourly?.take(h + 1)?.sum() ?: 0L
            val change = if (yUntilNow > 0) (((t.total - yUntilNow).toDouble() / yUntilNow) * 100).toInt() else null
            TodayUsage(t.total, change, t.apps.entries.sortedByDescending { it.value.ms }.take(3).map { it.key to it.value.ms })
        }
    }
    val focusActive = Rules.focusActive(state, now)
    val strictLocked = Rules.strictLocked(state, now)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("tr"))),
                    fontSize = 13.sp, color = C.Muted)
                Text("Bugün", style = MaterialTheme.typography.headlineMedium)
            }
            IconButton(onClick = onStrict, modifier = Modifier.size(44.dp).clip(CircleShape).background(C.Surface)) {
                Icon(Icons.Outlined.Lock, contentDescription = "Sıkı mod", tint = if (state.strict.enabled) C.Mint else C.Text)
            }
        }

        if (needsSetup) {
            OdakCard(color = C.AmberDark, onClick = onSetup, padding = 14.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = C.Amber)
                    Text("Engelleme için gereken izinler eksik. Tamamlamak için dokun.", fontSize = 14.sp, color = C.Text)
                }
            }
        }

        if (focusActive) {
            val f = state.focus!!
            val left = (f.endAt - now).coerceAtLeast(0)
            OdakCard(onClick = onFocus, color = C.MintDark) {
                Text("Odak oturumu sürüyor", fontSize = 13.sp, color = C.Mint)
                Text("%02d:%02d kaldı".format(left / 60_000, (left / 1000) % 60), fontSize = 32.sp, fontWeight = FontWeight.Bold)
                Text("${state.blockedApps.size} uygulama · ${state.blockedSites.size} site engelli · ayrıntılar için dokun",
                    fontSize = 12.sp, color = C.Text2)
            }
        } else {
            OdakCard {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Odak oturumu", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Text("${state.blockedApps.size} uygulama · ${state.blockedSites.size} site", fontSize = 12.sp, color = C.Muted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(25, 45, 60, 90).forEach { m ->
                        Box(Modifier.weight(1f)) { DurationChip("$m dk", minutes == m) { minutes = m } }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).clickable(onClick = onStrict)) {
                        Text("Sıkı mod", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Süre dolmadan kapatılamaz · Ayarla ›", fontSize = 12.sp, color = C.Mint)
                    }
                    OdakSwitch(state.strict.enabled, { on ->
                        if (!app.actions.setStrictEnabled(on)) context.lockedToast("sıkı modu kapatmak")
                    })
                }
                PrimaryButton("$minutes dakika odaklan", onClick = {
                    app.actions.startFocus(minutes)
                    onFocus()
                })
                if (state.blockedApps.isEmpty() && state.blockedSites.isEmpty()) {
                    Text("Henüz engelli uygulama veya site yok. Önce Engeller sekmesinden seç.", fontSize = 12.sp, color = C.Amber)
                }
            }
        }

        OdakCard(onClick = onStats) {
            Row {
                Text("Bugünkü ekran süresi", fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
                Text("Özete git ›", fontSize = 12.sp, color = C.Mint)
            }
            val u = usage
            if (u == null) {
                Text(if (Permissions.usageAccess(context)) "Hesaplanıyor…" else "Kullanım erişimi izni gerekli",
                    fontSize = 14.sp, color = C.Muted)
            } else {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(Stats.duration(u.total).ifEmpty { "0 dk" }, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    u.change?.let {
                        Text(if (it <= 0) "dünden %${-it} az" else "dünden %$it fazla", fontSize = 13.sp,
                            color = if (it <= 0) C.Mint else C.Amber, modifier = Modifier.padding(bottom = 6.dp))
                    }
                }
                if (u.total > 0) {
                    Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        u.top.forEachIndexed { i, (_, ms) ->
                            Box(Modifier.weight(ms.toFloat().coerceAtLeast(1f)).fillMaxHeight().background(C.Palette[i]))
                        }
                        val rest = u.total - u.top.sumOf { it.second }
                        if (rest > 0) Box(Modifier.weight(rest.toFloat()).fillMaxHeight().background(C.Border))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        u.top.forEachIndexed { i, (pkg, ms) ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(C.Palette[i]))
                                Text("${app.catalog.label(pkg).take(12)} ${Stats.duration(ms)}", fontSize = 12.sp, color = C.Muted, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        SectionTitle("Kurallar") {
            Text("Tümü", fontSize = 13.sp, color = C.Mint, modifier = Modifier.clickable(onClick = onSchedules))
        }
        val active = Rules.activeSchedules(state, now)
        val upcoming = state.schedules.filter { it.enabled && active.none { a -> a.first.id == it.id } }
            .mapNotNull { sc -> Rules.scheduleNextStart(sc, now)?.let { sc to it } }
            .sortedBy { it.second }.take(3)
        if (active.isEmpty() && upcoming.isEmpty()) {
            Text("Henüz program yok. Programlar sekmesinden iş, uyku gibi saatler ekleyebilirsin.", fontSize = 13.sp, color = C.Muted)
        }
        active.forEach { (sc, until) ->
            RuleRow(sc.name, "${clockOf(until)}'e kadar · ${state.blockedApps.size} uygulama", true)
        }
        upcoming.forEach { (sc, start) ->
            RuleRow(sc.name, "${Stats.clock(sc.startMin)} – ${Stats.clock(sc.endMin)}", false, startLabel = dayAndClock(start))
        }
        if (strictLocked) Text("Sıkı mod şu an kilitleri uyguluyor.", fontSize = 12.sp, color = C.Muted)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun DurationChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selected) C.MintDark else C.Surface2)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = if (selected) C.Mint else C.Text)
    }
}

@Composable
private fun RuleRow(name: String, meta: String, active: Boolean, startLabel: String? = null) {
    OdakCard(padding = 14.dp, radius = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val night = name.contains("uyku", true) || name.contains("gece", true)
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (night) C.LilacDark else C.MintDark),
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (night) Icons.Outlined.NightsStay else Icons.Outlined.WorkOutline, null,
                    tint = if (night) C.Lilac else C.Mint, modifier = Modifier.size(20.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(name, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(meta, fontSize = 12.sp, color = C.Muted)
            }
            if (active) Badge("AKTİF") else startLabel?.let { Text(it, fontSize = 12.sp, color = C.Muted) }
        }
    }
}

private fun clockOf(t: Long): String =
    java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }

private fun dayAndClock(t: Long): String {
    val z = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault())
    val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), z.toLocalDate())
    val c = "%02d:%02d".format(z.hour, z.minute)
    return when (days) { 0L -> c; 1L -> "yarın $c"; else -> "${Stats.DAY_SHORT[z.dayOfWeek.value - 1]} $c" }
}
