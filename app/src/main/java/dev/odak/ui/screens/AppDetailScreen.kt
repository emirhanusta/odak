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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.AppReport
import dev.odak.core.AppStats
import dev.odak.core.InsightKind
import dev.odak.core.Period
import dev.odak.core.Stats
import dev.odak.data.OdakState
import dev.odak.ui.AppIcon
import dev.odak.ui.ChangeText
import dev.odak.ui.OdakCard
import dev.odak.ui.roundCount
import dev.odak.ui.OdakSwitch
import dev.odak.ui.SectionTitle
import dev.odak.ui.Segmented
import dev.odak.ui.lockedToast
import dev.odak.ui.rememberResumeTick
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AppDetailScreen(pkg: String, state: OdakState, initialPeriod: Period, onBack: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val resume = rememberResumeTick()
    var period by rememberSaveable { mutableStateOf(initialPeriod) }
    var showLimit by rememberSaveable { mutableStateOf(false) }
    val report by produceState<AppReport?>(null, pkg, period, resume) {
        value = withContext(Dispatchers.IO) {
            AppStats.build(pkg, period, app.store.current, { a, b -> app.summaries.days(a, b) }, app.catalog)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Geri", tint = C.Text)
            }
            AppIcon(pkg, 44.dp)
            Column(Modifier.weight(1f)) {
                Text(report?.label ?: app.catalog.label(pkg), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(report?.category ?: "", fontSize = 13.sp, color = C.Muted)
            }
        }
        Segmented(Period.entries.map { it.label }, period.ordinal) { period = Period.entries[it] }

        val r = report
        if (r == null) {
            Text("Hesaplanıyor…", color = C.Muted)
            return@Column
        }

        // Toplam ve çubuklar
        OdakCard {
            Text(if (r.period == Period.DAY) "Bugün" else "Günlük ortalama", fontSize = 13.sp, color = C.Muted)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(Stats.duration(if (r.period == Period.DAY) r.totalMs else r.avgPerDayMs).ifEmpty { "0 dk" },
                    fontSize = 32.sp, fontWeight = FontWeight.Bold)
                r.change?.let {
                    Text((if (it <= 0) "↓ %${-it} " else "↑ %$it ") + r.changeLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        color = if (it <= 0) C.Mint else C.Amber, modifier = Modifier.padding(bottom = 6.dp))
                }
            }
            if (r.period != Period.DAY) Text("Dönem toplamı ${Stats.duration(r.totalMs).ifEmpty { "0 dk" }} · ${r.daysUsed}/${r.dayCount} gün kullanıldı",
                fontSize = 12.sp, color = C.Muted)
            Text(r.barsLabel, fontSize = 12.sp, color = C.Muted)
            Bars(r)
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Tile(Modifier.weight(1f), if (r.period == Period.DAY) r.opens.toString() else roundCount(r.opensPerDay),
                if (r.period == Period.DAY) "açılış" else "açılış / gün")
            Tile(Modifier.weight(1f), "%${r.sharePct}", "ekran süresindeki payı")
            Tile(Modifier.weight(1f), r.attempts.toString(), "engellenen deneme", if (r.attempts > 0) C.Amber else C.Text)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val s = r.avgSessionMs / 1000
            Tile(Modifier.weight(1f), if (s >= 60) "${s / 60} dk ${s % 60} sn" else "$s sn", "ortalama oturum")
            Tile(Modifier.weight(1f), Stats.duration(r.longestMs).ifEmpty { "–" },
                "en uzun oturum" + (r.longestDate?.let { if (r.period == Period.DAY) "" else ", ${it.dayOfMonth}.${it.monthValue}" } ?: ""))
            Tile(Modifier.weight(1f), r.avgFirstOpenMin?.let { Stats.clock(it) } ?: "–", "ilk açılış (ort.)")
        }

        SectionTitle("Saatlere göre")
        OdakCard {
            if (!r.hasHourly) {
                Text("Saatlik dağılım bu dönem için henüz yok. Yeni günler kaydedildikçe dolacak.", fontSize = 13.sp, color = C.Muted)
            } else {
                Text("En yoğun %02d:00 – %02d:00 · ".format(r.peakHour, (r.peakHour + 1) % 24) +
                    (if (r.period == Period.DAY) "" else "ortalama ") + Stats.duration(r.hourly[r.peakHour]),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                val max = r.hourly.max().coerceAtLeast(1)
                Row(Modifier.fillMaxWidth().height(100.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
                    r.hourly.forEachIndexed { h, v ->
                        Box(Modifier.weight(1f).height((96 * v.toFloat() / max).coerceAtLeast(2f).dp)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(if (h == r.peakHour && v > 0) C.Amber else if (v > 0) Color(0xFF3FA37D) else C.Border))
                    }
                }
                Row { listOf("00", "06", "12", "18", "23").forEachIndexed { i, l ->
                    Text(l, fontSize = 11.sp, color = C.Muted, modifier = Modifier.weight(1f), textAlign = if (i == 4) TextAlign.End else TextAlign.Start)
                } }
                r.parts.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { p ->
                            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(C.Surface2).padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(p.label, fontSize = 11.sp, color = C.Muted)
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(Stats.duration(p.ms).ifEmpty { "0 dk" }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    ChangeText(p.change)
                                }
                            }
                        }
                    }
                }
            }
        }

        SectionTitle("Haftanın günleri") { Text("son 4 hafta", fontSize = 12.sp, color = C.Muted) }
        OdakCard(padding = 16.dp) {
            val max = r.weekdays.max().coerceAtLeast(1)
            val top = r.weekdays.indices.maxByOrNull { r.weekdays[it] }
            r.weekdays.forEachIndexed { i, v ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(Stats.DAY_SHORT[i], fontSize = 12.sp, color = C.Muted, modifier = Modifier.width(24.dp))
                    Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(C.Surface2)) {
                        if (v > 0) Box(Modifier.fillMaxWidth(v.toFloat() / max).fillMaxHeight().clip(RoundedCornerShape(5.dp))
                            .background(if (i == top) C.Amber else C.Mint))
                    }
                    Text(Stats.duration(v).ifEmpty { "–" }, fontSize = 12.sp, color = C.Text2, modifier = Modifier.width(64.dp), textAlign = TextAlign.End)
                }
            }
        }

        if (r.insights.isNotEmpty()) {
            SectionTitle("Analizler")
            r.insights.forEach { ins ->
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

        SectionTitle("Kurallar")
        OdakCard(padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Engel listesinde", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("Odak oturumu ve programlarda engellenir.", fontSize = 12.sp, color = C.Muted)
                }
                OdakSwitch(pkg in state.blockedApps, { on ->
                    if (!app.actions.setBlockedApp(pkg, on)) context.lockedToast("listeden çıkarmak")
                })
            }
            val limit = state.limits[pkg]
            Row(Modifier.fillMaxWidth().clickable { showLimit = true }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Günlük limit", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(limit?.let {
                        listOfNotNull(it.minutes.takeIf { m -> m > 0 }?.let { m -> "$m dk" }, it.opens.takeIf { o -> o > 0 }?.let { o -> "$o açılış" }, it.opensPerHour.takeIf { o -> o > 0 }?.let { o -> "saatte $o açılış" })
                            .joinToString(" · ") + " / gün"
                    } ?: "Yok · eklemek için dokun", fontSize = 12.sp, color = if (limit != null) C.Mint else C.Muted)
                }
                Text("›", fontSize = 20.sp, color = C.Muted)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
    if (showLimit) LimitDialog(pkg, report?.label ?: app.catalog.label(pkg), state) { showLimit = false }
}

