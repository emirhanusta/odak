package dev.odak.ui.screens

import dev.odak.R
import dev.odak.data.maskName
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Coffee
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import dev.odak.ui.TintedCard
import dev.odak.ui.IconTile
import dev.odak.tr
import dev.odak.trn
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
import dev.odak.ui.SubHeader
import dev.odak.ui.SwitchRow
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C
import kotlinx.coroutines.delay
import dev.odak.ui.toast

/** Two separate block lists: those that always apply and those that apply only during focus. */
@Composable
fun BlocksScreen(state: OdakState, requestVpn: () -> Unit, onApps: (focusOnly: Boolean) -> Unit, onSchedules: () -> Unit, onBreaks: () -> Unit = {}) {
    // The tab only picks which list is shown; tapping it changes no block.
    var focusOnly by rememberSaveable { mutableStateOf(false) }
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(15_000); value = System.currentTimeMillis() } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(tr(R.string.blocks), style = MaterialTheme.typography.headlineMedium)
        Segmented(listOf(tr(R.string.always), tr(R.string.during_focus_2)), if (focusOnly) 1 else 0) { focusOnly = it == 1 }
        if (focusOnly) FocusHeader(state, now, onSchedules)
        else ListHeader(Icons.Outlined.Shield, C.Mint, tr(R.string.everything_on_this_list_is_blocked))
        // Smart breaks work all day, so they belong to this tab only.
        if (!focusOnly) BreaksRow(state, onBreaks)
        AppsSection(state, now, focusOnly) { onApps(focusOnly) }
        SitesSection(state, focusOnly, requestVpn)
        FeedsSection(state, focusOnly)
        Spacer(Modifier.height(8.dp))
    }
}

/** The "During focus" list on a page of its own: what is on it first, adding more from there. */
@Composable
fun FocusListScreen(state: OdakState, requestVpn: () -> Unit, onBack: () -> Unit, onApps: () -> Unit) {
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(15_000); value = System.currentTimeMillis() } }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SubHeader(tr(R.string.during_focus_2), onBack)
        Text(tr(R.string.one_list_for_every_focus), fontSize = 14.sp, lineHeight = 20.sp, color = C.Text2)
        AppsSection(state, now, true, showLimited = false, onApps)
        SitesSection(state, true, requestVpn)
        FeedsSection(state, true)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun BreaksRow(state: OdakState, onClick: () -> Unit) {
    val b = state.breaks
    val on = b.enabled && b.apps.isNotEmpty()
    ListCard {
        ListRow(
            tr(R.string.smart_breaks),
            when {
                on -> tr(R.string.on) + " · " + trn(R.plurals.apps_3, b.apps.size)
                b.enabled -> tr(R.string.choose_at_least_one_app)
                else -> tr(R.string.a_short_break_when_you_stay)
            },
            textColor = if (on) C.Mint else C.Muted,
            leading = { IconTile(Icons.Outlined.Coffee, if (on) C.Mint else C.Muted, 40.dp) },
            onClick = onClick,
        )
    }
}

/** Whether the focus list is active right now, and the schedules that turn it on by themselves. */
@Composable
private fun FocusHeader(state: OdakState, now: Long, onSchedules: () -> Unit) {
    val until = Rules.blockEndsAt(state, now)
    val on = state.schedules.filter { it.enabled }
    ListHeader(
        Icons.Outlined.Schedule, if (until != null) C.Mint else null,
        if (until != null) tr(R.string.this_list_is_blocked_right_now, dayAndClock(until)) else tr(R.string.this_list_is_open_right_now),
        tr(R.string.schedules) + ": " + (listOfNotNull(tr(R.string.morning_focus).takeIf { state.morning.enabled }) + on.map { it.name }).joinToString(", ").ifEmpty { tr(R.string.none_yet) },
        onSchedules,
    )
}

/** The card that says when the list applies; if it is coloured, the block is active right now. */
@Composable
private fun ListHeader(icon: ImageVector, color: Color?, title: String, text: String? = null, onClick: (() -> Unit)? = null) {
    TintedCard(color, strong = color != null, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(icon, color ?: C.Muted)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                if (text != null) Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = C.Text2)
            }
            if (onClick != null) Text("›", fontSize = 20.sp, color = C.Muted)
        }
    }
}

/** The real state of a blocked app: it does not say "blocked" while the block is not active. */
internal fun blockedLabel(state: OdakState, pkg: String, now: Long): String {
    if (state.appAlwaysBlocked(pkg)) return tr(R.string.always_blocked)
    val until = Rules.blockEndsAt(state, now)
        ?: return if (state.morning.enabled || state.schedules.any { it.enabled }) tr(R.string.open_now_blocked_during_focus_and) else tr(R.string.open_now_blocked_during_focus)
    return tr(R.string.blocked_now_until, dayAndClock(until))
}

