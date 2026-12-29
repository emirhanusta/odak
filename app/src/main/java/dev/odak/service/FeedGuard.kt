package dev.odak.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.odak.R
import dev.odak.core.ShortForm
import dev.odak.tr

/**
 * Watches feeds with tabs and the video pager (X). These apps are written in Compose, so the places we look for
 * cannot be found by id and the screen tree is walked; one walk collects everything and the tabs found are kept.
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

    /** Writes only when switched on by hand on the phone: adb shell setprop log.tag.OdakFeed DEBUG */
    private inline fun log(text: () -> String) {
        if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, text())
    }

    private fun active(p: String, now: Long) =
        ShortForm.forPackage(p).filter { (it.tabTexts.isNotEmpty() || it.pagerTag != null) && isBlocked(it, now) }

    fun onEvent(p: String, event: AccessibilityEvent) {
        val now = System.currentTimeMillis()
        if (active(p, now).isEmpty()) {
            // Windows such as the keyboard never get here; if another app has opened, stop watching.
            if (pkg != null && (p == pkg || event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)) stop()
            return
        }
        pkg = p
        tune(true)
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            log { "scroll x=${event.scrollX}/${event.maxScrollX} y=${event.scrollY}/${event.maxScrollY}" }
            // A sideways move between the tabs has started: do not wait for the next look.
            if (event.maxScrollX > 0 && tabs != null) lookNow() else onScroll(event, now)
            return
        }
        // The screen has just opened: look often until the tabs are drawn.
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

    /** Events that arrive while a look is pending are not lost: a look always runs after the last event. */
    private fun schedule(now: Long) {
        if (pending) return
        pending = true
        val gap = if (now < fastUntil || curtain.isUp) FAST_GAP_MS else if (tabs != null) KNOWN_GAP_MS else if (pagerFirst != null) PAGER_GAP_MS else GAP_MS
        handler.postDelayed(step, (lastStepAt + gap - now).coerceIn(0, gap))
    }

    private fun lookNow() {
        handler.removeCallbacks(step)
        pending = true
        handler.post(step)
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

        val known = tabs?.takeIf { it.blocked.refresh() && it.blocked.isVisibleToUser }
        val screen = if (known != null) Screen(known, false, "") else scan(root, tabForm, pagerForm)
        tabs = screen.tabs
        log { "look ${System.currentTimeMillis() - now} ms cached=${known != null} tabs=${screen.tabs != null} selected=${screen.tabs?.blocked?.selectedUpTo(3)} pager=${screen.pager}" }
        if (tabForm != null) checkTabs(tabForm, screen.tabs, now)
        if (pagerForm != null && screen.tabs == null) checkPager(pagerForm, screen, now)
        if (screen.tabs == null && !screen.pager && now < fastUntil) schedule(now)
    }

    private fun checkTabs(sf: ShortForm, found: Tabs?, now: Long) {
        val s = tabSwitch.step(found?.blocked?.selectedUpTo(3), now)
        log { "tab $s" }
        // Curtain first, tap second, so the feed is not visible in between either.
        if (s.cover && found != null) {
            val box = Rect()
            found.blocked.getBoundsInScreen(box)
            found.target.clickableUpTo(3)?.let { val b = Rect(); it.getBoundsInScreen(b); box.bottom = maxOf(box.bottom, b.bottom) }
            curtain.show(box.bottom, tr(R.string.is_blocked, sf.title))
        } else {
            curtain.hide()
        }
        if (s.click && found != null) {
            // The curtain is drawn only after this work ends; hold the tap for a frame and the record until it has settled.
            handler.postDelayed({
                // If the tab has changed meanwhile, do not tap again: tapping the open tab scrolls its feed to the top.
                if (!found.blocked.refresh() || !found.blocked.selectedUpTo(3)) return@postDelayed
                found.target.clickableUpTo(3)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                log { "clicked" }
            }, FRAME_MS)
            handler.postDelayed({ onBlocked(sf, tr(R.string.is_blocked, sf.title)) }, NOTICE_MS)
        }
        if (s.again) schedule(now)
    }

    /** Remembers who posted the first video; leaves the player when the poster changes even without a scroll event. */
    private fun checkPager(sf: ShortForm, screen: Screen, now: Long) {
        if (!screen.pager) {
            pagerFirst = null
            return
        }
        if (screen.handles.isEmpty()) return
        val first = pagerFirst
        // The screen can change during the opening animation: what we see in the first second is the "first video".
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

    /** Leave as soon as the pager starts to move, without waiting for the next video. */
    private fun onScroll(event: AccessibilityEvent, now: Long) {
        if (pagerFirst == null || now - pagerSince < OPENING_MS) return
        val sf = active(pkg ?: return, now).firstOrNull { it.pagerTag != null } ?: return
        val source = event.source ?: return
        val box = Rect()
        source.getBoundsInScreen(box)
        // The pager itself has no tag; its length is an exact multiple of the page height, unlike the list of replies.
        if (box.height() <= 0 || event.maxScrollY < box.height() || event.maxScrollY % box.height() != 0) return
        if (swipe.moveTo(event.scrollY, box.height(), now)) leaveVideo(sf, now)
    }

    private fun leaveVideo(sf: ShortForm, now: Long) {
        pagerFirst = null
        if (now - backAt < BACK_GAP_MS) return
        backAt = now
        log { "back" }
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        onBlocked(sf, tr(R.string.scrolling_is_off_only_the_video))
    }

    /** Walks the tree once; stops when both tabs are found. */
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

    /** While the watched app is in front, ask for events sooner and include scrolls; restore the settings on leaving. */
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
        const val TAG = "OdakFeed"
        const val FAST_MS = 3000L
        const val FAST_GAP_MS = 80L
        const val GAP_MS = 300L
        /** Once the tabs are known a look is cheap, so it runs more often. */
        const val KNOWN_GAP_MS = 120L
        /** In a video the scroll event is the main signal; walk the tree rarely so the event does not have to wait. */
        const val PAGER_GAP_MS = 600L
        const val FRAME_MS = 20L
        const val NOTICE_MS = 400L
        const val OPENING_MS = 1000L
        const val BACK_GAP_MS = 1200L
        const val MAX_NODES = 1500
        const val FAST_TIMEOUT_MS = 0L
        /** The value in accessibility_service_config.xml. */
        const val SLOW_TIMEOUT_MS = 150L
    }
}
