package dev.odak.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.odak.R
import dev.odak.core.ShortForm
import dev.odak.tr

/**
 * Sekmeli akışları ve video sayfalayıcısını izler (X). Bu uygulamalar Compose ile yazıldığı için aranan
 * yerler kimlikle bulunamıyor, ekran ağacı geziliyor; tek gezişte hepsi toplanır ve bulunan sekmeler saklanır.
 */
class FeedGuard(
    private val service: AccessibilityService,
    private val handler: Handler,
    private val isBlocked: (ShortForm, Long) -> Boolean,
    private val onBlocked: (ShortForm, String) -> Unit,
) {
    private val curtain = FeedCurtain(service)
    private val tabSwitch = TabSwitch()
    private val swipe = SwipeMeter()
    private var pkg: String? = null
    private var tuned = false
    private var pending = false
    private var lastStepAt = 0L
    private var fastUntil = 0L
    private var backAt = 0L
    private var tabs: Tabs? = null
    private var pagerFirst: String? = null
    private var pagerSince = 0L

    private class Tabs(val blocked: AccessibilityNodeInfo, val target: AccessibilityNodeInfo)
    private class Screen(val tabs: Tabs?, val pager: Boolean, val handles: String)

    private val step = Runnable {
        pending = false
        look()
        lastStepAt = System.currentTimeMillis()
    }

    private fun active(p: String, now: Long) =
        ShortForm.forPackage(p).filter { (it.tabTexts.isNotEmpty() || it.pagerTag != null) && isBlocked(it, now) }

    fun onEvent(p: String, event: AccessibilityEvent) {
        val now = System.currentTimeMillis()
        if (active(p, now).isEmpty()) {
            // Klavye gibi pencereler buraya hiç gelmez; başka bir uygulama açıldıysa izlemeyi bırak.
            if (pkg != null && (p == pkg || event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) stop()
            return
        }
        pkg = p
        tune(true)
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            onScroll(event, now)
            return
        }
        // Ekran yeni açıldı: sekmeler çizilene kadar sık bak.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) fastUntil = now + FAST_MS
        schedule(now)
    }

    fun stop() {
        handler.removeCallbacks(step)
        pending = false
        pkg = null
        tabs = null
        pagerFirst = null
        swipe.reset()
        curtain.hide()
        tune(false)
    }

    /** Bekleyen bakış varken gelen olaylar kaybolmaz: bakış her zaman son olaydan sonra yapılır. */
    private fun schedule(now: Long) {
        if (pending) return
        pending = true
        val gap = if (now < fastUntil || curtain.isUp) FAST_GAP_MS else GAP_MS
        handler.postDelayed(step, (lastStepAt + gap - now).coerceIn(0, gap))
    }

    private fun look() {
        val p = pkg ?: return
        val now = System.currentTimeMillis()
        val root = service.rootInActiveWindow
        if (root == null || root.packageName?.toString() != p) {
            curtain.hide()
            if (now < fastUntil) schedule(now)
            return
        }
        val forms = active(p, now)
        if (forms.isEmpty()) return stop()
        val tabForm = forms.firstOrNull { it.tabTexts.isNotEmpty() }
        val pagerForm = forms.firstOrNull { it.pagerTag != null }

        val known = tabs?.takeIf { it.blocked.refresh() && it.blocked.isVisibleToUser && it.target.refresh() }
        val screen = if (known != null) Screen(known, false, "") else scan(root, tabForm, pagerForm)
        tabs = screen.tabs
        if (tabForm != null) checkTabs(tabForm, screen.tabs, now)
        if (pagerForm != null && screen.tabs == null) checkPager(pagerForm, screen, now)
        if (screen.tabs == null && !screen.pager && now < fastUntil) schedule(now)
    }

    private fun checkTabs(sf: ShortForm, found: Tabs?, now: Long) {
        val s = tabSwitch.step(found?.blocked?.selectedUpTo(3), now)
        if (s.click && found != null) {
            found.target.clickableUpTo(3)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            onBlocked(sf, tr(R.string.is_blocked, sf.title))
        }
        if (s.cover && found != null) {
            val box = Rect()
            found.blocked.getBoundsInScreen(box)
            found.target.clickableUpTo(3)?.let { val b = Rect(); it.getBoundsInScreen(b); box.bottom = maxOf(box.bottom, b.bottom) }
            curtain.show(box.bottom, tr(R.string.is_blocked, sf.title))
        } else {
            curtain.hide()
        }
        if (s.again) schedule(now)
    }

    /** İlk açılan videoyu paylaşanı hatırlar; kaydırma olayı gelmese bile paylaşan değişince oynatıcıdan çıkar. */
    private fun checkPager(sf: ShortForm, screen: Screen, now: Long) {
        if (!screen.pager) {
            pagerFirst = null
            return
        }
        if (screen.handles.isEmpty()) return
        val first = pagerFirst
        // Açılış animasyonu sürerken ekran değişebilir: ilk saniyede gördüğümüzü "ilk video" say.
        if (first == null || now - pagerSince < OPENING_MS) {
            if (first == null) {
                pagerSince = now
                swipe.reset()
            }
            pagerFirst = screen.handles
            return
        }
        if (screen.handles != first) leaveVideo(sf, now)
    }

    /** Sıradaki videonun gelmesini beklemeden, sayfalayıcı kaymaya başlayınca çık. */
    private fun onScroll(event: AccessibilityEvent, now: Long) {
        if (pagerFirst == null || now - pagerSince < OPENING_MS) return
        val sf = active(pkg ?: return, now).firstOrNull { it.pagerTag != null } ?: return
        val source = event.source ?: return
        if (source.viewIdResourceName != sf.pagerTag) return
        val box = Rect()
        source.getBoundsInScreen(box)
        if (swipe.add(event.scrollDeltaY, box.height(), now)) leaveVideo(sf, now)
    }

    private fun leaveVideo(sf: ShortForm, now: Long) {
        pagerFirst = null
        if (now - backAt < BACK_GAP_MS) return
        backAt = now
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        onBlocked(sf, tr(R.string.scrolling_is_off_only_the_video))
    }

    /** Ağacı bir kez gezer; sekmelerin ikisi de bulununca durur. */
    private fun scan(root: AccessibilityNodeInfo, tabForm: ShortForm?, pagerForm: ShortForm?): Screen {
        val pairs = tabForm?.tabTexts.orEmpty()
        val blocked = arrayOfNulls<AccessibilityNodeInfo>(pairs.size)
        val target = arrayOfNulls<AccessibilityNodeInfo>(pairs.size)
        var pager = false
        val handles = sortedSetOf<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < MAX_NODES) {
            val n = queue.removeFirst()
            visited++
            val text = (n.text ?: n.contentDescription)?.toString()?.trim()
            if (text != null && n.isVisibleToUser) {
                pairs.forEachIndexed { i, (b, t) ->
                    if (text.equals(b, ignoreCase = true) && (blocked[i] == null || n.selectedUpTo(3))) blocked[i] = n
                    if (text.equals(t, ignoreCase = true)) target[i] = n
                    val from = blocked[i]
                    val to = target[i]
                    if (from != null && to != null) return Screen(Tabs(from, to), false, "")
                }
                if (text.length > 1 && text.startsWith("@") && ' ' !in text) handles += text
            }
            if (pagerForm != null && n.viewIdResourceName == pagerForm.pagerTag && n.isVisibleToUser) pager = true
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        return Screen(null, pager, handles.joinToString(" "))
    }

    /** İzlenen uygulama öndeyken olayları daha çabuk iste ve kaydırmaları da al; çıkınca eski haline döndür. */
    private fun tune(on: Boolean) {
        if (tuned == on) return
        val info = service.serviceInfo ?: return
        tuned = on
        info.notificationTimeout = if (on) FAST_TIMEOUT_MS else SLOW_TIMEOUT_MS
        info.eventTypes = if (on) info.eventTypes or AccessibilityEvent.TYPE_VIEW_SCROLLED
        else info.eventTypes and AccessibilityEvent.TYPE_VIEW_SCROLLED.inv()
        service.serviceInfo = info
    }

    private fun AccessibilityNodeInfo.selectedUpTo(levels: Int): Boolean = upTo(levels) { it.isSelected } != null

    private fun AccessibilityNodeInfo.clickableUpTo(levels: Int): AccessibilityNodeInfo? = upTo(levels) { it.isClickable }

    private inline fun AccessibilityNodeInfo.upTo(levels: Int, test: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = this
        repeat(levels + 1) {
            val cur = n ?: return null
            if (test(cur)) return cur
            n = cur.parent
        }
        return null
    }

    private companion object {
        const val FAST_MS = 3000L
        const val FAST_GAP_MS = 80L
        const val GAP_MS = 300L
        const val OPENING_MS = 1000L
        const val BACK_GAP_MS = 1200L
        const val MAX_NODES = 1500
        const val FAST_TIMEOUT_MS = 30L
        /** accessibility_service_config.xml içindeki değer. */
        const val SLOW_TIMEOUT_MS = 150L
    }
}
