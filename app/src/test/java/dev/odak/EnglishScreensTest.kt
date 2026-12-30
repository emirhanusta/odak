package dev.odak

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.pm.ApplicationInfo
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.odak.data.BreakRecord
import dev.odak.data.FocusRecord
import dev.odak.data.SmartBreaks
import dev.odak.ui.BottomBar
import dev.odak.ui.Tab
import dev.odak.ui.theme.C
import org.robolectric.Shadows.shadowOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import dev.odak.ui.screens.DurationEditor
import androidx.compose.ui.test.assertIsDisplayed
import dev.odak.core.Period
import dev.odak.core.ShortForm
import dev.odak.data.AppLimit
import dev.odak.data.FocusSession
import dev.odak.data.MorningFocus
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import dev.odak.data.StrictConfig
import dev.odak.ui.BlockScreen
import dev.odak.ui.screens.AppDetailScreen
import dev.odak.ui.screens.AppListScreen
import dev.odak.ui.screens.AppRuleEditor
import dev.odak.ui.screens.BlockScreenSettings
import dev.odak.ui.BreakScreen
import dev.odak.ui.screens.BlocksScreen
import dev.odak.ui.screens.BreakAppsScreen
import dev.odak.ui.screens.BreaksScreen
import dev.odak.ui.screens.FocusScreen
import dev.odak.ui.MorningBlockScreen
import dev.odak.ui.screens.FocusListScreen
import dev.odak.ui.screens.MorningScreen
import dev.odak.ui.screens.SchedulesScreen
import dev.odak.ui.screens.SettingsScreen
import dev.odak.ui.screens.SetupScreen
import dev.odak.ui.screens.StatsScreen
import dev.odak.ui.screens.StrictScreen
import dev.odak.ui.screens.TodayScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * English interface: checks that no page has Turkish text left. The README images come from here too
 * (build/readme), so it draws at phone size and with more realistic sample data.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w411dp-h860dp-xhdpi")
class EnglishScreensTest : ScreenTestBase() {
    override val folder = "build/readme"
    private val ig = "com.instagram.android"
    private val books = "com.example.books"

    override val sampleApps = listOf(ig to "Instagram", yt to "YouTube", x to "X", "com.whatsapp" to "WhatsApp",
        "com.android.chrome" to "Chrome", "com.spotify.music" to "Spotify", books to "Books")

    override fun seed() {
        super.seed()
        val pm = shadowOf(app.packageManager)
        val categories = mapOf(ig to ApplicationInfo.CATEGORY_SOCIAL, x to ApplicationInfo.CATEGORY_SOCIAL, yt to ApplicationInfo.CATEGORY_VIDEO,
            "com.spotify.music" to ApplicationInfo.CATEGORY_AUDIO, books to ApplicationInfo.CATEGORY_PRODUCTIVITY)
        val usm = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        val now = System.currentTimeMillis()
        // 38 unlocks a day.
        (1..13 * 38).forEach { usm.addEvent("android", now - it * 86_400_000L / 38, UsageEvents.Event.KEYGUARD_HIDDEN) }
        sampleApps.forEach { (pkg, _) ->
            val icon = checkNotNull(javaClass.getResourceAsStream("/icons/$pkg.png")) { "ikon yok: $pkg" }
            pm.setApplicationIcon(pkg, BitmapDrawable(app.resources, BitmapFactory.decodeStream(icon)))
            categories[pkg]?.let { pm.getInternalMutablePackageInfo(pkg).applicationInfo!!.category = it }
        }
    }

    /** Together with the bottom bar, as it looks on a phone. */
    private fun page(name: String, tab: Tab, state: OdakState = sample, act: () -> Unit = {}, content: @Composable (OdakState) -> Unit) {
        render(name, state, act) { s ->
            Column {
                Box(Modifier.weight(1f)) { content(s) }
                BottomBar(tab) {}
            }
        }
        assertEnglish()
    }

