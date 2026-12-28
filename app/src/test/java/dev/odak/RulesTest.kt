package dev.odak

import dev.odak.core.Rules
import dev.odak.core.UsageToday
import dev.odak.data.AppLimit
import dev.odak.data.BlockKind
import dev.odak.data.FocusSession
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RulesTest {
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // 2026-12-07 bir pazartesi
    private val work = Schedule(name = "İş", startMin = 9 * 60, endMin = 18 * 60, days = 0b0011111)
    private val sleep = Schedule(name = "Uyku", startMin = 23 * 60, endMin = 7 * 60, days = 0b0011111)

    @Test fun workScheduleIsActiveOnWeekdayDaytime() {
        assertEquals(at(2026, 12, 7, 18, 0), Rules.scheduleActiveUntil(work, at(2026, 12, 7, 10, 30)))
    }

    @Test fun workScheduleIsInactiveOnSaturdayAndAfterHours() {
        assertNull(Rules.scheduleActiveUntil(work, at(2026, 12, 12, 10, 0)))
        assertNull(Rules.scheduleActiveUntil(work, at(2026, 12, 7, 18, 0)))
    }

    @Test fun overnightScheduleSpansMidnight() {
        // Cuma 23:30 -> cumartesi 07:00'ye kadar
        assertEquals(at(2026, 12, 12, 7, 0), Rules.scheduleActiveUntil(sleep, at(2026, 12, 11, 23, 30)))
        // Cumartesi 02:00: cuma gecesinin devamı
        assertEquals(at(2026, 12, 12, 7, 0), Rules.scheduleActiveUntil(sleep, at(2026, 12, 12, 2, 0)))
        // Pazartesi 02:00: pazar gecesi seçili değil
        assertNull(Rules.scheduleActiveUntil(sleep, at(2026, 12, 7, 2, 0)))
    }

    @Test fun nextStartFindsTheFollowingWeekday() {
        assertEquals(at(2026, 12, 14, 9, 0), Rules.scheduleNextStart(work, at(2026, 12, 12, 12, 0)))
    }

    @Test fun domainsAreBlockedOnlyWhileBlockingIsActive() {
        val now = at(2026, 12, 7, 10, 0)
        val s = OdakState(blockedSites = listOf("youtube.com"), keywords = listOf("bahis"), focusSites = setOf("youtube.com", "bahis"))
        assertFalse(Rules.domainBlocked(s, "m.youtube.com", now))
        assertTrue(Rules.domainBlocked(s.copy(focusSites = emptySet()), "m.youtube.com", now))
        val focused = s.copy(focus = FocusSession(now - 1000, now + 60_000))
        assertTrue(Rules.domainBlocked(focused, "m.youtube.com", now))
        assertTrue(Rules.domainBlocked(focused, "YouTube.com.", now))
        assertFalse(Rules.domainBlocked(focused, "notyoutube.com", now))
        assertTrue(Rules.domainBlocked(focused, "superbahis123.net", now))
    }

    @Test fun urlKeywordMatchesPath() {
        val now = at(2026, 12, 7, 10, 0)
        val s = OdakState(keywords = listOf("shorts"), schedules = listOf(work), focusSites = setOf("shorts"))
        assertEquals("shorts", Rules.urlBlocked(s, "youtube.com/shorts/abc", now))
        assertNull(Rules.urlBlocked(s, "youtube.com/watch?v=1", now))
    }

    @Test fun appIsBlockedByScheduleUnlessAllowed() {
        val now = at(2026, 12, 7, 10, 0)
        val s = OdakState(blockedApps = setOf("com.instagram.android"), schedules = listOf(work))
        assertNotNull(Rules.appReason(s, "com.instagram.android", now, null))
        assertNull(Rules.appReason(s, "com.whatsapp", now, null))
        val allowed = s.copy(allowances = mapOf("com.instagram.android" to now + 60_000))
        assertNull(Rules.appReason(allowed, "com.instagram.android", now, null))
    }

    @Test fun strictLocksOnlyWhileActiveAndNotPaused() {
        val now = at(2026, 12, 7, 10, 0)
        val s = OdakState(schedules = listOf(work), strict = OdakState().strict.copy(enabled = true))
        assertTrue(Rules.strictLocked(s, now))
        assertFalse(Rules.strictLocked(s, at(2026, 12, 7, 20, 0)))
        assertFalse(Rules.strictLocked(s.copy(strictPausedUntil = now + 1), now))
    }

    @Test fun shortsFollowTheAlwaysSwitch() {
        val now = at(2026, 12, 7, 20, 0)
        val yt = dev.odak.core.ShortForm.YOUTUBE_SHORTS
        val s = OdakState(shortsBlocked = setOf("youtube"))
        assertTrue(Rules.shortsBlocked(s, yt, now))
        assertFalse(Rules.shortsBlocked(s, dev.odak.core.ShortForm.INSTAGRAM_REELS, now))
        val focusOnly = s.copy(focusShorts = setOf("youtube"), schedules = listOf(work))
        assertFalse(Rules.shortsBlocked(focusOnly, yt, now))
        assertTrue(Rules.shortsBlocked(focusOnly, yt, at(2026, 12, 7, 10, 0)))
        assertEquals(listOf(yt), dev.odak.core.ShortForm.forPackage("com.google.android.youtube"))
    }

    @Test fun domainNormalization() {
        assertEquals("youtube.com", Rules.normalizeDomain("https://www.YouTube.com/watch?v=x"))
        assertNull(Rules.normalizeDomain("not a domain"))
    }

    @Test fun blockedAppFollowsTheAlwaysSwitch() {
        val saturday = at(2026, 12, 12, 10, 0)
        val s = OdakState(blockedApps = setOf("com.instagram.android"), schedules = listOf(work))
        assertEquals(BlockKind.ALWAYS, Rules.appReason(s, "com.instagram.android", saturday, null)?.kind)
        assertNull(Rules.appReason(s.copy(focusApps = setOf("com.instagram.android")), "com.instagram.android", saturday, null))
    }

    @Test fun theTwoSiteListsAreIndependent() {
        val evening = at(2026, 12, 7, 20, 0)
        val s = OdakState(blockedSites = listOf("a.com", "b.com"), focusSites = setOf("b.com"), schedules = listOf(work))
        assertTrue(Rules.domainBlocked(s, "a.com", evening))
        assertFalse(Rules.domainBlocked(s, "b.com", evening))
        assertTrue(Rules.domainBlocked(s, "b.com", at(2026, 12, 7, 10, 0)))
    }

    @Test fun hourlyOpenLimitBlocksUntilTheOldestOpenLeavesTheHour() {
        val now = at(2026, 12, 7, 10, 0)
        val pkg = "com.twitter.android"
        val s = OdakState(limits = mapOf(pkg to AppLimit(pkg, opensPerHour = 3)))
        val starts = listOf(now - 50 * 60_000L, now - 30 * 60_000L, now - 10 * 60_000L)
        val usage = UsageToday(emptyMap(), mapOf(pkg to 4), mapOf(pkg to starts + (now - 1_000)))
        val r = Rules.appReason(s, pkg, now, usage)
        assertEquals(BlockKind.LIMIT_HOURLY, r?.kind)
        assertEquals(now + 10 * 60_000L, r?.until)
        val two = UsageToday(emptyMap(), mapOf(pkg to 3), mapOf(pkg to starts.drop(1) + (now - 1_000)))
        assertNull(Rules.appReason(s, pkg, now, two))
    }
}
