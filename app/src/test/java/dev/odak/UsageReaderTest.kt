package dev.odak

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import dev.odak.core.UsageReader
import dev.odak.ui.BlockActivity
import dev.odak.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowUsageStatsManager.EventBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UsageReaderTest {
    private val app get() = OdakApp.instance
    private val min = 60_000L
    private val resumed = UsageEvents.Event.ACTIVITY_RESUMED
    private val paused = UsageEvents.Event.ACTIVITY_PAUSED
    private val stopped = UsageEvents.Event.ACTIVITY_STOPPED

    private fun event(at: Long, type: Int, pkg: String, cls: String) =
        shadowOf(app.getSystemService(UsageStatsManager::class.java)).addEvent(
            EventBuilder.buildEvent().setTimeStamp(at).setEventType(type).setPackage(pkg).setClass(cls).build())

    private fun minutes(pkg: String) = UsageReader(app).read(0, 100 * min).sessions.filter { it.pkg == pkg }.sumOf { it.millis } / min

    /** The old screen's "stopped" event arrives after a new screen of the same app has opened. */
    @Test fun movingBetweenScreensOfAnAppKeepsCounting() {
        event(10 * min, resumed, "a", "List")
        event(12 * min, paused, "a", "List")
        event(12 * min + 50, resumed, "a", "Player")
        event(12 * min + 600, stopped, "a", "List")
        event(40 * min, paused, "a", "Player")
        event(40 * min + 10, stopped, "a", "Player")
        assertEquals(30, minutes("a"))
        assertEquals(1, UsageReader(app).read(0, 100 * min).sessions.size)
    }

    @Test fun odakCountsButTheBlockScreenDoesNot() {
        val me = app.packageName
        event(10 * min, resumed, me, MainActivity::class.java.name)
        event(15 * min, paused, me, MainActivity::class.java.name)
        event(20 * min, resumed, "a", "Main")
        event(21 * min, resumed, me, BlockActivity::class.java.name)
        event(30 * min, paused, me, BlockActivity::class.java.name)
        assertEquals(5, minutes(me))
        assertEquals(1, minutes("a"))
    }
}
