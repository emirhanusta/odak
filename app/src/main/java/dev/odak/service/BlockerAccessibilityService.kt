package dev.odak.service

import dev.odak.tr
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import dev.odak.OdakApp
import dev.odak.R
import dev.odak.core.Permissions
import dev.odak.core.Rules
import dev.odak.core.ShortForm
import dev.odak.core.UsageReader
import dev.odak.data.BlockReason
import dev.odak.ui.BlockActivity

/**
 * Ön plana gelen uygulamayı izler; engelliyse üstüne engelleme ekranını açar.
 * Sıkı mod açıkken Odak'ın ayar ve kaldırma ekranlarını da kapatır. Ekrandaki içerik hiçbir
 * yere gönderilmez; yalnızca paket adı, tarayıcı adres çubuğu ve ayar ekranındaki başlıklar okunur.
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
    private val appLabel by lazy { getString(R.string.app_name) }

    private val tick = object : Runnable {
        override fun run() {
            app.actions.settleFocus()
            app.actions.completeUnlockIfReady()
            currentPkg?.let { checkApp(it, fromTick = true) }
            DnsVpnService.ensureRunning(this@BlockerAccessibilityService)
            saveFinishedDays()
            handler.postDelayed(this, TICK_MS)
        }
    }

    private var savedOn: java.time.LocalDate? = null

    /** Günde bir kez, biten günlerin kullanım özetini saklar. */
    private fun saveFinishedDays() {
        val today = java.time.LocalDate.now()
        if (savedOn == today || !Permissions.usageAccess(this)) return
        savedOn = today
        kotlin.concurrent.thread(name = "odak-summaries") {
            // Kayıt engellemeyi asla durdurmasın; Özet açılınca yeniden denenir.
            runCatching { app.summaries.saveFinishedDays() }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = true
        instance = this
        ignored = UsageReader.ignoredPackages(this)
        keyboards = getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
        // Ön plan servisi olunca telefonun bellek yöneticisi (ör. ColorOS) Odak'ı arka planda kapatmaz.
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                startForeground(Notices.GUARD_ID, Notices.guard(this), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notices.GUARD_ID, Notices.guard(this))
            }
        } catch (e: Exception) {
            android.util.Log.w("Odak", "could not start the foreground service", e)
        }
        handler.postDelayed(tick, TICK_MS)
    }

    override fun onDestroy() {
        running = false
        instance = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onInterrupt() = Unit

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) {
            // Engel ekranı (veya Odak) öndeyken arkada yüklenmeye devam eden uygulamanın olayları yeni deneme sayılmasın.
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) currentPkg = pkg
            return
        }
        if (pkg in keyboards || pkg == "com.android.systemui") return
        val now = System.currentTimeMillis()

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != currentPkg) {
            currentPkg = pkg
            if (pkg !in ignored) checkApp(pkg, fromTick = false)
        }

        val s = app.store.current
        if (Rules.strictLocked(s, now) && pkg in GUARDED_PACKAGES && now - lastGuardAt > 400) {
            guard(pkg)
        }

        if (s.shortsBlocked.isNotEmpty() && now - lastShortsCheckAt > 400 && now - lastShortsBackAt > 1200) {
            val forms = ShortForm.forPackage(pkg)
            if (forms.isNotEmpty()) lastShortsCheckAt = now
            for (sf in forms) {
                if (Rules.shortsBlocked(s, sf, now)) checkShorts(pkg, sf, now)
                if (now - lastShortsBackAt <= 1200) break // bu turda zaten bir işlem yapıldı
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
        val usage = if (s.limits.containsKey(pkg)) {
            if (fromTick) app.usage.invalidate()
            app.usage.today(now)
        } else null
        val reason = Rules.appReason(s, pkg, now, usage)
        if (reason != null) block(pkg, reason, site = null)
        else if (usage != null) Notices.checkLimit(this, pkg, usage)
    }

    private fun checkBrowser(pkg: String) {
        val root = rootInActiveWindow ?: return
        val ids = BROWSER_URL_BARS[pkg] ?: return
        val node = ids.firstNotNullOfOrNull { id -> root.findAccessibilityNodeInfosByViewId(id).firstOrNull() } ?: return
        if (node.isFocused) return // kullanıcı hâlâ yazıyor
        val text = node.text?.toString() ?: return
        val match = Rules.urlBlocked(app.store.current, text, System.currentTimeMillis()) ?: return
        block(pkg, null, site = match)
    }

    /** Kısa video oynatıcısı ekrandaysa geri tuşuyla çıkar; uygulamanın geri kalanı açık kalır. */
    private fun checkShorts(pkg: String, sf: ShortForm, now: Long) {
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != pkg) return
        if (sf.pagerTag != null) {
            checkPager(root, sf, now)
            return
        }
        if (sf.tabTexts.isNotEmpty()) {
            // Sekme ekranı henüz çizilmemiş olabilir ve yeni olay gelmeyebilir: kısa aralıklarla birkaç kez daha bak.
            if (!switchTab(root, sf, now)) scheduleTabRecheck(pkg, sf)
            return
        }
        val visible = sf.viewIds.any { id ->
            root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").any { it.isVisibleToUser }
        }
        if (!visible) return
        lastShortsBackAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        if (now - lastShortsNoticeAt > 4000) {
            lastShortsNoticeAt = now
            app.store.recordAttempt("shorts:${sf.key}", now)
            Toast.makeText(this, tr(R.string.is_blocked, sf.title), Toast.LENGTH_SHORT).show()
        }
    }

    private var tabRechecks = 0
    private var pagerFirst: String? = null
    private var pagerSince = 0L

    /**
     * Tam ekran video sayfalayıcısında ilk açılan videonun kim tarafından paylaşıldığını hatırlar; ekrandaki
     * paylaşan değişirse (bir sonraki videoya kaydırıldı) geri tuşuyla oynatıcıdan çıkar.
     */
    private fun checkPager(root: AccessibilityNodeInfo, sf: ShortForm, now: Long) {
        val pager = root.findByTag(sf.pagerTag!!)
        if (pager == null) {
            pagerFirst = null
            return
        }
        val id = root.visibleHandles().joinToString(" ")
        if (id.isEmpty()) return
        val first = pagerFirst
        // Açılış animasyonu sürerken ekran değişebilir: ilk saniyede gördüğümüzü "ilk video" say.
        if (first == null || now - pagerSince < 1000) {
            if (first == null) pagerSince = now
            pagerFirst = id
            return
        }
        if (id == first) return
        pagerFirst = null
        lastShortsBackAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        if (now - lastShortsNoticeAt > 4000) {
            lastShortsNoticeAt = now
            app.store.recordAttempt("shorts:${sf.key}", now)
            Toast.makeText(this, tr(R.string.scrolling_is_off_only_the_video), Toast.LENGTH_SHORT).show()
        }
    }

    private fun AccessibilityNodeInfo.findByTag(tag: String): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(this)
        var visited = 0
        while (queue.isNotEmpty() && visited < 600) {
            val n = queue.removeFirst()
            visited++
            if (n.viewIdResourceName == tag && n.isVisibleToUser) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return null
    }

    /** Ekranda görünen "@kullanıcı" yazıları, sıralı. */
    private fun AccessibilityNodeInfo.visibleHandles(): List<String> {
        val out = sortedSetOf<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(this)
        var visited = 0
        while (queue.isNotEmpty() && visited < 1500) {
            val n = queue.removeFirst()
            visited++
            val t = n.text?.toString()
            if (t != null && t.startsWith("@") && t.length > 1 && !t.contains(' ') && n.isVisibleToUser) out += t
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return out.toList()
    }

    private fun scheduleTabRecheck(pkg: String, sf: ShortForm) {
        if (tabRechecks >= 4) { tabRechecks = 0; return }
        tabRechecks++
        handler.postDelayed({
            val now = System.currentTimeMillis()
            val root = rootInActiveWindow
            if (root?.packageName?.toString() == pkg && Rules.shortsBlocked(app.store.current, sf, now)) {
                if (switchTab(root, sf, now)) tabRechecks = 0 else scheduleTabRecheck(pkg, sf)
            } else tabRechecks = 0
        }, 700)
    }

    /**
     * Engelli sekme seçiliyse diğer sekmeye dokunur (ör. X'te "Sana özel" yerine "Takip edilenler").
     * Compose ile yazılmış uygulamalarda Android'in metin araması sonuç döndürmediği için ağacı kendimiz geziyoruz.
     * Sekme ekranda görünüyorsa (seçili olsun olmasın) true döner.
     */
    private fun switchTab(root: AccessibilityNodeInfo, sf: ShortForm, now: Long): Boolean {
        for ((blocked, target) in sf.tabTexts) {
            val blockedNodes = root.findByLabel(blocked)
            if (blockedNodes.isEmpty()) continue
            if (blockedNodes.none { it.selectedUpTo(3) }) return true
            val tab = root.findByLabel(target).firstNotNullOfOrNull { it.clickableUpTo(3) } ?: return true
            lastShortsBackAt = now
            tab.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (now - lastShortsNoticeAt > 4000) {
                lastShortsNoticeAt = now
                app.store.recordAttempt("shorts:${sf.key}", now)
                Toast.makeText(this, tr(R.string.is_blocked, sf.title), Toast.LENGTH_SHORT).show()
            }
            return true
        }
        return false
    }

    /** Metni ya da açıklaması tam olarak [label] olan görünür düğümler (en fazla 1500 düğüm gezilir). */
    private fun AccessibilityNodeInfo.findByLabel(label: String): List<AccessibilityNodeInfo> {
        val out = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(this)
        var visited = 0
        while (queue.isNotEmpty() && visited < 1500) {
            val n = queue.removeFirst()
            visited++
            val t = (n.text ?: n.contentDescription)?.toString()?.trim()
            if (t != null && t.equals(label, ignoreCase = true) && n.isVisibleToUser) out += n
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return out
    }

    private fun AccessibilityNodeInfo.selectedUpTo(levels: Int): Boolean {
        var n: AccessibilityNodeInfo? = this
        repeat(levels + 1) {
            val cur = n ?: return false
            if (cur.isSelected) return true
            n = cur.parent
        }
        return false
    }

    private fun AccessibilityNodeInfo.clickableUpTo(levels: Int): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = this
        repeat(levels + 1) {
            val cur = n ?: return null
            if (cur.isClickable) return cur
            n = cur.parent
        }
        return null
    }

    private fun block(pkg: String, reason: BlockReason?, site: String?) {
        val now = System.currentTimeMillis()
        val key = site?.let { "site:$it" } ?: pkg
        if (key == lastBlockKey && now - lastBlockAt < 1500) return
        val sameAttempt = key == lastBlockKey && now - lastBlockAt < 8000
        lastBlockAt = now
        lastBlockKey = key
        if (!sameAttempt) app.store.recordAttempt(key, now)
        // Önce Ana ekrana basmıyoruz: Android, Ana ekran tuşundan sonraki ~5 sn içinde arka plandan
        // açılan ekranları engeller ve engel ekranı hiç görünmez. Engel ekranı uygulamanın üstünü kapatır.
        // Tarayıcıda engelli sayfadan bir geri git; yoksa tarayıcı her açılışta aynı sayfada kalıp yeniden engellenir.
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
        // Yedek: engel ekranı bir sebeple açılmadıysa uygulama hâlâ öndeyse ana ekrana at.
        handler.postDelayed({
            val top = rootInActiveWindow?.packageName?.toString()
            if (top == pkg && top != packageName) performGlobalAction(GLOBAL_ACTION_HOME)
        }, 1200)
        currentPkg = null
    }

    /** Sıkı modda Odak'ı kapatmaya, kaldırmaya veya saati değiştirmeye giden ekranları geri iter. */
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

        /** Gerçek Ana ekran tuşu; engel ekranından çıkarken alttaki uygulamaya dönülmesini önler. */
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
