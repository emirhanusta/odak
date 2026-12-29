package dev.odak.ui.screens

import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Lock
import dev.odak.ui.IconTile
import android.app.LocaleManager
import android.os.LocaleList
import dev.odak.ui.Segmented
import dev.odak.R
import dev.odak.tr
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
        Text(tr(R.string.settings), style = MaterialTheme.typography.headlineMedium)
        ListCard {
            ListRow(tr(R.string.strict_mode), if (state.strict.enabled) tr(R.string.on) else tr(R.string.off_2),
                textColor = if (state.strict.enabled) C.Mint else C.Muted, onClick = onStrict,
                leading = { IconTile(Icons.Outlined.Lock, if (state.strict.enabled) C.Mint else C.Muted, 40.dp) })
            RowDivider()
            ListRow(tr(R.string.block_screen), tr(R.string.your_message_and_suggested_apps), onClick = onBlockScreen,
                leading = { IconTile(Icons.Outlined.PhoneAndroid, C.Lilac, 40.dp) })
        }
        ListCard {
            SwitchRow(
                tr(R.string.site_filter),
                if (privateDns) tr(R.string.not_working_set_the_phones_private)
                else tr(R.string.blocks_sites_in_every_browser_a),
                state.siteFilterEnabled,
                leading = { IconTile(Icons.Outlined.Language, if (state.siteFilterEnabled) C.Mint else C.Muted, 40.dp) },
            ) { on ->
                when {
                    on -> requestVpn()
                    app.actions.lockedList() -> context.lockedToast(tr(R.string.turning_off_the_site_filter))
                    else -> {
                        app.store.update { it.copy(siteFilterEnabled = false) }
                        DnsVpnService.stop(context)
                    }
                }
            }
            RowDivider()
            SwitchRow(tr(R.string.hide_site_names), tr(R.string.blocked_sites_and_words_are_shown), state.hideSiteNames,
                leading = { IconTile(Icons.Outlined.VisibilityOff, if (state.hideSiteNames) C.Mint else C.Muted, 40.dp) }) { on ->
                app.store.update { it.copy(hideSiteNames = on) }
            }
        }
        ListCard {
            ListRow(tr(R.string.permissions), if (needsSetup) tr(R.string.a_permission_is_missing) else tr(R.string.all_required_permissions_granted),
                textColor = if (needsSetup) C.Amber else C.Muted, onClick = onSetup,
                leading = { IconTile(Icons.Outlined.VerifiedUser, if (needsSetup) C.Amber else C.Mint, 40.dp) })
        }
        LanguageSection()
        Spacer(Modifier.height(8.dp))
    }
}

/** App language; Android stores the choice (the same setting as Settings > Apps > Odak > Language). */
@Composable
private fun LanguageSection() {
    val manager = LocalContext.current.getSystemService(LocaleManager::class.java)
    val tags = listOf("", "en", "tr")
    val selected = tags.indexOf(manager.applicationLocales.let { if (it.isEmpty) "" else it[0].language }).coerceAtLeast(0)
    SectionTitle(tr(R.string.language))
    Segmented(listOf(tr(R.string.system), "English", "Türkçe"), selected) { manager.applicationLocales = LocaleList.forLanguageTags(tags[it]) }
}

/** The message and the "do this instead" apps shown on the block screen. */
@Composable
fun BlockScreenSettings(state: OdakState, onBack: () -> Unit) {
    val app = OdakApp.instance
    var text by remember(state.message) { mutableStateOf(state.messageText) }
    var picking by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SubHeader(tr(R.string.block_screen), onBack)
        SectionTitle(tr(R.string.your_message))
        OutlinedTextField(
            text, { text = it }, modifier = Modifier.fillMaxWidth(), minLines = 2,
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border),
        )
        if (text.trim() != state.messageText && text.isNotBlank()) {
            SecondaryButton(tr(R.string.save_message), onClick = { app.store.update { it.copy(message = text.trim()) } })
        }
        SectionTitle(tr(R.string.open_instead))
        Text(tr(R.string.up_to_2_apps_you_can), fontSize = 13.sp, color = C.Muted)
        ListCard {
            state.suggestedApps.forEachIndexed { i, pkg ->
                if (i > 0) RowDivider()
                ListRow(app.catalog.label(pkg), leading = { AppIcon(pkg) }, trailing = {
                    IconButton(onClick = { app.store.update { it.copy(suggestedApps = it.suggestedApps - pkg) } }) {
                        Icon(Icons.Outlined.Close, contentDescription = tr(R.string.remove), tint = C.Muted)
                    }
                })
            }
            if (state.suggestedApps.size < 2) AddRow(tr(R.string.add_an_app)) { picking = true }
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
        title = { Text(tr(R.string.choose_an_app)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SearchField(q, tr(R.string.search)) { q = it }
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
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.close), color = C.Muted) } },
    )
}
