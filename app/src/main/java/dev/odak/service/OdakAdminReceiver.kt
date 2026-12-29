package dev.odak.service

import dev.odak.R
import dev.odak.tr
import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import dev.odak.OdakApp
import dev.odak.core.Rules

/** While the device admin is active the app cannot be uninstalled; it has to be removed as admin first. */
class OdakAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val s = OdakApp.instance.store.current
        return if (Rules.strictLocked(s, System.currentTimeMillis()))
            tr(R.string.strict_mode_is_on_disabling_odak)
        else tr(R.string.uninstall_protection_will_be_turned_off)
    }
}
