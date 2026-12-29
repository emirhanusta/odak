package dev.odak.ui.screens

import dev.odak.R
import dev.odak.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.core.AppInfo
import dev.odak.core.Permissions
import dev.odak.core.Stats
import dev.odak.data.OdakState
import dev.odak.ui.AppIcon
import dev.odak.ui.ListRow
import dev.odak.ui.OdakSwitch
import dev.odak.ui.SubHeader
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** All apps: the switch blocks, tapping the row opens the limit panel. */
@Composable
fun AppListScreen(state: OdakState, focusOnly: Boolean, onBack: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var ruleFor by rememberSaveable { mutableStateOf<String?>(null) }
    AppPicker(if (focusOnly) tr(R.string.block_during_focus) else tr(R.string.always_block), tr(R.string.the_switch_blocks_the_app_tap), onBack) { a, ms ->
        val limit = state.limits[a.pkg]
        val blocked = a.pkg in state.blockedApps
        val here = blocked && (a.pkg in state.focusApps) == focusOnly
        ListRow(
            title = a.label,
            text = if (blocked && !here) otherList(focusOnly) else limit?.summary() ?: if (ms >= 60_000) tr(R.string.today_2, Stats.duration(ms)) else null,
            textColor = if (limit != null) C.Amber else C.Muted,
            leading = { AppIcon(a.pkg) },
            onClick = { ruleFor = a.pkg },
            trailing = {
                OdakSwitch(here, { on ->
                    if (!app.actions.setBlockedApp(a.pkg, on, focusOnly)) context.lockedToast(tr(R.string.removing_a_block))
                })
            },
        )
    }
    ruleFor?.let { AppRuleSheet(it, state) { ruleFor = null } }
}

/** Searchable list of every app, the most used today first; [row] gets the app and today's time. */
@Composable
internal fun AppPicker(title: String, hint: String, onBack: () -> Unit, row: @Composable (AppInfo, Long) -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    // The order is fixed when the page opens; rows must not jump when a switch is tapped.
    val apps by produceState<List<Pair<AppInfo, Long>>?>(null) {
        value = withContext(Dispatchers.IO) {
            val today = LocalDate.now()
            val used = if (!Permissions.usageAccess(context)) emptyMap()
            else app.summaries.days(today, today).firstOrNull()?.apps?.mapValues { it.value.ms } ?: emptyMap()
            app.catalog.launcherApps().map { it to (used[it.pkg] ?: 0L) }.sortedByDescending { it.second }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SubHeader(title, onBack)
        SearchField(query, tr(R.string.search)) { query = it }
        Text(hint, fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp)
        val list = apps
        if (list == null) {
            Text(tr(R.string.loading_apps), color = C.Muted)
            return@Column
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).background(C.Surface)) {
            items(list.filter { query.isBlank() || it.first.label.contains(query, ignoreCase = true) }, key = { it.first.pkg }) { (a, ms) -> row(a, ms) }
        }
    }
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
