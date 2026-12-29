package dev.odak

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.odak.core.Period
import dev.odak.data.AppLimit
import dev.odak.data.FocusSession
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import dev.odak.data.StrictConfig
import dev.odak.ui.BlockScreen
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
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/**
 * İngilizce arayüz: hiçbir sayfada Türkçe metin kalmadığını denetler. README'deki görüntüler de buradan gelir
 * (build/readme), bu yüzden telefon boyutunda ve daha gerçekçi örnek verilerle çizilir.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w411dp-h891dp-xhdpi")
class EnglishScreensTest : ScreenTestBase() {
    override val folder = "build/readme"
    private val ig = "com.instagram.android"

    /** İki hafta: ilk hafta yoğun, son hafta daha az. Gece kullanım yok. */
    override fun sessions(now: Long, apps: List<String>) = (13 downTo 0).flatMap { day ->
        val midnight = LocalDate.now().minusDays(day.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        (7..22).map { h ->
            val start = midnight + h * 3_600_000L + (day * 7 + h) % 20 * 60_000L
            val minutes = (if (h >= 19) 22 else 5 + (h * 5 + day) % 9) * (if (day >= 7) 16 else 10) / 10
            Triple(apps[(h * 3 + day) % apps.size], start, start + minutes * 60_000L)
        }
    }

    private val sample = OdakState(
        blockedApps = setOf(ig, x), focusApps = setOf(x),
        blockedSites = listOf("example.com", "news.example"), keywords = listOf("casino"), focusSites = setOf("news.example"),
        limits = mapOf(yt to AppLimit(yt, 60, 10)),
        shortsBlocked = setOf("youtube", "x_for_you"),
        schedules = listOf(Schedule(id = "a", name = "Work hours", startMin = 540, endMin = 1080, days = 31),
            Schedule(id = "b", name = "Sleep", startMin = 1380, endMin = 420, days = 127)),
        suggestedApps = listOf("com.duolingo"), hideSiteNames = false, onboardingDone = true,
    )
    private val focusing get() = System.currentTimeMillis().let { sample.copy(focus = FocusSession(it - 600_000, it + 2_100_000)) }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.mainClock.advanceTimeBy(300)
    }

    /** Ekrandaki metinlerde Türkçeye özgü harf kaldı mı? ("Türkçe" dil seçeneğinin adı olduğu için serbest.) */
    private fun assertEnglish() {
        val texts = rule.onAllNodes(SemanticsMatcher("her düğüm") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }
        assertEquals(emptyList<String>(), texts.filter { t -> t != "Türkçe" && t.any { it in "çğıöşüÇĞİÖŞÜ" } })
    }

    @Test fun today() { render("today", sample) { TodayScreen(it, false, {}, {}, {}, {}, {}) }; assertEnglish() }
    @Test fun todayEmpty() { render("today-empty", OdakState()) { TodayScreen(it, true, {}, {}, {}, {}, {}) }; assertEnglish() }
    @Test fun blocksAlways() { render("blocks-always", sample) { BlocksScreen(it, {}, {}, {}) }; assertEnglish() }
    @Test fun blocksFocus() { render("blocks-focus", sample, { tap("During focus") }) { BlocksScreen(it, {}, {}, {}) }; assertEnglish() }
    @Test fun appList() { render("app-list", sample) { AppListScreen(it, false) {} }; assertEnglish() }
    @Test fun appRule() { render("app-rule", sample) { AppRuleEditor(yt, it) {} }; assertEnglish() }
    @Test fun schedules() { render("schedules", sample) { SchedulesScreen(it) {} }; assertEnglish() }
    @Test fun summary() { render("summary", sample) { StatsScreen(it) { _, _ -> } }; assertEnglish() }
    @Test fun summaryApps() { render("summary-apps", sample, { tap("Apps") }) { StatsScreen(it) { _, _ -> } }; assertEnglish() }
    @Test fun summaryHours() { render("summary-hours", sample, { tap("Hours") }) { StatsScreen(it) { _, _ -> } }; assertEnglish() }
    @Test fun insights() { render("insights", sample, { tap("Insights") }) { StatsScreen(it) { _, _ -> } }; assertEnglish() }
    @Test fun appDetail() { render("app-detail", sample) { AppDetailScreen(yt, it, Period.WEEK) {} }; assertEnglish() }
    @Test fun settings() { render("settings", sample) { SettingsScreen(it, 0, false, {}, {}, {}, {}) }; assertEnglish() }
    @Test fun setup() { render("setup", sample) { SetupScreen(0, {}) {} }; assertEnglish() }
    @Test fun blockScreenSettings() { render("block-screen-settings", sample) { BlockScreenSettings(it) {} }; assertEnglish() }
    @Test fun strict() { render("strict", sample.copy(strict = StrictConfig(enabled = true)), { tap("Show") }) { StrictScreen(it) {} }; assertEnglish() }
    @Test fun focus() { render("focus", focusing.copy(strict = StrictConfig(enabled = true))) { FocusScreen(it, {}, {}) }; assertEnglish() }
    @Test fun blockScreen() {
        val s = focusing.copy(attempts = mapOf(dev.odak.data.Store.dayKey(System.currentTimeMillis()) to mapOf(x to 3)))
        render("block-screen", s) { BlockScreen(x, x, null, "Focus session", s.focus!!.endAt, {}, {}, {}) }
        assertEnglish()
    }
}