    /** Two weeks: the first one busy, the last one less so. No use at night. */
    override fun sessions(now: Long, apps: List<String>) = (13 downTo 0).flatMap { day ->
        val midnight = LocalDate.now().minusDays(day.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        (7..22).map { h ->
            val start = midnight + h * 3_600_000L + (day * 7 + h) % 20 * 60_000L
            val minutes = (if (h >= 19) 22 + (day * 5) % 12 else 4 + (h * 5 + day * 3) % 11) * (if (day >= 7) 15 else 10) / 10
            // The first apps are picked more often, so the ranking looks realistic.
            val k = (h * 5 + day * 3) % 14
            Triple(apps[if (k < 4) 0 else if (k < 7) 1 else if (k < 9) 2 else k - 7], start, start + minutes * 60_000L)
        }
    }

    private val sample = OdakState(
        blockedApps = setOf(ig, x), focusApps = setOf(x),
        blockedSites = listOf("example.com", "news.example"), keywords = listOf("casino"), focusSites = setOf("news.example"),
        limits = mapOf(yt to AppLimit(yt, 60, 10)),
        shortsBlocked = setOf("youtube", "instagram"),
        schedules = listOf(Schedule(id = "a", name = "Work hours", startMin = 540, endMin = 1080, days = 31),
            Schedule(id = "b", name = "Study", startMin = 1200, endMin = 1290, days = 0b0010101),
            Schedule(id = "c", name = "Sleep", startMin = 1380, endMin = 420, days = 127)),
        suggestedApps = listOf(books), hideSiteNames = false, siteFilterEnabled = true,
        focusHistory = (1..6).map { d -> (System.currentTimeMillis() - d * 86_400_000L).let { FocusRecord(it, it + 2_700_000, it + 2_700_000) } },
        attempts = (0L..6L).associate { LocalDate.now().minusDays(it).toString() to mapOf(ig to 2 + it.toInt() % 3, x to 1) }, onboardingDone = true,
    )
    private val focusing get() = System.currentTimeMillis().let { sample.copy(focus = FocusSession(it - 600_000, it + 2_100_000)) }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.mainClock.advanceTimeBy(300)
    }