@Composable
private fun AppsSection(state: OdakState, now: Long, focusOnly: Boolean, showLimited: Boolean = true, onApps: () -> Unit) {
    val app = OdakApp.instance
    var ruleFor by rememberSaveable { mutableStateOf<String?>(null) }
    fun sorted(pkgs: Collection<String>) = pkgs.sortedBy { app.catalog.label(it).lowercase() }
    val pkgs = remember(state.blockedApps, state.focusApps, focusOnly) { sorted(state.blockedApps.filter { (it in state.focusApps) == focusOnly }) }
    val limited = remember(state.blockedApps, state.limits) { sorted(state.limits.keys - state.blockedApps) }
    val closed = !focusOnly || Rules.blockingActive(state, now)
    SectionTitle(tr(R.string.apps), color = C.Mint)
    ListCard {
        pkgs.forEach { pkg ->
            ListRow(
                app.catalog.label(pkg),
                listOfNotNull(blockedLabel(state, pkg, now), state.limits[pkg]?.summary().takeIf { focusOnly }).joinToString(" · "),
                textColor = if (closed) C.Mint else C.Muted,
                leading = { AppIcon(pkg) },
                onClick = { ruleFor = pkg },
            )
            RowDivider()
        }
        AddRow(if (pkgs.isEmpty()) tr(R.string.choose_apps_to_block) else tr(R.string.add_an_app), onApps)
    }
    // The limit is independent of both lists: the app opens until the limit is used up.
    if (showLimited && limited.isNotEmpty()) {
        SectionTitle(tr(R.string.with_a_limit_only), color = C.Amber)
        ListCard {
            limited.forEachIndexed { i, pkg ->
                if (i > 0) RowDivider()
                ListRow(app.catalog.label(pkg), state.limits.getValue(pkg).summary(), textColor = C.Amber,
                    leading = { AppIcon(pkg) }, onClick = { ruleFor = pkg })
            }
        }
    }
    ruleFor?.let { AppRuleSheet(it, state) { ruleFor = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SitesSection(state: OdakState, focusOnly: Boolean, requestVpn: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    var draft by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<String?>(null) }

    // Text that looks like a domain is added as a site, everything else as a word.
    fun add() {
        if (draft.trim().length < 2) { context.toast(tr(R.string.enter_a_site_or_a_word)); return }
        val name = app.actions.addName(draft, focusOnly)
        if (name == null) { context.lockedToast(tr(R.string.loosening_a_block)); return }
        context.toast(if (name in app.store.current.blockedSites) tr(R.string.site_blocked) else tr(R.string.word_blocked))
        draft = ""
    }

    SectionTitle(tr(R.string.sites_and_words), color = C.Mint)
    OdakCard(padding = 16.dp, radius = 18.dp) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                draft, { draft = it }, singleLine = true, modifier = Modifier.weight(1f),
                placeholder = { Text(tr(R.string.site_com_or_a_word), color = C.Muted, maxLines = 1) },
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border),
            )
            PrimaryButton(tr(R.string.add), modifier = Modifier.size(width = 84.dp, height = 56.dp), onClick = ::add)
        }
        val all = (state.blockedSites + state.keywords).filter { (it in state.focusSites) == focusOnly }
        if (all.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                all.forEach { name -> NameChip(name, state.hideSiteNames) { removing = name } }
            }
            Text(tr(R.string.tap_one_to_see_or_remove), fontSize = 12.sp, color = C.Muted)
        }
        if (all.isNotEmpty() && !state.siteFilterEnabled) {
            Row(Modifier.fillMaxWidth().clickable(onClick = requestVpn), verticalAlignment = Alignment.CenterVertically) {
                Text(tr(R.string.the_site_filter_is_off_blocks), fontSize = 12.sp, color = C.Amber,
                    lineHeight = 16.sp, modifier = Modifier.weight(1f))
                Text(tr(R.string.turn_on), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Mint, modifier = Modifier.padding(12.dp))
            }
        }
    }

    removing?.let { name ->
        AlertDialog(
            onDismissRequest = { removing = null },
            containerColor = C.Surface,
            title = { Text(name) },
            text = { Text((if (name in state.blockedSites) tr(R.string.this_site_is) else tr(R.string.pages_with_this_word_in_the)) +
                (if (focusOnly) tr(R.string.blocked_during_focus) else tr(R.string.always_blocked_2)), color = C.Muted) },
            confirmButton = { TextButton(onClick = { removing = null }) { Text(tr(R.string.keep_it_blocked), color = C.Mint) } },
            dismissButton = {
                TextButton(onClick = {
                    if (!app.actions.removeName(name)) context.lockedToast(tr(R.string.removing_a_block))
                    removing = null
                }) { Text(tr(R.string.remove_block), color = C.Amber) }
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
        // The name can be a trigger: hidden with stars by default.
        Text(if (hidden) maskName(name) else name, fontSize = 14.sp, color = C.Text2)
    }
}

@Composable
private fun FeedsSection(state: OdakState, focusOnly: Boolean) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val feeds = remember(state.shortsBlocked) {
        ShortForm.entries.filter { sf -> sf.key in state.shortsBlocked || sf.packages.any { app.catalog.isInstalled(it) } }
    }
    if (feeds.isEmpty()) return
    SectionTitle(tr(R.string.short_videos_and_feeds), color = C.Mint)
    ListCard {
        feeds.forEachIndexed { i, sf ->
            if (i > 0) RowDivider()
            val blocked = sf.key in state.shortsBlocked
            val here = blocked && (sf.key in state.focusShorts) == focusOnly
            SwitchRow(
                sf.title, if (blocked && !here) otherList(focusOnly) else sf.hint, here,
                leading = { AppIcon(sf.packages.firstOrNull { app.catalog.isInstalled(it) } ?: sf.packages.first()) },
            ) { on -> if (!app.actions.setShortBlocked(sf.key, on, focusOnly)) context.lockedToast(tr(R.string.removing_a_block)) }
        }
    }
}

/** Description of an item that is on the other list. */
internal fun otherList(focusOnly: Boolean) = if (focusOnly) tr(R.string.already_always_blocked) else tr(R.string.now_only_during_focus)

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
