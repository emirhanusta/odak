package dev.odak.service

import dev.odak.tr
import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import dev.odak.OdakApp
import dev.odak.R
import dev.odak.core.Permissions
import dev.odak.core.Breaks
import dev.odak.core.Rules
import dev.odak.core.UsageToday
import dev.odak.core.ShortForm
import dev.odak.core.UsageReader
import dev.odak.data.BlockReason
import dev.odak.ui.BlockActivity

/**
 * Watches the app that comes to the foreground and opens the block screen over it if it is blocked.
 * While strict mode is on, it also closes Odak's settings and uninstall screens. Nothing on the screen is
 * sent anywhere; only the package name, the browser address bar, feed names and settings titles are read.
 */
class BlockerAccessibilityService : AccessibilityService() {
    private val app get() = OdakApp.instance
    private val handler = Handler(Looper.getMainLooper())
    private var currentPkg: String? = null
    private var lastBlockAt = 0L
    private var lastBlockKey: String? = null
    private var lastUrlCheckAt = 0L
    private var lastGuardAt = 0L
    private var lastShortsCheckAt = 0L
    private var lastShortsBackAt = 0L
    private var lastShortsNoticeAt = 0L
    private lateinit var ignored: Set<String>
    private lateinit var keyboards: Set<String>
    private val feeds by lazy {
        FeedGuard(this, handler, { sf, now -> Rules.shortsBlocked(app.store.current, sf, now) }, ::feedBlocked)
    }
    private val appLabel by lazy { getString(R.string.app_name) }

    private val tick = object : Runnable {
        override fun run() {
            app.actions.settleFocus()
            app.actions.completeUnlockIfReady()
            noteUse()
            currentPkg?.let { checkApp(it, fromTick = true) }
            DnsVpnService.ensureRunning(this@BlockerAccessibilityService)
            saveFinishedDays()
            handler.postDelayed(this, TICK_MS)
        }
    }

    /** The last moment the phone was in use; a long pause before the next use means the user slept. */
    private var lastUseAt = 0L