    /** Is there a letter that only Turkish uses left on screen? ("Türkçe" is allowed as the name of the language option.) */
    private fun assertEnglish() {
        val texts = rule.onAllNodes(SemanticsMatcher("every node") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        assertEquals(emptyList<String>(), texts.filter { t -> t != "Türkçe" && t.any { it in "çğıöşüÇĞİÖŞÜ" } })
    }

    @Test fun today() { page("today", Tab.TODAY) { TodayScreen(it, false, {}, {}, {}, {}, {}) } }
    @Test fun todayEmpty() { render("today-empty", OdakState()) { TodayScreen(it, true, {}, {}, {}, {}, {}) }; assertEnglish() }
    @Test fun blocksAlways() { page("blocks-always", Tab.BLOCKS) { BlocksScreen(it, {}, {}, {}) } }
    @Test fun blocksFocus() { page("blocks-focus", Tab.BLOCKS, act = { tap("During focus") }) { BlocksScreen(it, {}, {}, {}) } }
    /** Short video and feed blocks, scrolled to the end of the page. */
    @Test fun feeds() = page("feeds", Tab.BLOCKS, sample.copy(shortsBlocked = ShortForm.entries.map { it.key }.toSet()), {
        // performScrollTo never ends because the clock is moved by hand; scroll with a finger.
        repeat(3) {
            rule.onRoot().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f) }
            rule.mainClock.advanceTimeBy(1500)
        }
        rule.onNodeWithText(ShortForm.entries.last().hint).assertIsDisplayed()
    }) { BlocksScreen(it, {}, {}, {}) }
    /** The duration panel, opened from the bottom over the page as in the app. */
    @Test fun customTime() {
        page("custom-time", Tab.TODAY, act = { rule.onNodeWithContentDescription("5 minutes more").performClick() }) {
            TodayScreen(it, false, {}, {}, {}, {}, {})
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(C.Surface).padding(top = 24.dp)) {
                    DurationEditor(75, false) { m -> app.actions.startFocus(m) }
                }
            }
        }
        // The sample times on the page behind depend on the hour and can show the same text; the panel is on top.
        rule.onAllNodesWithText("1h 20m").onLast().assertIsDisplayed()
        rule.onAllNodesWithText("Start").onLast().performClick()
        val s = app.store.current
        assertEquals(80, s.focusMinutes)
        assertEquals(80 * 60_000L, s.focus!!.endAt - s.focus!!.startAt)
        app.store.update { it.copy(focus = null) }
    }
    @Test fun customTimeStays() { render("today-custom", sample.copy(focusMinutes = 80)) { TodayScreen(it, false, {}, {}, {}, {}, {}) }; rule.onNodeWithText("1h 20m").performClick(); rule.mainClock.advanceTimeBy(500); rule.onNodeWithText("Custom time").assertExists() }
    @Test fun insightsTop() { render("insights-day", sample, { tap("Day"); tap("Insights") }) { StatsScreen(it) { _, _ -> } }; assertEnglish() }
    @Test fun appList() { render("app-list", sample) { AppListScreen(it, false) {} }; assertEnglish() }
    /** The limit panel, opened from the bottom over the list as in the app. */
    @Test fun appRule() = page("app-rule", Tab.BLOCKS, sample.copy(limits = mapOf(yt to AppLimit(yt, 30, 10)))) {
        BlocksScreen(it, {}, {}, {})
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(C.Surface).padding(top = 24.dp)) { AppRuleEditor(yt, it) {} }
        }
    }
    @Test fun schedules() { render("schedules", sample) { SchedulesScreen(it) {} }; assertEnglish() }
    /** The sample nights end around 23:00; without a schedule over the night a time before that is suggested. */
    @Test fun schedulesWithSuggestion() {
        render("schedules-suggestion", sample.copy(focusApps = setOf(x), morning = MorningFocus(true), schedules = sample.schedules.filter { it.startMin < it.endMin })) { SchedulesScreen(it) {} }
        assertEnglish()
        val start = rule.onNodeWithText("Start at 2", substring = true)
        start.performClick()
        rule.mainClock.advanceTimeBy(500)
        start.assertDoesNotExist()
        val added = app.store.current.schedules.last()
        assertEquals("Before bed" to 420, added.name to added.endMin)
        assertTrue("${added.startMin}", added.startMin in 22 * 60..23 * 60)
    }
    @Test fun morning() { render("morning", sample.copy(focusApps = setOf(x, yt), focusSites = setOf("news.com"), morning = MorningFocus(true))) { MorningScreen(it, {}, {}) }; assertEnglish() }
    /** The list opens with what is on it, not with every app on the phone. */
    @Test fun focusList() {
        render("focus-list", sample) { FocusListScreen(it, {}, {}, {}) }
        assertEnglish()
        rule.onNodeWithText("X").assertExists()
        rule.onNodeWithText("Instagram").assertDoesNotExist()
        rule.onNodeWithText("With a limit only").assertDoesNotExist()
        rule.onNodeWithText("Add an app").assertExists()
    }
    @Test fun morningWithAnEmptyList() {
        render("morning-empty", OdakState(morning = MorningFocus(true, minutes = 25))) { MorningScreen(it, {}, {}) }
        assertEnglish()
        rule.onNodeWithText("The list is empty, so nothing will be blocked. Tap to add apps.").assertExists()
        rule.onNodeWithText("30 min").performClick()
        assertEquals(30, app.store.current.morning.minutes)
    }
    private val inTheMorning get() = System.currentTimeMillis().let { sample.copy(schedules = emptyList(), morning = MorningFocus(true, startedAt = it - 140_000, endAt = it + 760_000)) }
    @Test fun todayInTheMorning() { page("today-morning", Tab.TODAY, inTheMorning) { TodayScreen(it, false, {}, {}, {}, {}, {}) } }
    @Test fun morningBlockScreen() {
        val s = inTheMorning
        render("morning-screen", s) { MorningBlockScreen(yt, s.morning.endAt, {}, {}, {}) }
        assertEnglish()
        rule.onNodeWithText("End it for this morning (30 s wait)").assertExists()
    }
    @Test fun morningBlockScreenInStrictMode() {
        val s = inTheMorning.copy(strict = StrictConfig(enabled = true))
        render("morning-strict", s) { MorningBlockScreen(yt, s.morning.endAt, {}, {}, {}) }
        rule.onNodeWithText("End it for this morning (30 s wait)").assertDoesNotExist()
    }
    @Test fun summary() { page("summary", Tab.STATS) { StatsScreen(it) { _, _ -> } } }
    @Test fun summaryApps() { page("summary-apps", Tab.STATS, act = { tap("Apps") }) { StatsScreen(it) { _, _ -> } } }
    @Test fun summaryHours() { page("summary-hours", Tab.STATS, act = { tap("Hours") }) { StatsScreen(it) { _, _ -> } } }
    @Test fun insights() { page("insights", Tab.STATS, act = { tap("Insights") }) { StatsScreen(it) { _, _ -> } } }
    @Test fun appDetail() { render("app-detail", sample) { AppDetailScreen(yt, it, Period.WEEK) {} }; assertEnglish() }
    @Test fun settings() { page("settings", Tab.SETTINGS) { SettingsScreen(it, 0, false, {}, {}, {}, {}) } }
    @Test fun setup() { render("setup", sample) { SetupScreen(0, {}) {} }; assertEnglish() }
    @Test fun blockScreenSettings() { render("block-screen-settings", sample) { BlockScreenSettings(it) {} }; assertEnglish() }
    @Test fun strict() { render("strict", sample.copy(strict = StrictConfig(enabled = true)), { tap("Show") }) { StrictScreen(it) {} }; assertEnglish() }
    @Test fun focus() { render("focus", focusing.copy(strict = StrictConfig(enabled = true))) { FocusScreen(it, {}, {}) }; assertEnglish() }
    /** Six breaks in the last week, each followed by some rest; the last one is still going on. */
    private val withBreaks get() = System.currentTimeMillis().let { now ->
        sample.copy(breaks = SmartBreaks(true, mapOf(x to 10, yt to 14), records = listOf(6 to x, 4 to yt, 4 to x, 2 to x, 1 to yt, 1 to x).map { (d, p) ->
            BreakRecord(p, now - d * 86_400_000L, now - d * 86_400_000L + 600_000, 15, 10)
        } + BreakRecord(x, now - 60_000, now + 540_000, 15, 10)))
    }
    @Test fun smartBreaks() { render("breaks", sample.copy(breaks = SmartBreaks(true, mapOf(yt to 14)))) { BreaksScreen(it, {}, {}) }; assertEnglish() }
    @Test fun breakApps() { render("break-apps", withBreaks) { BreakAppsScreen(it) {} }; assertEnglish() }
    @Test fun blocksWithBreaks() { page("blocks-breaks", Tab.BLOCKS, withBreaks) { BlocksScreen(it, {}, {}, {}) } }
    @Test fun todayDuringABreak() { page("today-break", Tab.TODAY, withBreaks) { TodayScreen(it, false, {}, {}, {}, {}, {}) }; rule.onNodeWithText("X is on a break").assertIsDisplayed() }
    @Test fun insightsWithBreaks() { page("insights-breaks", Tab.STATS, withBreaks, { tap("Insights") }) { StatsScreen(it) { _, _ -> } } }
    @Test fun breakScreen() {
        val s = withBreaks
        render("break-screen", s) { BreakScreen(s.breaks.records.last(), {}, {}, {}) }
        assertEnglish()
        rule.onNodeWithText("5 more minutes").performClick()
        assertEquals(6, app.store.current.breaks.records.size)
    }
    @Test fun breakScreenWhenOver() {
        render("break-over", withBreaks) { BreakScreen(BreakRecord(x, 0, 600_000, 15, 10), {}, {}, {}) }
        rule.onNodeWithText("The break is over").assertIsDisplayed()
        rule.onNodeWithText("5 more minutes").assertDoesNotExist()
    }

    @Test fun blockScreen() {
        val s = focusing.copy(attempts = mapOf(dev.odak.data.Store.dayKey(System.currentTimeMillis()) to mapOf(x to 3)))
        render("block-screen", s) { BlockScreen(x, x, null, "Focus session", s.focus!!.endAt, {}, {}, {}) }
        assertEnglish()
    }
}
