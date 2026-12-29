package dev.odak.ui.screens

import dev.odak.core.Stats
import dev.odak.R
import dev.odak.tr
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import dev.odak.core.Permissions
import dev.odak.core.Rules
import dev.odak.data.EscapeMode
import dev.odak.data.OdakState
import dev.odak.data.StrictConfig
import dev.odak.service.OdakAdminReceiver
import dev.odak.ui.OdakCard
import dev.odak.ui.OdakSwitch
import dev.odak.ui.PrimaryButton
import dev.odak.ui.SecondaryButton
import dev.odak.ui.ListCard
import dev.odak.ui.ListRow
import dev.odak.ui.RowDivider
import dev.odak.ui.SectionTitle
import dev.odak.ui.Segmented
import dev.odak.ui.SubHeader
import dev.odak.ui.SwitchRow
import dev.odak.ui.lockedToast
import dev.odak.ui.rememberResumeTick
import dev.odak.ui.theme.C
import dev.odak.ui.toast
import kotlinx.coroutines.delay

val UNLOCK_TEXT get() = tr(R.string.i_promised_myself_that_i_would)

@Composable
fun StrictScreen(state: OdakState, onBack: () -> Unit) {
    val app = OdakApp.instance
    val context = LocalContext.current
    val resume = rememberResumeTick()
    val now by produceState(System.currentTimeMillis()) {
        while (true) { delay(1000); value = System.currentTimeMillis(); app.actions.completeUnlockIfReady() }
    }
    val locked = Rules.strictLocked(state, now)
    var showLocks by remember { mutableStateOf(false) }
    val s = state.strict
    val adminOn = remember(resume) { Permissions.admin(context) }

    fun change(what: String, t: (StrictConfig) -> StrictConfig) {
        if (!app.actions.updateStrict(t)) context.lockedToast(what)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SubHeader(tr(R.string.strict_mode), onBack)

        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(if (s.enabled) androidx.compose.ui.graphics.Color(0xFF13261F) else C.Surface)
                .border(1.dp, if (s.enabled) androidx.compose.ui.graphics.Color(0xFF24523F) else C.Line, RoundedCornerShape(20.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (s.enabled) C.Mint else C.Border),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Outlined.Lock, null, tint = if (s.enabled) C.Bg else C.Muted) }
                Column(Modifier.weight(1f)) {
                    Text(if (s.enabled) tr(R.string.strict_mode_on_2) else tr(R.string.strict_mode_off), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            locked -> tr(R.string.cannot_be_loosened_until_the_active)
                            s.enabled -> tr(R.string.the_locks_apply_once_a_session)
                            else -> tr(R.string.you_can_change_your_rules_at)
                        }, fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp,
                    )
                }
                OdakSwitch(s.enabled, { on -> if (!app.actions.setStrictEnabled(on)) context.lockedToast(tr(R.string.turning_off_strict_mode)) })
            }
            if (state.strictPausedUntil > now) {
                Text(tr(R.string.the_locks_are_paused_for_another, (state.strictPausedUntil - now) / 60_000 + 1), fontSize = 12.sp, color = C.Amber)
            }
        }

        if (locked) EscapePanel(state, now)

        SectionTitle(tr(R.string.emergency_unlock))
        val modes = listOf(EscapeMode.NONE, EscapeMode.WAIT, EscapeMode.TYPE)
        Segmented(listOf(tr(R.string.none), tr(R.string.wait_10_min), tr(R.string.type_a_text)), modes.indexOf(s.escape)) { i ->
            change(tr(R.string.making_the_unlock_easier)) { it.copy(escape = modes[i]) }
        }
        Text(
            when (s.escape) {
                EscapeMode.NONE -> tr(R.string.the_locks_cannot_be_opened_until)
                EscapeMode.WAIT -> tr(R.string.the_locks_lift_for_15_minutes)
                EscapeMode.TYPE -> tr(R.string.the_locks_lift_for_15_minutes_2)
            }, fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp,
        )

        val locks = listOf(s.lockSession, s.lockList, s.lockRules, s.lockSettings, s.lockUninstall, s.lockClock)
        ListCard {
            ListRow(tr(R.string.what_should_be_locked), tr(R.string.of_locks_selected, locks.count { it }, locks.size), onClick = { showLocks = !showLocks },
                trailing = { Text(if (showLocks) tr(R.string.hide) else tr(R.string.show), fontSize = 13.sp, color = C.Mint) })
            if (showLocks) {
                LockRow(tr(R.string.ending_a_focus_session_early), s.lockSession) { v -> change(tr(R.string.this_setting)) { it.copy(lockSession = v) } }
                LockRow(tr(R.string.removing_blocks), s.lockList) { v -> change(tr(R.string.this_setting)) { it.copy(lockList = v) } }
                LockRow(tr(R.string.loosening_schedules_and_limits), s.lockRules) { v -> change(tr(R.string.this_setting)) { it.copy(lockRules = v) } }
                LockRow(tr(R.string.odaks_phone_settings), s.lockSettings) { v -> change(tr(R.string.this_setting)) { it.copy(lockSettings = v) } }
                LockRow(tr(R.string.uninstalling_odak), s.lockUninstall) { v -> change(tr(R.string.this_setting)) { it.copy(lockUninstall = v) } }
                LockRow(tr(R.string.date_and_time_settings), s.lockClock) { v -> change(tr(R.string.this_setting)) { it.copy(lockClock = v) } }
            }
        }

        OdakCard(padding = 14.dp, radius = 16.dp, onClick = if (adminOn) null else ({
            context.startActivity(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, OdakAdminReceiver::class.java))
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, tr(R.string.keeps_odak_from_being_uninstalled_while)))
        })) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (adminOn) C.MintDark else C.AmberDark),
                    contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.VerifiedUser, null, tint = if (adminOn) C.Mint else C.Amber, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(if (adminOn) tr(R.string.uninstall_protection_on) else tr(R.string.uninstall_protection_off), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(if (adminOn) tr(R.string.with_the_device_admin_permission_the)
                    else tr(R.string.tap_to_turn_on_asks_for), fontSize = 12.sp, color = C.Muted)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun LockRow(title: String, value: Boolean, onChange: (Boolean) -> Unit) {
    RowDivider()
    SwitchRow(title, null, value, onChange = onChange)
}

@Composable
private fun EscapePanel(state: OdakState, now: Long) {
    val app = OdakApp.instance
    val context = LocalContext.current
    OdakCard(color = C.AmberDark) {
        Text(tr(R.string.unlock_now), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        when (state.strict.escape) {
            EscapeMode.NONE -> Text(tr(R.string.unlocking_is_off_the_locks_lift),
                fontSize = 13.sp, color = C.Text2)
            EscapeMode.WAIT -> {
                val req = state.unlockRequestAt
                if (req == null) {
                    Text(tr(R.string.start_the_request_after_10_minutes), fontSize = 13.sp, color = C.Text2)
                    PrimaryButton(tr(R.string.start_the_10_minute_wait), onClick = { app.actions.requestUnlockWait() })
                } else {
                    val left = (req + Rules.UNLOCK_WAIT_MS - now).coerceAtLeast(0)
                    Text(tr(R.string.time_left, Stats.countdown(left)), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    SecondaryButton(tr(R.string.cancel), onClick = { app.actions.cancelUnlock() })
                }
            }
            EscapeMode.TYPE -> {
                var typed by remember { mutableStateOf("") }
                Text(UNLOCK_TEXT, fontSize = 13.sp, color = C.Text2, lineHeight = 19.sp)
                OutlinedTextField(
                    typed, { typed = it }, modifier = Modifier.fillMaxWidth(), minLines = 4,
                    placeholder = { Text(tr(R.string.type_the_text_above_exactly)) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Mint, unfocusedBorderColor = C.Border),
                )
                PrimaryButton(tr(R.string.unlock), enabled = typed.trim() == UNLOCK_TEXT, onClick = {
                    app.actions.unlockByTyping(); context.toast(tr(R.string.locks_paused_for_15_min))
                })
            }
        }
    }
}
