package dev.odak

import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.view.accessibility.AccessibilityEvent
import dev.odak.data.FocusSession
import dev.odak.data.OdakState
import dev.odak.data.SmartBreaks
import dev.odak.service.BlockerAccessibilityService
import dev.odak.ui.BlockActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Does the service open the block screen when a blocked app comes to the front? */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BlockerServiceTest {
    private val pkg = "com.instagram.android"

    private fun openedScreen(state: OdakState): String? {
        OdakApp.instance.store.update { state }
        val service = Robolectric.setupService(BlockerAccessibilityService::class.java)
        BlockerAccessibilityService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        @Suppress("DEPRECATION")
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg }
        service.onAccessibilityEvent(event)
        return shadowOf(service).nextStartedActivity?.also {
            assertEquals(BlockActivity::class.java.name, it.component?.className)
        }?.getStringExtra(BlockActivity.EXTRA_KIND)
    }

    /** Uses the app for [minutes] until now, then opens it with smart breaks on. */
    private fun afterUse(minutes: Int): String? {
        val now = System.currentTimeMillis()
        shadowOf(OdakApp.instance.getSystemService(UsageStatsManager::class.java))
            .addEvent(pkg, now - minutes * 60_000L, UsageEvents.Event.ACTIVITY_RESUMED)
        return openedScreen(OdakState(breaks = SmartBreaks(true, mapOf(pkg to 10))))
    }

    @Test fun aLongRunStartsABreak() {
        assertEquals("BREAK", afterUse(16))
        assertEquals(1, OdakApp.instance.store.current.breaks.records.size)
        assertEquals("the start of a break is not an attempt", 0, OdakApp.instance.store.attemptsToday(pkg))
    }

    @Test fun theBreakIsAnnouncedShortlyBefore() {
        assertNull(afterUse(14))
        val shown = shadowOf(OdakApp.instance.getSystemService(NotificationManager::class.java)).allNotifications
        assertEquals(1, shown.count { it.channelId == "breaks" })
    }

    @Test fun aNormalRunIsLeftAlone() {
        assertNull(afterUse(9))
        assertEquals(0, OdakApp.instance.store.current.breaks.records.size)
    }

    private val blocked = OdakState(blockedApps = setOf(pkg))

    @Test fun alwaysBlocksWithoutAFocusSession() = assertEquals("ALWAYS", openedScreen(blocked))

    @Test fun scheduledOnlyLeavesTheAppOpen() = assertNull(openedScreen(blocked.copy(focusApps = setOf(pkg))))

    @Test fun focusBlocksWhenScheduledOnly() {
        val now = System.currentTimeMillis()
        assertEquals("FOCUS", openedScreen(blocked.copy(focusApps = setOf(pkg), focus = FocusSession(now, now + 600_000))))
    }
}
