package dev.odak

import dev.odak.core.Edition
import dev.odak.core.ShortForm
import dev.odak.service.SwipeMeter
import dev.odak.service.TabSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Decisions of the feed curtain and of video scrolling. */
class FeedRulesTest {
    private val t = 1_000_000L

    @Test fun xFeedsAreOfferedOnlyWhereTheEditionHasThem() {
        assertEquals(Edition.X_FEEDS, ShortForm.all.any { it.app == "X" })
        assertEquals(Edition.X_FEEDS, ShortForm.forPackage("com.twitter.android").isNotEmpty())
        assertEquals(Edition.X_FEEDS, ShortForm.byKey("x_for_you") != null)
    }

    @Test fun curtainStaysUntilTheOtherTabHasSettled() {
        val tab = TabSwitch()
        assertEquals(TabSwitch.Step(click = true, cover = true, again = true), tab.step(true, t))
        assertFalse("no second tap right away", tab.step(true, t + 80).click)
        assertTrue(tab.step(false, t + 160).cover)
        assertTrue(tab.step(false, t + 300).cover)
        assertEquals(TabSwitch.Step(click = false, cover = false, again = false), tab.step(false, t + 160 + TabSwitch.SETTLE_MS))
        assertTrue("again if the user goes back", tab.step(true, t + 2000).let { it.click && it.cover })
    }

    @Test fun curtainNeverStaysLongerThanTheLimit() {
        val tab = TabSwitch()
        tab.step(true, t)
        assertTrue("tap again if the first one did not work", tab.step(true, t + TabSwitch.CLICK_GAP_MS).click)
        val late = tab.step(true, t + TabSwitch.MAX_COVER_MS)
        assertFalse(late.cover)
        assertFalse("no more looks once the curtain is gone", late.again)
        assertFalse("the next event must not bring it back", tab.step(true, t + TabSwitch.MAX_COVER_MS + 500).cover)
    }

    @Test fun curtainIsGoneWhenTheTabsAreNotOnScreen() {
        val tab = TabSwitch()
        tab.step(true, t)
        assertFalse(tab.step(null, t + 80).cover)
        assertFalse("not shown on another screen", tab.step(false, t + 160).cover)
    }

    @Test fun aSmallDragIsNotASwipe() {
        val swipe = SwipeMeter()
        assertFalse(swipe.moveTo(6000, 2000, t))
        assertFalse(swipe.moveTo(6300, 2000, t + 100))
        assertFalse("let go", swipe.moveTo(6000, 2000, t + 200))
        assertTrue(swipe.moveTo(6500, 2000, t + 300))
        assertFalse("a new move starts from zero", swipe.moveTo(6900, 2000, t + 400))
        assertFalse("the old position is forgotten after a pause", swipe.moveTo(8000, 2000, t + 5000))
        assertTrue("upwards counts too", swipe.moveTo(7500, 2000, t + 5100))
    }
}
