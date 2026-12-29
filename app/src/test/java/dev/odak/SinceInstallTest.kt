package dev.odak

import dev.odak.core.SinceInstall
import dev.odak.data.AppDay
import dev.odak.data.DaySummary
import dev.odak.data.EMPTY_HOURS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], qualifiers = "tr")
class SinceInstallTest {
    private val installed = LocalDate.of(2026, 12, 10)
    private val min = 60_000L

    private fun day(offset: Int, vararg apps: Pair<String, Int>) = DaySummary(
        date = installed.plusDays(offset.toLong()),
        apps = apps.associate { (p, m) -> p to AppDay(m * min, 1) },
        hourly = EMPTY_HOURS, unlocks = 0, firstUseMin = -1, firstHalfHourMs = 0, lastUseMin = -1,
        longestPkg = null, longestMs = 0, longestStart = 0, starts = emptyList(),
    )

    @Test fun comparesFullDaysOnly() {
        val r = SinceInstall.build(installed, installed.plusDays(4), listOf(
            day(-4), day(-3, "a" to 10), day(-2, "a" to 200), day(-1, "a" to 200),
            day(0, "a" to 900), day(1, "a" to 100), day(2, "a" to 100), day(3), day(4, "a" to 900),
        ))!!
        assertEquals(200 * min, r.beforeMs)
        assertEquals(100 * min, r.afterMs)
        assertEquals(-50, r.change)
        assertEquals(2, r.beforeDays)
        assertEquals(2, r.afterDays)
    }

    @Test fun showsTheLastWeeksAfterTheBaseline() {
        val r = SinceInstall.build(installed, installed.plusDays(50),
            listOf(day(-1, "a" to 300)) + (1..49).map { day(it, "a" to (it - 1) / 7 + 1) })!!
        assertEquals(listOf("Önce", "3. hf", "4. hf", "5. hf", "6. hf", "7. hf"), r.bars.map { it.label })
        assertEquals(listOf(300, 3, 4, 5, 6, 7).map { it * min }, r.bars.map { it.ms })
    }

    @Test fun listsTheAppsThatChangedMost() {
        val r = SinceInstall.build(installed, installed.plusDays(2), listOf(
            day(-1, "a" to 100, "b" to 60, "c" to 30), day(1, "a" to 20, "b" to 58, "d" to 40)))!!
        assertEquals(listOf("a", "d", "c"), r.apps.map { it.pkg })
        assertEquals(listOf(-80, null, -100), r.apps.map { it.change })
    }

    @Test fun needsAFullDayOnBothSides() {
        assertNull(SinceInstall.build(installed, installed.plusDays(3), listOf(day(1, "a" to 5))))
        assertNull(SinceInstall.build(installed, installed.plusDays(1), listOf(day(-1, "a" to 5), day(0, "a" to 5), day(1, "a" to 5))))
    }
}