    /** The lock screen does not count as use: an alarm or a look at the clock must not end the pause. */
    private fun inUse() = getSystemService(PowerManager::class.java).isInteractive && !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun noteUse() {
        if (!inUse()) return
        val now = System.currentTimeMillis()
        val started = app.actions.startMorningIfDue(lastUseAt, now)
        lastUseAt = now
        // The app left open in the evening comes back with the unlock.
        if (started) currentPkg?.let { checkApp(it, fromTick = false) }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) noteUse()
            else if (app.store.current.morning.enabled) app.store.update { it.copy(morning = it.morning.copy(lastUseAt = lastUseAt)) }
        }
    }

    private var savedOn: java.time.LocalDate? = null

    /** Saves the usage summary of finished days, once a day. */
    private fun saveFinishedDays() {
        val today = java.time.LocalDate.now()
        if (savedOn == today || !Permissions.usageAccess(this)) return
        savedOn = today
        kotlin.concurrent.thread(name = "odak-summaries") {
            // Saving must never stop the blocking; it is retried when Summary opens.
            runCatching { app.summaries.saveFinishedDays() }
            if (app.store.current.breaks.apps.isNotEmpty()) runCatching { app.actions.learnHabits(app.usage.habits()) }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = true
        instance = this
        ignored = UsageReader.ignoredPackages(this)
        keyboards = getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
        // As a foreground service, Odak is not closed in the background by the phone's memory manager (e.g. ColorOS).
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                startForeground(Notices.GUARD_ID, Notices.guard(this), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notices.GUARD_ID, Notices.guard(this))
            }
        } catch (e: Exception) {
            android.util.Log.w("Odak", "could not start the foreground service", e)
        }
        // If the phone is in use right now, nobody just woke up: Odak was only switched off for a while.
        lastUseAt = if (inUse()) System.currentTimeMillis() else app.store.current.morning.lastUseAt
        registerReceiver(screen, IntentFilter(Intent.ACTION_USER_PRESENT).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }, RECEIVER_NOT_EXPORTED)
        handler.postDelayed(tick, TICK_MS)
    }

    override fun onDestroy() {
        running = false
        instance = null
        runCatching { unregisterReceiver(screen) } // not registered if the service never connected
        feeds.stop()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) {
            // While the block screen (or Odak) is in front, events of an app still loading behind it are not a new attempt.
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                currentPkg = pkg
                feeds.stop()
            }
            return
        }
        if (pkg in keyboards || pkg == "com.android.systemui") return
        val now = System.currentTimeMillis()
        feeds.onEvent(pkg, event)
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != currentPkg) {
            currentPkg = pkg
            if (pkg !in ignored) checkApp(pkg, fromTick = false)
        }

        val s = app.store.current
        if (Rules.strictLocked(s, now) && pkg in GUARDED_PACKAGES && now - lastGuardAt > 400) {
            guard(pkg)
        }

        if (s.shortsBlocked.isNotEmpty() && now - lastShortsCheckAt > 400 && now - lastShortsBackAt > 1200) {
            val forms = ShortForm.forPackage(pkg).filter { it.viewIds.isNotEmpty() }
            if (forms.isNotEmpty()) lastShortsCheckAt = now
            for (sf in forms) {
                if (Rules.shortsBlocked(s, sf, now)) checkShorts(pkg, sf, now)
                if (now - lastShortsBackAt <= 1200) break // this round has already acted
            }
        }

        if (pkg in BROWSER_URL_BARS && now - lastUrlCheckAt > 700 &&
            (s.blockedSites.isNotEmpty() || s.keywords.isNotEmpty())
        ) {
            lastUrlCheckAt = now
            checkBrowser(pkg)
        }
    }

    private fun checkApp(pkg: String, fromTick: Boolean) {
        val s = app.store.current
        val now = System.currentTimeMillis()
        val usage = if (s.limits.containsKey(pkg) || s.breaks.watches(pkg)) {
            if (fromTick) app.usage.invalidate()
            app.usage.today(now)
        } else null
        val reason = Rules.appReason(s, pkg, now, usage)
        if (reason != null) {
            block(pkg, reason, site = null)
            return
        }
        if (usage == null) return
        Notices.checkLimit(this, pkg, usage)
        if (s.breaks.watches(pkg)) checkBreak(pkg, usage, now)
    }

    /** The start of the run whose upcoming break was announced, per app. */
    private val warnedRuns = mutableMapOf<String, Long>()

    /** Starts the break when the run gets too long, and announces it 2 minutes before. */
    private fun checkBreak(pkg: String, usage: UsageToday, now: Long) {
        val s = app.store.current
        val run = usage.currentRun(pkg, now, Breaks.lastEnd(s, pkg)) ?: return
        val due = app.actions.startBreakIfDue(pkg, run, now)
        if (due != null) {
            Notices.clearBreak(this, pkg)
            block(pkg, due, site = null, attempt = false)
        } else if (Breaks.timeLeft(s, pkg, run) in 1..Breaks.WARN_MS && warnedRuns[pkg] != run.start) {
            warnedRuns[pkg] = run.start
            Notices.breakSoon(this, pkg, run)
        }
    }

    private fun checkBrowser(pkg: String) {
        val root = rootInActiveWindow ?: return
        val ids = BROWSER_URL_BARS[pkg] ?: return
        val node = ids.firstNotNullOfOrNull { id -> root.findAccessibilityNodeInfosByViewId(id).firstOrNull() } ?: return
        if (node.isFocused) return // the user is still typing
        val text = node.text?.toString() ?: return
        val match = Rules.urlBlocked(app.store.current, text, System.currentTimeMillis()) ?: return
        block(pkg, null, site = match)
    }

    /** Leaves the short video player with the back button if it is on screen; the rest of the app stays open. */
    private fun checkShorts(pkg: String, sf: ShortForm, now: Long) {
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        val visible = sf.viewIds.any { id ->
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").any { it.isVisibleToUser }
        }
        if (!visible) return
        lastShortsBackAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        feedBlocked(sf, tr(R.string.is_blocked, sf.title))
    }

    /** Records the attempt and shows a short notice; attempts in quick succession count as one. */
    private fun feedBlocked(sf: ShortForm, message: String) {
        val now = System.currentTimeMillis()
        if (now - lastShortsNoticeAt <= 4000) return
        lastShortsNoticeAt = now
        app.store.recordAttempt("shorts:${sf.key}", now)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun block(pkg: String, reason: BlockReason?, site: String?, attempt: Boolean = true) {
        val now = System.currentTimeMillis()
        val key = site?.let { "site:$it" } ?: pkg
        if (key == lastBlockKey && now - lastBlockAt < 1500) return
        val sameAttempt = key == lastBlockKey && now - lastBlockAt < 8000
        lastBlockAt = now
        lastBlockKey = key
        if (attempt && !sameAttempt) app.store.recordAttempt(key, now)
        // We do not press Home first: for ~5 s after the Home button Android stops screens from being opened
        // in the background, and the block screen would never appear. The block screen covers the app.
        // In a browser, go back from the blocked page; otherwise the browser reopens on it and is blocked every time.
        if (site != null) performGlobalAction(GLOBAL_ACTION_BACK)
        val s = app.store.current
        val intent = Intent(this, BlockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .putExtra(BlockActivity.EXTRA_PKG, pkg)
            .putExtra(BlockActivity.EXTRA_KEY, key)
            .putExtra(BlockActivity.EXTRA_SITE, site)
            .putExtra(BlockActivity.EXTRA_TITLE, reason?.title ?: tr(R.string.blocked_site))
            .putExtra(BlockActivity.EXTRA_UNTIL, reason?.until ?: Rules.blockEndsAt(s, now) ?: 0L)
            .putExtra(BlockActivity.EXTRA_KIND, reason?.kind?.name)
        try {
            startActivity(intent)
        } catch (_: Exception) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
        // Fallback: if the block screen did not open and the app is still in front, go to the home screen.
        handler.postDelayed({
            val top = rootInActiveWindow?.packageName?.toString()
            if (top == pkg && top != packageName) performGlobalAction(GLOBAL_ACTION_HOME)
        }, 1200)
        currentPkg = null
    }

    /** In strict mode, pushes back the screens that lead to turning off or removing Odak or changing the clock. */
    private fun guard(pkg: String) {
        val root = rootInActiveWindow ?: return
        val strict = app.store.current.strict
        val mentionsUs = root.findAccessibilityNodeInfosByText(appLabel).any { it.text?.toString()?.trim() == appLabel }
        val hit = when {
            pkg in INSTALLERS -> strict.lockUninstall && mentionsUs
            else -> (strict.lockSettings && mentionsUs) ||
                (strict.lockClock && CLOCK_TITLES.any { t -> root.hasExactText(t) })
        }
        if (!hit) return
        lastGuardAt = System.currentTimeMillis()
        performGlobalAction(GLOBAL_ACTION_BACK)
        handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 150)
        Toast.makeText(this, tr(R.string.strict_mode_is_on_this_screen), Toast.LENGTH_SHORT).show()
    }

    private fun AccessibilityNodeInfo.hasExactText(t: String): Boolean =
        findAccessibilityNodeInfosByText(t).any { it.text?.toString()?.equals(t, ignoreCase = true) == true }

    companion object {
        private const val TICK_MS = 10_000L

        @Volatile
        var running = false
            private set

        @Volatile
        private var instance: BlockerAccessibilityService? = null

        /** The real Home button; keeps the block screen from returning to the app below when it closes. */
        fun pressHome(): Boolean = instance?.performGlobalAction(GLOBAL_ACTION_HOME) ?: false

        private val INSTALLERS = setOf(
            "com.google.android.packageinstaller", "com.android.packageinstaller",
            "com.samsung.android.packageinstaller",
        )
        private val GUARDED_PACKAGES = INSTALLERS + setOf(
            "com.android.settings", "com.samsung.android.settings", "com.google.android.permissioncontroller",
        )
        private val CLOCK_TITLES = listOf("Tarih ve saat", "Date & time", "Date and time")

        private val BROWSER_URL_BARS = mapOf(
            "com.android.chrome" to listOf("com.android.chrome:id/url_bar"),
            "com.chrome.beta" to listOf("com.chrome.beta:id/url_bar"),
            "com.brave.browser" to listOf("com.brave.browser:id/url_bar"),
            "com.microsoft.emmx" to listOf("com.microsoft.emmx:id/url_bar"),
            "com.opera.browser" to listOf("com.opera.browser:id/url_field"),
            "com.sec.android.app.sbrowser" to listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"),
            "org.mozilla.firefox" to listOf(
                "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
                "org.mozilla.firefox:id/url_bar_title",
            ),
            "com.duckduckgo.mobile.android" to listOf("com.duckduckgo.mobile.android:id/omnibarTextInput"),
        )
    }
}
