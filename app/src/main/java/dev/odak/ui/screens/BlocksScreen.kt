package dev.odak.ui.screens

import androidx.compose.ui.draw.blur
import androidx.compose.foundation.verticalScroll
import dev.odak.core.ShortForm
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.AppInfo
import dev.odak.core.Permissions
import dev.odak.core.Stats
import dev.odak.data.OdakState
import dev.odak.service.DnsVpnService
import dev.odak.ui.AppIcon
import dev.odak.ui.OdakCard
import dev.odak.ui.OdakSwitch
import dev.odak.ui.Pill
import dev.odak.ui.PrimaryButton
import dev.odak.ui.Segmented
import dev.odak.ui.lockedToast
import dev.odak.ui.rememberResumeTick
import dev.odak.ui.theme.C
import dev.odak.ui.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun BlocksScreen(state: OdakState, requestVpn: () -> Unit) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Spacer(Modifier.height(6.dp))
        Text("Engeller", style = MaterialTheme.typography.headlineMedium)
        Segmented(
            listOf("Uygulama · ${state.blockedApps.size}", "Site · ${state.blockedSites.size}", "Akış · ${state.shortsBlocked.size}"),
            tab,
        ) { tab = it }
        when (tab) {
            0 -> AppsTab(state)
            1 -> SitesTab(state, requestVpn)
            else -> ShortsTab(state)
        }
    }
}

@Composable
private fun ColumnScope.AppsTab(state: OdakState) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("Tümü") }
    var limitFor by remember { mutableStateOf<AppInfo?>(null) }
    val apps by produceState<List<AppInfo>?>(null) {
        value = withContext(Dispatchers.IO) { app.catalog.launcherApps() }
    }
    val usage by produceState<Map<String, Long>>(emptyMap()) {
        value = withContext(Dispatchers.IO) {
            if (!Permissions.usageAccess(context)) emptyMap()
            else app.summaries.days(java.time.LocalDate.now(), java.time.LocalDate.now()).firstOrNull()
                ?.apps?.mapValues { it.value.ms } ?: emptyMap()
        }
    }

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.Surface).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Her zaman engelle", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(if (state.appsAlways) "İşaretli uygulamalar günün her saati engelli."
                else "İşaretli uygulamalar yalnızca odak oturumu ya da program sırasında engelli.",
                fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
        }
        OdakSwitch(state.appsAlways, { on -> if (!app.actions.setAppsAlways(on)) context.lockedToast("her zaman engellemeyi kapatmak") })
    }
    SearchField(query, "Uygulama ara") { query = it }
    val list = apps
    if (list == null) {
        Text("Uygulamalar yükleniyor…", color = C.Muted)
        return
    }
    val cats = listOf("Tümü", "Engelli") + list.map { it.category }.distinct().sorted()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        cats.forEach { c -> Pill(c, selected = c == category, onClick = { category = c }) }
    }
    val shown = list.filter { a ->
        (query.isBlank() || a.label.contains(query, ignoreCase = true)) &&
            when (category) { "Tümü" -> true; "Engelli" -> a.pkg in state.blockedApps; else -> a.category == category }
    }.sortedWith(compareByDescending<AppInfo> { it.pkg in state.blockedApps }.thenByDescending { usage[it.pkg] ?: 0L })

    LazyColumn(
        Modifier.fillMaxWidth().weight(1f, fill = false).clip(RoundedCornerShape(18.dp)).background(C.Surface),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 4.dp),
    ) {
        items(shown, key = { it.pkg }) { a ->
            val blocked = a.pkg in state.blockedApps
            val limit = state.limits[a.pkg]
            val meta = buildList {
                add(a.category)
                usage[a.pkg]?.let { add("bugün ${Stats.duration(it)}") }
                limit?.let {
                    if (it.minutes > 0) add("limit ${it.minutes} dk")
                    if (it.opens > 0) add("${it.opens} açılış")
                    if (it.opensPerHour > 0) add("saatte ${it.opensPerHour}")
                }
            }.joinToString(" · ")
            Row(
                Modifier.fillMaxWidth().clickable { limitFor = a }.padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AppIcon(a.pkg)
                Column(Modifier.weight(1f)) {
                    Text(a.label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(meta, fontSize = 12.sp, color = if (limit != null) C.Amber else C.Muted, maxLines = 1)
                }
                OdakSwitch(blocked, { on ->
                    if (!app.actions.setBlockedApp(a.pkg, on)) context.lockedToast("engel listesinden çıkarmak")
                })
            }
        }
    }
    Text("Günlük süre veya açılış limiti koymak için uygulamaya dokun.", fontSize = 12.sp, color = C.Muted,
        modifier = Modifier.padding(bottom = 8.dp))

    limitFor?.let { a -> LimitDialog(a.pkg, a.label, state) { limitFor = null } }
}

