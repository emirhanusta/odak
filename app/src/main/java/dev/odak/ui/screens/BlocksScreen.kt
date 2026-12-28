package dev.odak.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.Rules
import dev.odak.core.ShortForm
import dev.odak.data.OdakState
import dev.odak.ui.AppIcon
import dev.odak.ui.ListCard
import dev.odak.ui.ListRow
import dev.odak.ui.OdakCard
import dev.odak.ui.PrimaryButton
import dev.odak.ui.RowDivider
import dev.odak.ui.SectionTitle
import dev.odak.ui.Segmented
import dev.odak.ui.SwitchRow
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.delay
import dev.odak.ui.toast

/** Bütün engeller tek sayfada: ne zaman, hangi uygulamalar, hangi siteler, hangi akışlar. */
@Composable
fun BlocksScreen(state: OdakState, requestVpn: () -> Unit, onApps: () -> Unit, onSchedules: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Engeller", style = MaterialTheme.typography.headlineMedium)
        WhenSection(state, onSchedules)
        AppsSection(state, onApps)
        SitesSection(state, requestVpn)
        FeedsSection(state)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun WhenSection(state: OdakState, onSchedules: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val selected = when { state.alwaysOn -> 0; state.scheduledOnly -> 1; else -> -1 }
    Segmented(listOf("Her zaman", "Belirli saatlerde"), selected) { i ->
        if (!app.actions.setAlwaysOn(i == 0)) context.lockedToast("engelleri gevşetmek")
    }
    Text(
        when (selected) {
            0 -> "Engellediklerin günün her saati kapalı."
            1 -> "Engellediklerin yalnızca programlarda ve odak oturumunda kapalı."
            else -> {
                fun whenOf(always: Boolean) = if (always) "her zaman" else "yalnızca programlarda ve odakta"
                "Uygulamalar ${whenOf(state.appsAlways)}, siteler ${whenOf(state.sitesAlways)}, akışlar ${whenOf(state.shortsAlways)} kapalı. " +
                    "Yukarıdan birini seçince hepsine uygulanır."
            }
        },
        fontSize = 13.sp, color = if (selected == -1) C.Amber else C.Muted, lineHeight = 18.sp,
    )
    val on = state.schedules.filter { it.enabled }
    val names = on.joinToString(", ") { it.name }
    // Engeller hep açıkken programların tek etkisi sıkı mod kilitleridir.
    if (selected != 0 || (state.strict.enabled && on.isNotEmpty())) ListCard {
        ListRow(
            "Programlar",
            when {
                on.isEmpty() -> "Açık program yok, eklemek için dokun"
                selected == 0 -> "Sıkı mod bu saatlerde kilitler: $names"
                else -> names
            },
            textColor = if (on.isEmpty()) C.Amber else C.Muted,
            onClick = onSchedules,
        )
    }
}

/** Listedeki bir uygulamanın gerçek durumu: engel şu an çalışmıyorsa "engelli" demez. */
internal fun blockedLabel(state: OdakState, now: Long): String {
    if (state.appsAlways) return "Her zaman engelli"
    val until = Rules.blockEndsAt(state, now) ?: return "Şu an açık, odakta ve programlarda kapanır"
    return "Şu an engelli, ${dayAndClock(until)} saatine kadar"
}

@Composable
private fun AppsSection(state: OdakState, onApps: () -> Unit) {
    val app = OdakApp.instance
    var ruleFor by rememberSaveable { mutableStateOf<String?>(null) }
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(15_000); value = System.currentTimeMillis() } }
    val closed = state.appsAlways || Rules.blockingActive(state, now)
    val pkgs = remember(state.blockedApps, state.limits) {
        (state.blockedApps + state.limits.keys).sortedWith(
            compareByDescending<String> { it in state.blockedApps }.thenBy { app.catalog.label(it).lowercase() })
    }
    SectionTitle("Uygulamalar")
    ListCard {
        pkgs.forEach { pkg ->
            val blocked = pkg in state.blockedApps
            val limit = state.limits[pkg]
            ListRow(
                app.catalog.label(pkg),
                listOfNotNull(if (blocked) blockedLabel(state, now) else null, limit?.summary().takeIf { !blocked || !state.appsAlways }).joinToString(" · "),
                textColor = if (blocked && closed) C.Mint else C.Amber,
                leading = { AppIcon(pkg) },
                onClick = { ruleFor = pkg },
            )
            RowDivider()
        }
        AddRow(if (pkgs.isEmpty()) "Engellenecek uygulama seç" else "Uygulama ekle", onApps)
    }
    ruleFor?.let { AppRuleSheet(it, state) { ruleFor = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SitesSection(state: OdakState, requestVpn: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var draft by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<String?>(null) }

    // Alan adı gibi görünen site, geri kalan her şey kelime olarak eklenir.
    fun add() {
        val text = draft.trim()
        when {
            text.length < 2 -> { context.toast("Bir site ya da kelime yaz"); return }
            app.actions.addSite(text) -> context.toast("Site engellendi")
            else -> { app.actions.addKeyword(text); context.toast("Kelime engellendi") }
        }
        draft = ""
    }

    SectionTitle("Siteler ve kelimeler")
    OdakCard(padding = 16.dp, radius = 18.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                draft, { draft = it }, singleLine = true, modifier = Modifier.weight(1f),
                placeholder = { Text("site.com ya da kelime", color = C.Muted, maxLines = 1) },
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border),
            )
            PrimaryButton("Ekle", modifier = Modifier.size(width = 84.dp, height = 56.dp), onClick = ::add)
        }
        val all = state.blockedSites + state.keywords
        if (all.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                all.forEach { name -> NameChip(name, state.hideSiteNames) { removing = name } }
            }
            Text("Görmek ya da kaldırmak için dokun.", fontSize = 12.sp, color = C.Muted)
        }
        if (all.isNotEmpty() && !state.siteFilterEnabled) {
            Row(Modifier.fillMaxWidth().clickable(onClick = requestVpn), verticalAlignment = Alignment.CenterVertically) {
                Text("Site filtresi kapalı: engeller bazı tarayıcılarda çalışmayabilir.", fontSize = 12.sp, color = C.Amber,
                    lineHeight = 16.sp, modifier = Modifier.weight(1f))
                Text("Aç", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Mint, modifier = Modifier.padding(12.dp))
            }
        }
    }

    removing?.let { name ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = C.Surface,
            title = { Text(name) },
            text = { Text(if (name in state.blockedSites) "Bu site engelli." else "Adresinde bu kelime geçen sayfalar engelli.", color = C.Muted) },
            confirmButton = { TextButton(onClick = { removing = null }) { Text("Engelli kalsın", color = C.Mint) } },
            dismissButton = {
                TextButton(onClick = {
                    val ok = if (name in state.blockedSites) app.actions.removeSite(name) else app.actions.removeKeyword(name)
                    if (!ok) context.lockedToast("engeli kaldırmak")
                    removing = null
                }) { Text("Engeli kaldır", color = C.Amber) }
            },
        )
    }
}

@Composable
private fun NameChip(name: String, hidden: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(C.Surface2).clickable(onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Ad tetikleyici olabilir: varsayılan olarak bulanık.
        Text(name, fontSize = 14.sp, color = C.Text2,
            modifier = if (hidden) Modifier.blur(7.dp, BlurredEdgeTreatment.Unbounded) else Modifier)
    }
}

@Composable
private fun FeedsSection(state: OdakState) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val feeds = remember(state.shortsBlocked) {
        ShortForm.entries.filter { sf -> sf.key in state.shortsBlocked || sf.packages.any { app.catalog.isInstalled(it) } }
    }
    if (feeds.isEmpty()) return
    SectionTitle("Kısa videolar ve akışlar")
    ListCard {
        feeds.forEachIndexed { i, sf ->
            if (i > 0) RowDivider()
            SwitchRow(
                sf.title, sf.hint, sf.key in state.shortsBlocked,
                leading = { AppIcon(sf.packages.firstOrNull { app.catalog.isInstalled(it) } ?: sf.packages.first()) },
            ) { on -> if (!app.actions.setShortBlocked(sf.key, on)) context.lockedToast("engeli kaldırmak") }
        }
    }
}

@Composable
internal fun AddRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("+", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Mint)
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Mint)
    }
}
