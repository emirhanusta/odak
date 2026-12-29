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
import dev.odak.core.Stats
import dev.odak.core.UsageToday
import dev.odak.data.Store
import dev.odak.ui.MainActivity

/** Odak'ın bildirimleri: arka planda açık kalma bildirimi ve günlük limit uyarıları. */
object Notices {
    const val GUARD_ID = 2
    private const val GUARD_CHANNEL = "guard"
    private const val LIMIT_CHANNEL = "limits"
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
     * Limitli bir uygulamanın bugünkü süresi ya da açılış sayısı limitin %50'sini veya %90'ını geçtiyse
     * günde bir kez (eşik başına) bildirim gönderir.
     */
    fun checkLimit(context: Context, pkg: String, usage: UsageToday) {
        val limit = OdakApp.instance.store.current.limits[pkg] ?: return
        val ms = usage.millis(pkg)
        val opens = usage.opens(pkg)
        val timePct = if (limit.minutes > 0) (ms * 100 / (limit.minutes * 60_000L)).toInt() else 0
        val opensPct = if (limit.opens > 0) opens * 100 / limit.opens else 0
        val pct = maxOf(timePct, opensPct)
        val threshold = THRESHOLDS.firstOrNull { pct >= it } ?: return
        if (pct >= 100) return // limit doldu; engel ekranı zaten gösterilecek

        val prefs = context.getSharedPreferences("limit_alerts", Context.MODE_PRIVATE)
        val day = Store.dayKey(System.currentTimeMillis())
        val key = "$day|$pkg"
        if (prefs.getInt(key, 0) >= threshold) return
        prefs.edit().apply {
            // Eski günlerin kayıtlarını temizle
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

    private fun openApp(context: Context) =
        PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
}
