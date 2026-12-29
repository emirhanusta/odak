package dev.odak.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the site filter after the phone boots or the app is updated. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        DnsVpnService.ensureRunning(context)
    }
}