@Composable
fun LimitDialog(pkg: String, label: String, state: OdakState, onDismiss: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val old = state.limits[pkg]
    var minutes by remember { mutableStateOf(old?.minutes?.takeIf { it > 0 }?.toString() ?: "") }
    var opens by remember { mutableStateOf(old?.opens?.takeIf { it > 0 }?.toString() ?: "") }
    var perHour by remember { mutableStateOf(old?.opensPerHour?.takeIf { it > 0 }?.toString() ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text("$label · limit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Günlük limit dolunca uygulama gün sonuna kadar, saatlik limit dolunca son 1 saatteki ilk açılışın üzerinden 1 saat geçene kadar engellenir. Boş bırakılan limit uygulanmaz.",
                    fontSize = 13.sp, color = C.Muted)
                NumberField(minutes, "Dakika / gün") { minutes = it }
                NumberField(opens, "Açılış / gün") { opens = it }
                NumberField(perHour, "Açılış / saat") { perHour = it }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val ok = app.actions.saveLimit(pkg, minutes.toIntOrNull() ?: 0, opens.toIntOrNull() ?: 0, perHour.toIntOrNull() ?: 0)
                if (!ok) context.lockedToast("limiti gevşetmek") else onDismiss()
            }) { Text("Kaydet", color = C.Mint) }
        },
        dismissButton = {
            if (old != null) TextButton(onClick = {
                if (!app.actions.saveLimit(pkg, 0, 0)) context.lockedToast("limiti kaldırmak") else onDismiss()
            }) { Text("Limiti kaldır", color = C.Amber) }
            else TextButton(onClick = onDismiss) { Text("Vazgeç", color = C.Muted) }
        },
    )
}

@Composable
private fun NumberField(value: String, label: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() }.take(4)) },
        label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border, focusedLabelColor = C.Mint),
    )
}

@Composable
fun SearchField(value: String, hint: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, singleLine = true, modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(hint, color = C.Muted) },
        leadingIcon = { Icon(Icons.Outlined.Search, null, tint = C.Muted) },
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = C.Mint, unfocusedBorderColor = C.Surface,
            focusedContainerColor = C.Surface, unfocusedContainerColor = C.Surface,
        ),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.SitesTab(state: OdakState, requestVpn: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val resume = rememberResumeTick()
    var draft by rememberSaveable { mutableStateOf("") }
    var keywordDialog by remember { mutableStateOf(false) }
    val privateDnsStrict = remember(resume) { Permissions.privateDnsStrict(context) }
    val running = remember(resume, state.siteFilterEnabled) { DnsVpnService.running }

    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            OdakCard(padding = 14.dp, radius = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(if (state.siteFilterEnabled) C.Mint else C.Muted))
                    Column(Modifier.weight(1f)) {
                        Text(if (state.siteFilterEnabled) "Site filtresi açık" else "Site filtresi kapalı", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Yerel VPN · trafik telefondan çıkmaz, yalnızca alan adları süzülür.",
                            fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
                    }
                    OdakSwitch(state.siteFilterEnabled, { on ->
                        if (on) requestVpn()
                        else if (app.actions.locked() && state.strict.lockList) context.lockedToast("site filtresini kapatmak")
                        else {
                            app.store.update { it.copy(siteFilterEnabled = false) }
                            DnsVpnService.stop(context)
                        }
                    })
                }
                if (state.siteFilterEnabled && !running) Text("Filtre yeniden başlatılıyor…", fontSize = 12.sp, color = C.Amber)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Her zaman engelle", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text(if (state.sitesAlways) "Siteler ve kelimeler günün her saati engelli."
                            else "Yalnızca odak oturumu ve program saatlerinde engelli.",
                            fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
                    }
                    OdakSwitch(state.sitesAlways, { on ->
                        if (!app.actions.setSitesAlways(on)) context.lockedToast("site engelini gevşetmek")
                    })
                }
                Text("Yeni eklenen bir site, tarayıcı onu önbellekte tuttuğu için 1–2 dakika daha açılabilir; sekmeyi kapatıp yeniden dene.",
                    fontSize = 11.sp, color = C.Muted, lineHeight = 15.sp)
                if (privateDnsStrict) Text("Uyarı: Ayarlar > Ağ > Özel DNS belirli bir sunucuya ayarlı. Bu durumda site filtresi çalışmaz; Özel DNS'i \"Otomatik\" ya da \"Kapalı\" yap.",
                    fontSize = 12.sp, color = C.Amber, lineHeight = 16.sp)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    draft, { draft = it }, singleLine = true, modifier = Modifier.weight(1f),
                    placeholder = { Text("ornek.com", color = C.Muted) },
                    leadingIcon = { Icon(Icons.Outlined.Language, null, tint = C.Muted) },
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Surface,
                        focusedContainerColor = C.Surface, unfocusedContainerColor = C.Surface),
                )
                PrimaryButton("Ekle", modifier = Modifier.size(width = 84.dp, height = 56.dp), onClick = {
                    if (app.actions.addSite(draft)) draft = "" else context.toast("Geçerli bir alan adı yaz (ör. youtube.com)")
                })
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Adları bulanıklaştır", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text("Site ve kelimeler listede ve engel ekranında okunmaz.", fontSize = 12.sp, color = C.Muted)
                }
                OdakSwitch(state.hideSiteNames, { on -> app.store.update { it.copy(hideSiteNames = on) } })
            }
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.Surface).padding(vertical = 4.dp)) {
                if (state.blockedSites.isEmpty()) Text("Henüz engelli site yok.", color = C.Muted, fontSize = 13.sp,
                    modifier = Modifier.padding(16.dp))
                state.blockedSites.forEach { site ->
                    val count = state.attempts[dev.odak.data.Store.dayKey(System.currentTimeMillis())]?.get("site:$site") ?: 0
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Outlined.Language, null, tint = C.Muted, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(site, fontSize = 15.sp, fontWeight = FontWeight.Medium, modifier = Modifier.hidden(state.hideSiteNames))
                            Text(if (count > 0) "Bugün $count kez engellendi" else "Alt alan adları dahil", fontSize = 12.sp, color = C.Muted)
                        }
                        IconButton(onClick = { if (!app.actions.removeSite(site)) context.lockedToast("siteyi listeden çıkarmak") }) {
                            Icon(Icons.Outlined.Close, contentDescription = "$site engelini kaldır", tint = C.Muted)
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Anahtar kelimeler", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Alan adında ya da tarayıcı adres çubuğunda bu kelimeler geçen sayfalar engellenir (ör. shorts, reels).",
                    fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.keywords.forEach { k ->
                        Row(
                            Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(C.AmberDark)
                                .clickable { if (!app.actions.removeKeyword(k)) context.lockedToast("kelimeyi çıkarmak") }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(k, fontSize = 13.sp, color = C.Amber, modifier = Modifier.hidden(state.hideSiteNames))
                            Text("×", fontSize = 13.sp, color = C.Amber)
                        }
                    }
                    Box(
                        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp))
                            .border(1.dp, C.Border, RoundedCornerShape(16.dp)).clickable { keywordDialog = true }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("+ kelime ekle", fontSize = 13.sp, color = C.Text2) }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    if (keywordDialog) {
        var k by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { keywordDialog = false },
            containerColor = C.Surface,
            title = { Text("Anahtar kelime") },
            text = {
                OutlinedTextField(k, { k = it }, singleLine = true, placeholder = { Text("ör. bahis") },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border))
            },
            confirmButton = { TextButton(onClick = { app.actions.addKeyword(k); keywordDialog = false }) { Text("Ekle", color = C.Mint) } },
            dismissButton = { TextButton(onClick = { keywordDialog = false }) { Text("Vazgeç", color = C.Muted) } },
        )
    }
}

