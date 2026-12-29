package dev.odak.ui.screens

import dev.odak.R
import dev.odak.tr
import android.Manifest
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.odak.core.Permissions
import dev.odak.service.OdakAdminReceiver
import dev.odak.ui.OdakCard
import dev.odak.ui.PrimaryButton
import dev.odak.ui.theme.C

@Composable
fun SetupScreen(resume: Int, requestVpn: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val usage = remember(resume) { Permissions.usageAccess(context) }
    val access = remember(resume) { Permissions.accessibility(context) }
    val vpn = remember(resume) { Permissions.vpnPrepared(context) }
    val admin = remember(resume) { Permissions.admin(context) }
    val notif = remember(resume) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val battery = remember(resume) {
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }

    fun open(intent: Intent) = try { context.startActivity(intent) } catch (_: Exception) {
        context.startActivity(Intent(Settings.ACTION_SETTINGS))
    }
    val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(tr(R.string.setup), style = MaterialTheme.typography.headlineMedium)
        Text(tr(R.string.odak_needs_a_few_permissions_to),
            fontSize = 14.sp, color = C.Muted, lineHeight = 20.sp)

        Step(
            1, tr(R.string.usage_access), tr(R.string.to_work_out_how_long_you),
            usage, tr(R.string.allow),
        ) { open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"))) }

        Step(
            2, tr(R.string.try_accessibility_once), tr(R.string.in_settings_tap_odak_under_installed) +
                tr(R.string.if_the_switch_is_grey_or),
            access, tr(R.string.open_accessibility_settings),
        ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        Step(
            3, tr(R.string.allow_restricted_settings), tr(R.string.android_13_and_later_lock_the) +
                tr(R.string.on_the_app_info_page_tap) +
                tr(R.string.if_the_menu_is_not_there),
            access, tr(R.string.open_app_info),
        ) { open(appDetails) }

        Step(
            4, tr(R.string.turn_on_the_accessibility_service), tr(R.string.odaks_switch_should_work_now_turn) +
                tr(R.string.it_is_needed_to_show_the),
            access, tr(R.string.open_accessibility_settings),
        ) { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        Step(5, tr(R.string.notifications), tr(R.string.for_the_ongoing_notification_that_shows), notif, tr(R.string.allow)) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        Step(6, tr(R.string.site_filter_vpn), tr(R.string.runs_a_local_vpn_on_the), vpn,
            tr(R.string.turn_on_the_filter), optional = true) { requestVpn() }

        Step(7, tr(R.string.remove_the_battery_restriction), tr(R.string.so_the_phone_does_not_close), battery, tr(R.string.open_settings), optional = true) {
            open(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
        }

        Step(8, tr(R.string.uninstall_protection), tr(R.string.keeps_odak_from_being_removed_easily), admin,
            tr(R.string.enable), optional = true) {
            open(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, OdakAdminReceiver::class.java))
                .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, tr(R.string.keeps_odak_from_being_uninstalled_while)))
        }

        if (Permissions.privateDnsStrict(context)) {
            OdakCard(color = C.AmberDark, padding = 14.dp, radius = 16.dp) {
                Text(tr(R.string.private_dns_is_set_to_a),
                    fontSize = 13.sp, color = C.Text, lineHeight = 18.sp)
            }
        }

        PrimaryButton(
            if (usage && access) tr(R.string.done) else tr(R.string.skip_for_now),
            onClick = onDone,
        )
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Step(
    n: Int, title: String, text: String, done: Boolean, action: String, optional: Boolean = false, onClick: () -> Unit,
) {
    OdakCard(padding = 16.dp, radius = 18.dp) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(28.dp).clip(CircleShape).background(if (done) C.Mint else C.Surface2),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Icons.Outlined.Check, null, tint = C.Bg, modifier = Modifier.size(16.dp))
                else Text("$n", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Text)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title + if (optional) tr(R.string.optional) else "", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (!done) Text(text, fontSize = 13.sp, color = C.Muted, lineHeight = 18.sp)
                if (!done) TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Text(action + " ›", color = C.Mint, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
