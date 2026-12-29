package dev.odak

import dev.odak.core.Actions
import dev.odak.core.Breaks
import dev.odak.core.InsightKind
import dev.odak.core.Period
import dev.odak.core.Rules
import dev.odak.core.Run
import dev.odak.core.Stats
import dev.odak.core.UsageSession
import dev.odak.data.BlockKind
import dev.odak.data.BreakRecord
import dev.odak.data.DaySummary
import dev.odak.data.EMPTY_HOURS
import dev.odak.data.FocusSession
import dev.odak.data.OdakState
import dev.odak.data.SmartBreaks
import dev.odak.data.Store
import dev.odak.data.StrictConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** When a smart break starts, how long it lasts and what ends or loosens it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en")
class BreaksTest {
    private val x = "com.twitter.android"
    private val min = 60_000L
    private val store get() = OdakApp.instance.store
    private val actions get() = Actions(store)
    private val on = OdakState(breaks = SmartBreaks(true, mapOf(x to 10)))
    /** Noon, so the breaks of a test stay on one day. */
    private val noon = LocalDate.now().atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun use(from: Int, to: Int) = UsageSession(x, noon + from * min, noon + to * min)
    private fun run(ms: Long, now: Long) = Run(now - ms, now, ms)

    @Test fun theLimitIsOneAndAHalfTimesTheUsualRunWithinBounds() {
        assertEquals(listOf(15, 10, 15, 21, 30), listOf(0, 4, 10, 14, 45).map { Breaks.limitMinutes(it) })
    }

    @Test fun shortGapsKeepTheRunAndDoNotCountAsUse() {
        assertEquals(listOf(9 * min, 5 * min), Breaks.runs(listOf(use(0, 5), use(7, 11), use(14, 19))).map { it.ms })
    }

    @Test fun theUsualRunIsTheMedianWithoutQuickLooks() {
        val runs = listOf(2, 9, 60, 8, 10).map { run(it * min, noon) }
        assertEquals(9, Breaks.usualMinutes(runs + List(20) { run(5_000, noon) }))
        assertEquals("too little data", 0, Breaks.usualMinutes(runs.drop(1)))
    }

    /** Trying to open the app every two minutes during a break must not carry the old run over it. */
    @Test fun tryingDuringTheBreakDoesNotStartTheNextOneAtOnce() {
        val sessions = listOf(use(0, 15)) + (17..24 step 2).map { UsageSession(x, noon + it * min, noon + it * min + 1_000) } + use(25, 27)
        assertEquals(2 * min, Breaks.currentRun(sessions, noon + 27 * min, since = noon + 25 * min)!!.ms)
        assertNull("the app was left long ago", Breaks.currentRun(sessions, noon + 40 * min, 0))
    }

    @Test fun theBreakStartsAtTheLimitAndGetsLongerOnTheSameDay() {
        store.update { on }
        assertNull(actions.startBreakIfDue(x, run(14 * min, noon), noon))
        val lengths = (0..3).map { i ->
            val t = noon + i * 60 * min
            val r = actions.startBreakIfDue(x, run(15 * min, t), t)!!
            assertEquals(BlockKind.BREAK, r.kind)
            (r.until!! - t) / min
        }
        assertEquals(listOf(10L, 20L, 40L, 40L), lengths)
        assertEquals("a new day starts over", 10, Breaks.lengthMinutes(store.current, x, noon + 24 * 60 * min))
    }

    @Test fun theAppIsClosedOnlyDuringTheBreak() {
        val s = on.copy(breaks = on.breaks.copy(records = listOf(BreakRecord(x, noon, noon + 10 * min, 15, 10))))
        assertEquals(BlockKind.BREAK, Rules.appReason(s, x, noon + min, null)?.kind)
        assertNull(Rules.appReason(s, x, noon + 10 * min, null))
        assertNull(Rules.appReason(s, "other", noon + min, null))
        assertNull(Rules.appReason(s.copy(breaks = s.breaks.copy(enabled = false)), x, noon + min, null))
    }

    @Test fun fiveMoreMinutesPutsTheBreakOffOnceADay() {
        val now = System.currentTimeMillis()
        store.update { on.copy(breaks = on.breaks.copy(records = listOf(BreakRecord(x, now - min, now + 9 * min, 15, 10)))) }
        assertTrue(actions.takeExtra(x))
        assertNull(Rules.appReason(store.current, x, now, null))
        assertNull(actions.startBreakIfDue(x, run(16 * min, now + min), now + min))
        assertFalse(actions.takeExtra(x))
        // The run was cut by the time on the block screen; the break comes back anyway, and is not a second one.
        val later = now + 6 * min
        val r = actions.startBreakIfDue(x, run(5 * min + 30_000, later), later)!!
        assertEquals(10L, (r.until!! - later) / min)
    }

    @Test fun strictModeLocksTheRuleAndTheExtraTime() {
        val now = System.currentTimeMillis()
        val s = on.copy(strict = StrictConfig(enabled = true), focus = FocusSession(now, now + 60 * min))
        store.update { s }
        assertFalse(actions.setBreaksEnabled(false))
        assertFalse(actions.setBreakApp(x, false))
        assertFalse(actions.takeExtra(x))
        assertEquals(s, store.current)
        assertTrue(actions.setBreakApp("other", true, 8))
    }

    @Test fun learningKeepsWhatIsKnownWithoutNewData() {
        store.update { on.copy(breaks = on.breaks.copy(apps = mapOf(x to 10, "b" to 7))) }
        val sessions = (0 until 6).map { use(it * 30, it * 30 + 12) }
        actions.learnHabits(Breaks.habits(sessions, noon + 200 * min))
        assertEquals(mapOf(x to 12, "b" to 7), store.current.breaks.apps)
        assertEquals(0, Breaks.habits(sessions, noon + 200 * min).getValue(x).weekBreaks)
    }

    @Test fun breaksSurviveSaving() {
        val s = on.copy(breaks = on.breaks.copy(extras = mapOf(x to noon), records = listOf(BreakRecord(x, noon, noon + min, 15, 10))))
        assertEquals(s.breaks, Store.fromJson(Store.toJson(s)).breaks)
        assertEquals(SmartBreaks(), Store.fromJson(org.json.JSONObject()).breaks)
    }

    @Test fun theInsightTellsWhetherTheAppWasOpenedRightAfter() {
        val records = listOf(BreakRecord(x, noon, noon + 10 * min, 15, 10), BreakRecord(x, noon + 60 * min, noon + 80 * min, 15, 10))
        val s = on.copy(breaks = on.breaks.copy(records = records))
        fun day(vararg starts: Int) = listOf(DaySummary(LocalDate.now(), emptyMap(), EMPTY_HOURS, 0, -1, 0, -1, null, 0, 0, starts.map { x to it }))
        // 12:15 is within 10 minutes of the first end (12:10); 12:05 is an attempt during the break.
        val i = Stats.breakInsight(Period.WEEK, s, day(12 * 60 + 5, 12 * 60 + 15), noon + 300 * min)!!
        assertEquals("You took 2 breaks in the last 7 days", i.title)
        assertEquals("Finished breaks: 2. Times you did not go right back: 1.", i.text)
        assertEquals(InsightKind.INFO, Stats.breakInsight(Period.WEEK, s, day(12 * 60 + 15, 13 * 60 + 25), noon + 300 * min)!!.kind)
        assertNotNull(Stats.breakInsight(Period.DAY, s, day(), noon + min))
        assertNull(Stats.breakInsight(Period.WEEK, on, day(), noon))
    }
}
