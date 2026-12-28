package dev.odak.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.AppInfo
import dev.odak.core.Permissions
import dev.odak.data.OdakState
import dev.odak.service.DnsVpnService
import dev.odak.ui.AppIcon
import dev.odak.ui.ListCard
import dev.odak.ui.ListRow
import dev.odak.ui.RowDivider
import dev.odak.ui.SecondaryButton
import dev.odak.ui.SectionTitle
import dev.odak.ui.SubHeader
import dev.odak.ui.SwitchRow
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    state: OdakState, resume: Int, needsSetup: Boolean, requestVpn: () -> Unit,
    onStrict: () -> Unit, onBlockScreen: () -> Unit, onSetup: () -> Unit,
) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val privateDns = remember(resume) { Permissions.privateDnsStrict(context) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Ayarlar", style = MaterialTheme.typography.headlineMedium)
        ListCard {
            ListRow("Sıkı mod", if (state.strict.enabled) "Açık" else "Kapalı",
                textColor = if (state.strict.enabled) C.Mint else C.Muted, onClick = onStrict)
            RowDivider()
            ListRow("Engel ekranı", "Mesajın ve önerdiğin uygulamalar", onClick = onBlockScreen)
        }
        ListCard {
            SwitchRow(
                "Site filtresi",
                if (privateDns) "Çalışmıyor: telefonun Özel DNS ayarını \"Otomatik\" yap"
                else "Siteleri tüm tarayıcılarda engeller. Yerel VPN; trafiğin telefondan çıkmaz.",
                state.siteFilterEnabled,
            ) { on ->
                when {
                    on -> requestVpn()
                    app.actions.lockedList() -> context.lockedToast("site filtresini kapatmak")
                    else -> {
                        app.store.update { it.copy(siteFilterEnabled = false) }
                        DnsVpnService.stop(context)
                    }
                }
            }
            RowDivider()
            SwitchRow("Site adlarını gizle", "Engelli site ve kelimeler bulanık görünür", state.hideSiteNames) { on ->
                app.store.update { it.copy(hideSiteNames = on) }
            }
        }
        ListCard {
            ListRow("İzinler", if (needsSetup) "Eksik izin var" else "Gerekli izinler verildi",
                textColor = if (needsSetup) C.Amber else C.Muted, onClick = onSetup)
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Engel ekranında görünen mesaj ve "bunun yerine" uygulamaları. */
@Composable
fun BlockScreenSettings(state: OdakState, onBack: () -> Unit) {
    val app = OdakApp.instance
    var text by remember(state.message) { mutableStateOf(state.message) }
    var picking by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SubHeader("Engel ekranı", onBack)
        SectionTitle("Mesajın")
        OutlinedTextField(
            text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 2,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border),
        )
        if (text.trim() != state.message && text.isNotBlank()) {
            SecondaryButton("Mesajı kaydet", onClick = { app.store.update { it.copy(message = text.trim()) } })
        }
        SectionTitle("Bunun yerine aç")
        Text("Engellenince tek dokunuşla geçebileceğin en fazla 2 uygulama.", fontSize = 13.sp, color = C.Muted)
        ListCard {
            state.suggestedApps.forEachIndexed { i, pkg ->
                if (i > 0) RowDivider()
                ListRow(app.catalog.label(pkg), leading = { AppIcon(pkg) }, trailing = {
                    IconButton(onClick = { app.store.update { it.copy(suggestedApps = it.suggestedApps - pkg) } }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Kaldır", tint = C.Muted)
                    }
                })
            }
            if (state.suggestedApps.size < 2) AddRow("Uygulama ekle") { picking = true }
        }
    }
    if (picking) AppPicker(exclude = state.blockedApps + state.suggestedApps, onDismiss = { picking = false }) { a ->
        app.store.update { it.copy(suggestedApps = (it.suggestedApps + a.pkg).distinct().take(2)) }
        picking = false
    }
}

@Composable
private fun AppPicker(exclude: Set<String>, onDismiss: () -> Unit, onPick: (AppInfo) -> Unit) {
    val app = OdakApp.instance
    var q by remember { mutableStateOf("") }
    val apps by produceState<List<AppInfo>>(emptyList()) {
        value = withContext(Dispatchers.IO) { app.catalog.launcherApps().filter { it.pkg !in exclude } }
    }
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
