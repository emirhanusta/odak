package dev.odak.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Telefon açılınca veya uygulama güncellenince site filtresini yeniden başlatır. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DnsVpnService.ensureRunning(context)
    }
}
