package dev.odak.service

import dev.odak.R
import dev.odak.tr
import dev.odak.trn
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dev.odak.OdakApp
import dev.odak.core.Breaks
import dev.odak.core.Run
import dev.odak.core.Stats
import dev.odak.core.UsageToday
import dev.odak.data.Store
import dev.odak.ui.MainActivity

/** Odak's notifications: the one that keeps it running in the background, and the daily limit warnings. */
object Notices {
    const val GUARD_ID = 2
    private const val GUARD_CHANNEL = "guard"
    private const val LIMIT_CHANNEL = "limits"
    private const val BREAK_CHANNEL = "breaks"
    private const val BREAK_TAG = "break"
    private val THRESHOLDS = listOf(90, 50)

    fun guard(context: Context): Notification {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(GUARD_CHANNEL, tr(R.string.odak_is_running), NotificationManager.IMPORTANCE_MIN).apply {
            description = tr(R.string.the_ongoing_notification_that_keeps_the)
            setShowBadge(false)
        })
        return Notification.Builder(context, GUARD_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(tr(R.string.odak_is_guarding_your_blocks))
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .build()
    }

    /**
     * Sends a notification once a day (per threshold) when today's time or opens of an app with a limit
     * have passed 50% or 90% of the limit.
     */
    fun checkLimit(context: Context, pkg: String, usage: UsageToday) {
        val limit = OdakApp.instance.store.current.limits[pkg] ?: return
        val ms = usage.millis(pkg)
        val opens = usage.opens(pkg)
        val timePct = if (limit.minutes > 0) (ms * 100 / (limit.minutes * 60_000L)).toInt() else 0
        val opensPct = if (limit.opens > 0) opens * 100 / limit.opens else 0
        val pct = maxOf(timePct, opensPct)
        val threshold = THRESHOLDS.firstOrNull { pct >= it } ?: return
        if (pct >= 100) return // the limit is used up; the block screen will be shown anyway

        val prefs = context.getSharedPreferences("limit_alerts", Context.MODE_PRIVATE)
        val day = Store.dayKey(System.currentTimeMillis())
        val key = "$day|$pkg"
        if (prefs.getInt(key, 0) >= threshold) return
        prefs.edit().apply {
            // Clear the records of old days
            prefs.all.keys.filterNot { it.startsWith(day) }.forEach { remove(it) }
            putInt(key, threshold)
        }.apply()

        val label = OdakApp.instance.catalog.label(pkg)
        val left = buildList {
            if (limit.minutes > 0) {
                val rest = limit.minutes * 60_000L - ms
                add(tr(R.string.left, Stats.duration(rest).ifEmpty { tr(R.string.n_1_min_2) }))
            }
            if (limit.opens > 0) add(trn(R.plurals.opens_left, (limit.opens - opens).coerceAtLeast(0)))
        }.joinToString(" · ")
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(LIMIT_CHANNEL, tr(R.string.limit_alerts), NotificationManager.IMPORTANCE_HIGH).apply {
            description = tr(R.string.when_half_and_90_of_a)
        })
        val n = Notification.Builder(context, LIMIT_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(tr(R.string.of_the_daily_limit_used, label, threshold))
            .setContentText(if (threshold >= 90) tr(R.string.once_the_limit_is_reached_it, left) else left)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .build()
        nm.notify(pkg.hashCode(), n)
    }

    /** Two minutes before a smart break: time to finish what is open. */
    fun breakSoon(context: Context, pkg: String, run: Run) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(BREAK_CHANNEL, tr(R.string.smart_breaks), NotificationManager.IMPORTANCE_HIGH).apply {
            description = tr(R.string.two_minutes_before_a_break)
        })
        nm.notify(BREAK_TAG, pkg.hashCode(), Notification.Builder(context, BREAK_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(tr(R.string.break_in_2_minutes))
            .setContentText(tr(R.string.open_for_min_finish_what_you, OdakApp.instance.catalog.label(pkg), (run.ms / 60_000L).toInt()))
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setTimeoutAfter(Breaks.WARN_MS)
            .build())
    }

    fun clearBreak(context: Context, pkg: String) =
        context.getSystemService(NotificationManager::class.java).cancel(BREAK_TAG, pkg.hashCode())

    private fun openApp(context: Context) =
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
}
