package dev.odak

import dev.odak.core.Actions
import dev.odak.core.Morning
import dev.odak.core.Rules
import dev.odak.core.UsageSession
import dev.odak.data.BlockKind
import dev.odak.data.MorningFocus
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import dev.odak.data.Store
import dev.odak.data.StrictConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** When the morning focus starts, what it blocks and which bedtime is suggested. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class MorningTest {
    private val x = "com.twitter.android"
    private val hour = 3_600_000L
    private val store get() = OdakApp.instance.store
    private val actions get() = Actions(store)
    private val on = MorningFocus(enabled = true)

    private fun ms(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    /** Wednesday, 2 December 2026. */
    private fun at(h: Int, m: Int = 0, day: Int = 2) = ms(LocalDate.of(2026, 12, day).atTime(h, m))

    @Test fun startsAtTheFirstUseAfterSleepOnceADay() {
        assertTrue(Morning.shouldStart(on, at(0, 30), at(7)))
        assertFalse("off", Morning.shouldStart(on.copy(enabled = false), at(0, 30), at(7)))
        assertFalse("last use unknown", Morning.shouldStart(on, 0, at(7)))
        assertFalse("only a short pause", Morning.shouldStart(on, at(5), at(7)))
        assertFalse("already started today", Morning.shouldStart(on.copy(startedAt = at(6)), at(6, 30), at(10)))
        assertTrue("started yesterday", Morning.shouldStart(on.copy(startedAt = at(7, day = 1)), at(0, 30), at(7)))
    }

    @Test fun startsOnlyInTheChosenHoursAndDays() {
        assertFalse("too early", Morning.shouldStart(on, at(1), at(4, 59)))
        assertTrue(Morning.shouldStart(on, at(1), at(5)))
        assertFalse("the end is not included", Morning.shouldStart(on, at(1), at(12)))
        assertFalse("Saturday", Morning.shouldStart(on, at(1, day = 5), at(8, day = 5)))
        assertTrue(Morning.shouldStart(on.copy(days = 0b1111111), at(1, day = 5), at(8, day = 5)))
    }

    @Test fun blocksTheFocusListUntilItEnds() {
        store.update { OdakState(blockedApps = setOf(x, "a"), focusApps = setOf(x), morning = on) }
        assertTrue(actions.startMorningIfDue(at(0, 30), at(7)))
        val s = store.current
        val reason = Rules.appReason(s, x, at(7, 5), null)!!
        assertEquals(BlockKind.MORNING to at(7, 15), reason.kind to reason.until)
        assertNull(Rules.appReason(s, x, at(7, 15), null))
        assertEquals("an app that is always blocked keeps its own reason", BlockKind.ALWAYS, Rules.appReason(s, "a", at(7, 5), null)!!.kind)
        assertEquals(at(7, 15), Rules.blockEndsAt(s, at(7, 5)))
        assertTrue("it is not a focus session of the user", s.focus == null && s.focusHistory.isEmpty())
    }

    /** Woken by a schedule that ends later, the block screen must show that later end. */
    @Test fun theLaterEndWins() {
        val s = OdakState(blockedApps = setOf(x), focusApps = setOf(x), morning = on.copy(startedAt = at(7), endAt = at(7, 15)))
        fun kind(end: Int) = Rules.appReason(s.copy(schedules = listOf(Schedule("s", "Sleep", 23 * 60, end, 127))), x, at(7, 5), null)!!.kind
        assertEquals(BlockKind.SCHEDULE, kind(8 * 60))
        assertEquals(BlockKind.MORNING, kind(7 * 60 + 10))
    }

    @Test fun strictModeKeepsItUntilTheEnd() {
        val now = System.currentTimeMillis()
        val running = OdakState(morning = on.copy(startedAt = now - 60_000, endAt = now + hour))
        store.update { running.copy(strict = StrictConfig(enabled = true)) }
        assertFalse(actions.endMorning())
        assertFalse(actions.updateMorning { it.copy(enabled = false) })
        store.update { running }
        assertTrue(actions.endMorning())
        assertNull(Morning.activeUntil(store.current, System.currentTimeMillis()))
        assertFalse("ended for today", Morning.shouldStart(store.current.morning, now - 5 * hour, now))
    }

    @Test fun isSavedWithTheOtherSettings() {
        val s = OdakState(morning = MorningFocus(true, 20, 360, 600, 3, 11, 12, 13))
        assertEquals(s.morning, Store.fromJson(Store.toJson(s)).morning)
        assertEquals(MorningFocus(), Store.fromJson(org.json.JSONObject()).morning)
    }

    /** Uses the phone from 18:00 until [end] and again at 08:00, on the evening of [day]. */
    private fun night(day: Int, end: LocalDateTime) = listOf(
        UsageSession(x, at(18, day = day), ms(end)), UsageSession(x, at(8, day = day + 1), at(8, 5, day = day + 1)))

    private fun late(day: Int, h: Int, m: Int) = LocalDate.of(2026, 12, if (h < 12) day + 1 else day).atTime(h, m)

    @Test fun theBedtimeIsTheMedianAcrossMidnight() {
        val nights = night(1, late(1, 23, 40)) + night(2, late(2, 0, 42)) + night(3, late(3, 1, 30))
        assertEquals(42, Morning.usualBedtime(nights))
        assertEquals(10, Morning.bedtimeStart(42))
        assertEquals("the start can fall before midnight", 23 * 60 + 40, Morning.bedtimeStart(15))
        assertNull("too few nights", Morning.usualBedtime(nights.drop(2)))
    }

    /** An evening out and the night going on now must not count as bedtimes. */
    @Test fun otherPausesAreNotBedtimes() {
        val evening = listOf(UsageSession(x, at(19), at(20, 10)), UsageSession(x, at(23, 30), at(23, 50)), UsageSession(x, at(8, day = 3), at(8, 5, day = 3)))
        val nights = evening + night(3, late(3, 23, 50)) + night(4, late(4, 23, 50)) + UsageSession(x, at(21, day = 5), at(21, 5, day = 5))
        assertEquals(23 * 60 + 50, Morning.usualBedtime(nights))
    }

    @Test fun noSuggestionWhenTheNightIsCovered() {
        fun covered(from: Int, to: Int) = Morning.nightCovered(OdakState(schedules = listOf(Schedule("s", "s", from, to, 127))), 10)
        assertTrue(covered(23 * 60, 7 * 60))
        assertTrue("the accepted suggestion", covered(10, 7 * 60))
        assertFalse(covered(9 * 60, 18 * 60))
    }
}
