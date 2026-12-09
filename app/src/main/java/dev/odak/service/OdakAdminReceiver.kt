package dev.odak.service

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import dev.odak.OdakApp
import dev.odak.core.Rules

/** Cihaz yöneticisi etkinken uygulama kaldırılamaz; önce yöneticilikten çıkarılması gerekir. */
class OdakAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        val s = OdakApp.instance.store.current
        return if (Rules.strictLocked(s, System.currentTimeMillis()))
            "Sıkı mod açık. Odak'ı devre dışı bırakmak kurallarına aykırı."
        else "Kaldırma koruması kapanacak."
    }
}