@Composable
private fun ColumnScope.ShortsTab(state: OdakState) {
    val app = OdakApp.instance
    val context = LocalContext.current
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Uygulamanın tamamını değil, yalnızca kısa videoları ve öneri akışlarını engeller. Bölüm açıldığı anda " +
            "çıkarılırsın; mesajlar, aramalar ve takip ettiklerin çalışmaya devam eder.", fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp)
        OdakCard(padding = 16.dp, radius = 18.dp) {
            ShortForm.entries.forEach { sf ->
                val installed = remember(sf) { sf.packages.any { p -> app.catalog.isInstalled(p) } }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppIcon(sf.packages.firstOrNull { app.catalog.isInstalled(it) } ?: sf.packages.first(), 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(sf.title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(if (installed) sf.hint else "${sf.app} yüklü değil", fontSize = 12.sp, color = C.Muted)
                    }
                    OdakSwitch(sf.key in state.shortsBlocked, { on ->
                        if (!app.actions.setShortBlocked(sf.key, on)) context.lockedToast("engeli kaldırmak")
                    })
                }
            }
        }
        OdakCard(padding = 16.dp, radius = 18.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Her zaman engelle", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(if (state.shortsAlways) "Günün her saati engelli."
                        else "Yalnızca odak oturumu ve program saatlerinde engelli.",
                        fontSize = 12.sp, color = C.Muted, lineHeight = 16.sp)
                }
                OdakSwitch(state.shortsAlways, { on ->
                    if (!app.actions.setShortsAlways(on)) context.lockedToast("engeli gevşetmek")
                })
            }
        }
        Text("TikTok gibi tamamen kısa videodan oluşan uygulamaları Uygulama sekmesinden engelleyebilirsin. " +
            "Tarayıcıda Shorts için Site sekmesine \"shorts\" kelimesini ekle.",
            fontSize = 12.sp, color = C.Muted, lineHeight = 17.sp)
        Text("Not: Bu uygulamalar arayüzlerini değiştirirse engel bir güncellemeye kadar çalışmayabilir.",
            fontSize = 12.sp, color = C.Muted, lineHeight = 17.sp)
    }
}

/** Tetikleyici olabilecek bir adı bulanıklaştırır. */
private fun Modifier.hidden(on: Boolean): Modifier =
    if (on) this.blur(7.dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded) else this
