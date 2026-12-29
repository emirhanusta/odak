package dev.odak.core

import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.net.VpnService
import android.os.Process
import android.provider.Settings
import dev.odak.service.BlockerAccessibilityService
import dev.odak.service.OdakAdminReceiver

object Permissions {
    fun usageAccess(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun accessibility(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(context, BlockerAccessibilityService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    fun vpnPrepared(context: Context): Boolean = VpnService.prepare(context) == null

    fun admin(context: Context): Boolean =
        context.getSystemService(DevicePolicyManager::class.java)
            .isAdminActive(ComponentName(context, OdakAdminReceiver::class.java))

    /** If Private DNS is set to a specific host name, the site filter is bypassed. */
    fun privateDnsStrict(context: Context): Boolean =
        Settings.Global.getString(context.contentResolver, "private_dns_mode") == "hostname"
}
