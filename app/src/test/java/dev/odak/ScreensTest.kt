package dev.odak

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.odak.core.Period
import dev.odak.data.AppLimit
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import dev.odak.ui.Root
import dev.odak.ui.screens.AppDetailScreen
import dev.odak.ui.screens.AppListScreen
import dev.odak.ui.screens.AppRuleEditor
import dev.odak.ui.screens.BlockScreenSettings
import dev.odak.ui.screens.BlocksScreen
import dev.odak.ui.screens.FocusScreen
import dev.odak.ui.screens.SchedulesScreen
import dev.odak.ui.screens.SettingsScreen
import dev.odak.ui.screens.SetupScreen
import dev.odak.ui.screens.StatsScreen
import dev.odak.ui.screens.StrictScreen
import dev.odak.ui.screens.TodayScreen
import dev.odak.ui.screens.blockedLabel
import dev.odak.ui.theme.C
import dev.odak.ui.theme.OdakTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws every page with sample data; catches pages that crash or stay empty. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "tr-w411dp-h1500dp-xhdpi")
class ScreensTest : ScreenTestBase() {
    @Test fun today() = render("today", full) { TodayScreen(it, false, {}, {}, {}, {}, {}) }
    /** The strict mode button is visible while it is off too, and opens its page. */
    @Test fun todayShowsStrictModeWhenOffAndOn() {
        var opened = 0
        render("today-strict", full, {
            rule.onNodeWithText("Sıkı mod kapalı").performClick()
            app.store.update { it.copy(strict = it.strict.copy(enabled = true)) }
        }) { TodayScreen(it, false, {}, { opened++ }, {}, {}, {}) }
        rule.onNodeWithText("Sıkı mod açık").assertExists()
        assertEquals(1, opened)
    }
    @Test fun todayEmpty() = render("today-empty", OdakState()) { TodayScreen(it, true, {}, {}, {}, {}, {}) }
    @Test fun blocks() = render("blocks", full) { BlocksScreen(it, {}, {}, {}) }
    @Test fun blocksScheduled() = render("blocks-scheduled",
        full.copy(focusApps = full.blockedApps, focusSites = setOf("haber.net"), focusShorts = setOf("youtube"), hideSiteNames = false),
        { rule.onNodeWithText("Odak sırasında").performClick() }) { BlocksScreen(it, {}, {}, {}) }
    @Test fun blocksEmpty() = render("blocks-empty", OdakState()) { BlocksScreen(it, {}, {}, {}) }
    /** While hidden, the name is nowhere on screen; when turned off it is shown as it is. */
    @Test fun hiddenSiteNamesAreStars() {
        val s = OdakState(blockedSites = listOf("ornek.com"), keywords = listOf("kumar"))
        render("blocks-hidden", s) { BlocksScreen(it, {}, {}, {}) }
        rule.onNodeWithText("*****.***").assertExists()
        rule.onNodeWithText("*****").assertExists()
        rule.onNodeWithText("ornek.com", substring = true).assertDoesNotExist()
        rule.onNodeWithText("kumar", substring = true).assertDoesNotExist()
    }

    private val breaks = dev.odak.data.SmartBreaks(true, mapOf(x to 10, "com.android.chrome" to 0))
    @Test fun smartBreaks() = render("breaks", full.copy(breaks = breaks)) { dev.odak.ui.screens.BreaksScreen(it, {}, {}) }
    @Test fun smartBreakApps() = render("break-apps", full.copy(breaks = breaks)) { dev.odak.ui.screens.BreakAppsScreen(it) {} }
    /** The row on the block list opens the page, and the first switch there turns the feature on. */
    @Test fun smartBreaksAreTurnedOnFromTheBlocksPage() {
        fun settle() = repeat(10) { rule.mainClock.advanceTimeBy(100); Thread.sleep(50) }
        render("breaks-off", full, {
            rule.onNodeWithText("Engeller").performClick(); settle()
            rule.onNodeWithText("Akıllı mola").performClick(); settle()
            rule.onNodeWithText("Uygulama ekle").performClick(); settle()
            rule.onAllNodes(androidx.compose.ui.test.isToggleable())[0].performClick(); settle()
            rule.onNodeWithContentDescription("Geri").performClick(); settle()
        }) { Root() }
        rule.onNodeWithText("Senin eklediklerin").assertExists()
        assertTrue(app.store.current.breaks.enabled)
        assertEquals(1, app.store.current.breaks.apps.size)
    }

