package dev.odak.ui.screens

import dev.odak.R
import dev.odak.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.odak.OdakApp
import dev.odak.data.AppLimit
import dev.odak.data.OdakState
import dev.odak.ui.AppIcon
import dev.odak.ui.Pill
import dev.odak.ui.PrimaryButton
import dev.odak.ui.Segmented
import dev.odak.ui.lockedToast
import dev.odak.ui.theme.C

/** All rules of an app in one place: block it completely or set a limit. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRuleSheet(pkg: String, state: OdakState, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = C.Surface,
    ) {
        AppRuleEditor(pkg, state, onDismiss)
    }
}

@Composable
internal fun AppRuleEditor(pkg: String, state: OdakState, onDone: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val old = state.limits[pkg] ?: AppLimit(pkg)
    // 0: no block, 1: during focus, 2: always
    val oldMode = when { state.appAlwaysBlocked(pkg) -> 2; pkg in state.blockedApps -> 1; else -> 0 }
    var mode by remember(pkg) { mutableIntStateOf(oldMode) }
    var minutes by remember(pkg) { mutableIntStateOf(old.minutes) }
    var opens by remember(pkg) { mutableIntStateOf(old.opens) }
    var perHour by remember(pkg) { mutableIntStateOf(old.opensPerHour) }

    fun save() {
        val limit = AppLimit(pkg, minutes, opens, perHour)
        if (limit != old && !app.actions.saveLimit(pkg, minutes, opens, perHour)) {
            context.lockedToast(tr(R.string.loosening_a_limit))
            return
        }
        if (mode != oldMode && !app.actions.setBlockedApp(pkg, mode > 0, focusOnly = mode == 1)) {
            context.lockedToast(tr(R.string.removing_a_block))
            return
        }
        onDone()
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 20.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIcon(pkg, 44.dp)
            Text(remember(pkg) { app.catalog.label(pkg) }, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(tr(R.string.block), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Segmented(listOf(tr(R.string.off), tr(R.string.during_focus), tr(R.string.always)), mode, C.Surface2) { mode = it }
            Text(
                when (mode) {
                    2 -> tr(R.string.the_app_never_opens)
                    1 -> tr(R.string.it_will_not_open_during_focus)
                    else -> tr(R.string.the_app_opens_you_can_set)
                },
                fontSize = 13.sp, color = C.Muted,
            )
        }
        // A limit has no effect on an app that is always blocked; do not confuse people with it.
        if (mode != 2) {
            LimitPicker(tr(R.string.time_per_day), tr(R.string.min_2), listOf(10, 15, 20, 30, 45, 60, 90, 120), minutes) { minutes = it }
            LimitPicker(tr(R.string.opens_per_day), tr(R.string.times), listOf(3, 5, 10, 15, 20, 30), opens) { opens = it }
            LimitPicker(tr(R.string.opens_per_hour), tr(R.string.times), listOf(1, 2, 3, 5, 10), perHour) { perHour = it }
        }
        PrimaryButton(tr(R.string.save), onClick = ::save)
    }
}

@Composable
private fun LimitPicker(title: String, unit: String, presets: List<Int>, value: Int, onChange: (Int) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    // A value entered by hand should show up among the options too.
    val options = if (value > 0 && value !in presets) (presets + value).sorted() else presets
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(tr(R.string.no_limit), selected = value == 0, onClick = { onChange(0) })
            options.forEach { o -> Pill("$o $unit", selected = value == o, onClick = { onChange(o) }) }
            Pill(tr(R.string.other_2), onClick = { custom = true })
        }
    }
    if (custom) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { custom = false },
            containerColor = C.Surface,
            title = { Text(title) },
            text = {
                OutlinedTextField(
                    text, { v -> text = v.filter { it.isDigit() }.take(4) }, singleLine = true, suffix = { Text(unit) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border),
                )
            },
            confirmButton = {
                TextButton(enabled = (text.toIntOrNull() ?: 0) > 0, onClick = { onChange(text.toInt()); custom = false }) {
                    Text(tr(R.string.ok), color = C.Mint)
                }
            },
            dismissButton = { TextButton(onClick = { custom = false }) { Text(tr(R.string.cancel), color = C.Muted) } },
        )
    }
}