@Composable
private fun Bars(r: AppReport) {
    val max = r.bars.maxOfOrNull { it.ms }?.coerceAtLeast(1) ?: 1
    val dense = r.bars.size > 12
    Row(Modifier.fillMaxWidth().height(140.dp), horizontalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 6.dp),
        verticalAlignment = Alignment.Bottom) {
        r.bars.forEach { b ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                if (!dense) {
                    Text(if (b.ms > 0) shortDuration(b.ms) else "–", fontSize = 10.sp, color = C.Muted, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                }
                Box(Modifier.fillMaxWidth().height((112 * b.ms.toFloat() / max).coerceAtLeast(2f).dp)
                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                    .background(if (b.ms == max && b.ms > 0) C.Amber else if (b.ms > 0) C.Mint else C.Border))
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(if (dense) 2.dp else 6.dp)) {
        r.bars.forEach { Text(it.label, fontSize = if (dense) 9.sp else 11.sp, color = C.Muted, modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center, maxLines = 1, softWrap = false) }
    }
}

private fun shortDuration(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60) "%.1f".format(m / 60.0).replace('.', ',') + "s" else "${m}d"
}

@Composable
private fun Tile(modifier: Modifier, value: String, label: String, color: Color = C.Text) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(C.Surface).padding(12.dp)) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        Text(label, fontSize = 12.sp, color = C.Muted, lineHeight = 15.sp)
    }
}