    @Test fun appList() = render("app-list", full) { AppListScreen(it, false) {} }
    @Test fun appRule() = render("app-rule", full) { AppRuleEditor(x, it) {} }
    @Test fun schedules() = render("schedules", full) { SchedulesScreen(it) {} }
    @Test fun morning() = render("morning", full.copy(morning = dev.odak.data.MorningFocus(true))) { dev.odak.ui.screens.MorningScreen(it, {}, {}) }
    @Test fun stats() = render("stats", full) { StatsScreen(it) { _, _ -> } }
    @Test fun appDetail() = render("app-detail", full) { AppDetailScreen(x, it, Period.WEEK) {} }
    @Test fun settings() = render("settings", full) { SettingsScreen(it, 0, false, {}, {}, {}, {}) }
    @Test fun strict() = render("strict", full) { StrictScreen(it) {} }
    @Test fun blockScreen() = render("block-screen", full) { BlockScreenSettings(it) {} }
    @Test fun setup() = render("setup", full) { SetupScreen(0, {}) {} }
    @Test fun focus() = render("focus", full.copy(focus = dev.odak.data.FocusSession(System.currentTimeMillis() - 600_000,
        System.currentTimeMillis() + 1_500_000))) { FocusScreen(it, {}, {}) }

    /** If the install day falls in the middle of the data, Overview shows the before/after comparison. */
    @Test fun statsSinceInstall() {
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).firstInstallTime =
            System.currentTimeMillis() - 4 * 86_400_000L
        render("stats-since", full) { StatsScreen(it) { _, _ -> } }
        rule.onNodeWithText("Odak'tan beri").assertExists()
    }
    @Test fun statsApps() = statsSection("stats-apps", "Uygulamalar", "Kategoriler")
    @Test fun statsHours() = statsSection("stats-hours", "Saatler", "Haftalık yoğunluk")
    @Test fun statsInsights() = statsSection("stats-insights", "Analizler", "En yoğun saatin", substring = true)

    /** "Attention" shows only increases, "Going well" only improvements, "Good to know" only information. */
    @Test fun insightsCanBeFiltered() {
        fun tap(t: String) { rule.onNodeWithText(t, substring = true).performClick(); rule.mainClock.advanceTimeBy(300) }
        // The sample use depends on the hour of the test; two long nights make sure the night use went up.
        val usm = org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.usage.UsageStatsManager::class.java))
        for (day in 1L..2L) for (step in 0L..35L) {
            val at = java.time.LocalDate.now().minusDays(day).atStartOfDay().plusMinutes(step * 10).atZone(java.time.ZoneId.systemDefault())
            usm.addEvent("com.duolingo", at.toInstant().toEpochMilli(), android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED)
        }
        render("stats-insights-filter", full, { tap("Analizler"); tap("Dikkat ") }) { StatsScreen(it) { _, _ -> } }
        rule.onNodeWithText("Gece kullanımın", substring = true).assertExists()
        rule.onNodeWithText("En yoğun saatin", substring = true).assertDoesNotExist()
        tap("İyi giden ")
        rule.onNodeWithText("Gece kullanımın", substring = true).assertDoesNotExist()
        rule.onNodeWithText("En yoğun saatin", substring = true).assertDoesNotExist()
        tap("Bilgin olsun ")
        rule.onNodeWithText("En yoğun saatin", substring = true).assertExists()
        rule.onNodeWithText("Gece kullanımın", substring = true).assertDoesNotExist()
        tap("Tümü ")
        rule.onNodeWithText("En yoğun saatin", substring = true).assertExists()
    }

    private fun statsSection(name: String, tab: String, shows: String, substring: Boolean = false) {
        render(name, full, { rule.onNodeWithText(tab).performClick() }) { StatsScreen(it) { _, _ -> } }
        rule.onNodeWithText(shows, substring = substring).assertExists()
    }

    @Test fun strictLocks() = render("strict-locks", full, { rule.onNodeWithText("Göster").performClick() }) { StrictScreen(it) {} }

    /** Coming back from the app details, Summary stays on the selected section. */
    @Test fun statsKeepsItsSectionAfterAppDetail() {
        fun settle() = repeat(10) { rule.mainClock.advanceTimeBy(100); Thread.sleep(50) }
        render("stats-back", full, {
            rule.onNodeWithText("Özet").performClick(); settle()
            rule.onNodeWithText("Uygulamalar").performClick(); settle()
            rule.onNodeWithText("kez açıldı", substring = true).performClick(); settle()
            rule.onNodeWithText("Haftanın günleri").assertExists()
            rule.onNodeWithContentDescription("Geri").performClick(); settle()
        }) { Root() }
        rule.onNodeWithText("Kategoriler").assertExists()
    }

    /** The limit and the block picked in the panel are written with a single Save. */
    @Test fun savingTheAppRuleStoresLimitAndBlock() {
        render("app-rule-saved", full.copy(limits = emptyMap()), {
            rule.onNodeWithText("45 dk").performClick()
            rule.mainClock.advanceTimeBy(200)
            rule.onNodeWithText("Kaydet").performClick()
        }) { AppRuleEditor(x, it) {} }
        assertEquals(AppLimit(x, 45), app.store.current.limits[x])
    }

    /** If the block is not active right now, the row does not say "blocked". */
    @Test fun blockedLabelSaysWhetherTheBlockIsActiveNow() {
        val now = System.currentTimeMillis()
        val s = OdakState(blockedApps = setOf(x), focusApps = setOf(x))
        assertEquals("Şu an açık, odakta kapanır", blockedLabel(s, x, now))
        assertTrue(blockedLabel(s.copy(focus = dev.odak.data.FocusSession(now, now + 600_000)), x, now).startsWith("Şu an engelli"))
        assertEquals("Her zaman engelli", blockedLabel(s.copy(focusApps = emptySet()), x, now))
    }

    /** Tapping a tab only shows the list: blocks do not change and the other list's app is not shown. */
    @Test fun switchingTheTabChangesNoBlock() {
        render("blocks-switched", full, { rule.onNodeWithText("Odak sırasında").performClick() }) { BlocksScreen(it, {}, {}, {}) }
        assertEquals(full, app.store.current)
        rule.onNodeWithText("Instagram").assertDoesNotExist()
    }

    /** An app is on only one list at a time; removing it takes it off both. */
    @Test fun anAppIsInOneListAtATime() {
        app.store.update { OdakState() }
        app.actions.setBlockedApp(x, true, focusOnly = true)
        assertEquals(setOf(x), app.store.current.focusApps)
        app.actions.setBlockedApp(x, true)
        assertTrue(app.store.current.appAlwaysBlocked(x))
        app.actions.setBlockedApp(x, false)
        assertEquals(OdakState(), app.store.current)
    }

    /** While strict mode is locked, an app that is always blocked cannot be moved to the focus list. */
    @Test fun strictModeRefusesMovingToTheFocusList() {
        val now = System.currentTimeMillis()
        val s = OdakState(blockedApps = setOf(x), blockedSites = listOf("a.com"), shortsBlocked = setOf("youtube"),
            strict = dev.odak.data.StrictConfig(enabled = true), focus = dev.odak.data.FocusSession(now, now + 600_000))
        app.store.update { s }
        assertEquals(false, app.actions.setBlockedApp(x, true, focusOnly = true))
        assertEquals(null, app.actions.addName("a.com", focusOnly = true))
        assertEquals(false, app.actions.setShortBlocked("youtube", true, focusOnly = true))
        assertEquals(s, app.store.current)
    }

    /** The default message saved by an old version follows the language; a message the user wrote stays as it is. */
    @Test fun theOldDefaultMessageFollowsTheLanguage() {
        fun load(m: String) = dev.odak.data.Store.fromJson(org.json.JSONObject().put("message", m))
        assertEquals("", load("Bir nefes al. Buraya neden geldin?").message)
        assertEquals("Bir nefes al. Buraya neden geldin?", OdakState().messageText)
        assertEquals("Ders çalış", load("Ders çalış").messageText)
    }

    /** The single switch of the old version is converted to the new lists; a new record is read back unchanged. */
    @Test fun oldAlwaysFlagsMigrateToTheLists() {
        val old = dev.odak.data.Store.toJson(full).apply {
            listOf("focusApps", "focusSites", "focusShorts").forEach { remove(it) }
            put("appsAlways", false); put("sitesAlways", true); put("shortsAlways", false)
        }
        val s = dev.odak.data.Store.fromJson(old)
        assertEquals(full.blockedApps, s.focusApps)
        assertEquals(emptySet<String>(), s.focusSites)
        assertEquals(full.shortsBlocked, s.focusShorts)
        assertEquals(s, dev.odak.data.Store.fromJson(dev.odak.data.Store.toJson(s)))
    }
}
