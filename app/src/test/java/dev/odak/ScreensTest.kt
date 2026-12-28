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

/** Her sayfayı örnek verilerle çizer; çöken ya da boş kalan sayfayı yakalar. Resimler build/screens altına yazılır. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "tr-w411dp-h1500dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = OdakApp.instance
    private val x = "com.twitter.android"
    private val yt = "com.google.android.youtube"

    @Before fun seed() {
        val pm = shadowOf(app.packageManager)
        val apps = listOf(x to "X", yt to "YouTube", "com.instagram.android" to "Instagram", "com.duolingo" to "Duolingo",
            "com.whatsapp" to "WhatsApp", "com.android.chrome" to "Chrome", "com.spotify.music" to "Spotify")
        apps.forEach { (pkg, title) ->
            pm.installPackage(PackageInfo().apply {
                packageName = pkg
                applicationInfo = ApplicationInfo().apply { packageName = pkg; nonLocalizedLabel = title }
            })
            val c = ComponentName(pkg, "$pkg.Main")
            pm.addOrUpdateActivity(ActivityInfo().apply { packageName = pkg; this.name = c.className; applicationInfo = ApplicationInfo().apply { packageName = pkg } })
            pm.addIntentFilterForActivity(c, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        shadowOf(app.getSystemService(AppOpsManager::class.java))
            .setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), app.packageName, AppOpsManager.MODE_ALLOWED)
        val usm = shadowOf(app.getSystemService(UsageStatsManager::class.java))
        val now = System.currentTimeMillis()
        for (h in 200 downTo 1) {
            val pkg = apps[(h * 7) % apps.size].first
            val t = now - h * 3_600_000L
            usm.addEvent(pkg, t, UsageEvents.Event.ACTIVITY_RESUMED)
            usm.addEvent(pkg, t + (5 + h % 20) * 60_000L, UsageEvents.Event.ACTIVITY_PAUSED)
        }
    }

    private val full = OdakState(
        blockedApps = setOf("com.instagram.android"),
        blockedSites = listOf("ornek.com", "haber.net"), keywords = listOf("bahis"),
        limits = mapOf(x to AppLimit(x, 30, 0, 3), yt to AppLimit(yt, 60, 10)),
        shortsBlocked = setOf("youtube", "x_for_you"),
        schedules = listOf(Schedule(id = "a", name = "İş saatleri", startMin = 540, endMin = 1080, days = 31),
            Schedule(id = "b", name = "Uyku", startMin = 1380, endMin = 420, days = 127)),
        suggestedApps = listOf("com.duolingo"), onboardingDone = true,
    )

    private fun render(name: String, state: OdakState, act: () -> Unit = {}, content: @Composable (OdakState) -> Unit) {
        app.store.update { state }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val s by app.store.state.collectAsState()
            OdakTheme { Box(Modifier.fillMaxSize().background(C.Bg)) { content(s) } }
        }
        // Kullanım verisi arka planda hesaplanıyor: ekran onu gösterene kadar kare ilerlet.
        repeat(10) {
            rule.mainClock.advanceTimeBy(100)
            Thread.sleep(50)
        }
        act()
        rule.mainClock.advanceTimeBy(500)
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val colors = HashSet<Int>()
        for (y in 0 until bmp.height step 7) for (px in 0 until bmp.width step 7) colors += bmp.getPixel(px, y)
        assertTrue("$name boş çizildi", colors.size > 5)
    }

    @Test fun today() = render("today", full) { TodayScreen(it, false, {}, {}, {}, {}, {}) }
    /** Sıkı mod düğmesi kapalıyken de görünür ve sayfasını açar. */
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
    @Test fun appList() = render("app-list", full) { AppListScreen(it, false) {} }
    @Test fun appRule() = render("app-rule", full) { AppRuleEditor(x, it) {} }
    @Test fun schedules() = render("schedules", full) { SchedulesScreen(it) {} }
    @Test fun stats() = render("stats", full) { StatsScreen(it) { _, _ -> } }
    @Test fun appDetail() = render("app-detail", full) { AppDetailScreen(x, it, Period.WEEK) {} }
    @Test fun settings() = render("settings", full) { SettingsScreen(it, 0, false, {}, {}, {}, {}) }
    @Test fun strict() = render("strict", full) { StrictScreen(it) {} }
    @Test fun blockScreen() = render("block-screen", full) { BlockScreenSettings(it) {} }
    @Test fun setup() = render("setup", full) { SetupScreen(0, {}) {} }
    @Test fun focus() = render("focus", full.copy(focus = dev.odak.data.FocusSession(System.currentTimeMillis() - 600_000,
        System.currentTimeMillis() + 1_500_000))) { FocusScreen(it, {}, {}) }

    /** Yükleme günü verinin ortasına düşünce Genel'de önce/sonra karşılaştırması çıkar. */
    @Test fun statsSinceInstall() {
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).firstInstallTime =
            System.currentTimeMillis() - 4 * 86_400_000L
        render("stats-since", full) { StatsScreen(it) { _, _ -> } }
        rule.onNodeWithText("Odak'tan beri").assertExists()
    }
    @Test fun statsApps() = statsSection("stats-apps", "Uygulamalar", "Kategoriler")
    @Test fun statsHours() = statsSection("stats-hours", "Saatler", "Haftalık yoğunluk")
    @Test fun statsInsights() = statsSection("stats-insights", "Analizler", "En yoğun saatin", substring = true)

    /** "Dikkat" yalnızca artışları, "İyi giden" yalnızca iyileşmeleri gösterir; bilgi notları ikisinde de yoktur. */
    @Test fun insightsCanBeFiltered() {
        fun tap(t: String) { rule.onNodeWithText(t, substring = true).performClick(); rule.mainClock.advanceTimeBy(300) }
        render("stats-insights-filter", full, { tap("Analizler"); tap("Dikkat ") }) { StatsScreen(it) { _, _ -> } }
        rule.onNodeWithText("Ekran süren", substring = true).assertExists()
        rule.onNodeWithText("En yoğun saatin", substring = true).assertDoesNotExist()
        tap("İyi giden ")
        rule.onNodeWithText("Ekran süren", substring = true).assertDoesNotExist()
        rule.onNodeWithText("En yoğun saatin", substring = true).assertDoesNotExist()
        tap("Tümü ")
        rule.onNodeWithText("En yoğun saatin", substring = true).assertExists()
    }

    private fun statsSection(name: String, tab: String, shows: String, substring: Boolean = false) {
        render(name, full, { rule.onNodeWithText(tab).performClick() }) { StatsScreen(it) { _, _ -> } }
        rule.onNodeWithText(shows, substring = substring).assertExists()
    }

    @Test fun strictLocks() = render("strict-locks", full, { rule.onNodeWithText("Göster").performClick() }) { StrictScreen(it) {} }

    /** Uygulama ayrıntısından dönünce Özet, seçili bölümde kalır. */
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

    /** Panelde seçilen limit ve engel tek Kaydet ile yazılır. */
    @Test fun savingTheAppRuleStoresLimitAndBlock() {
        render("app-rule-saved", full.copy(limits = emptyMap()), {
            rule.onNodeWithText("45 dk").performClick()
            rule.mainClock.advanceTimeBy(200)
            rule.onNodeWithText("Kaydet").performClick()
        }) { AppRuleEditor(x, it) {} }
        assertEquals(AppLimit(x, 45), app.store.current.limits[x])
    }

    /** Engel o an çalışmıyorsa satır "engelli" demez. */
    @Test fun blockedLabelSaysWhetherTheBlockIsActiveNow() {
        val now = System.currentTimeMillis()
        val s = OdakState(blockedApps = setOf(x), focusApps = setOf(x))
        assertEquals("Şu an açık, odakta kapanır", blockedLabel(s, x, now))
        assertTrue(blockedLabel(s.copy(focus = dev.odak.data.FocusSession(now, now + 600_000)), x, now).startsWith("Şu an engelli"))
        assertEquals("Her zaman engelli", blockedLabel(s.copy(focusApps = emptySet()), x, now))
    }

    /** Sekmeye dokunmak yalnızca listeyi gösterir: engeller değişmez, öteki listenin uygulaması görünmez. */
    @Test fun switchingTheTabChangesNoBlock() {
        render("blocks-switched", full, { rule.onNodeWithText("Odak sırasında").performClick() }) { BlocksScreen(it, {}, {}, {}) }
        assertEquals(full, app.store.current)
        rule.onNodeWithText("Instagram").assertDoesNotExist()
    }

    /** Bir uygulama aynı anda tek listede durur; kaldırınca ikisinden de çıkar. */
    @Test fun anAppIsInOneListAtATime() {
        app.store.update { OdakState() }
        app.actions.setBlockedApp(x, true, focusOnly = true)
        assertEquals(setOf(x), app.store.current.focusApps)
        app.actions.setBlockedApp(x, true)
        assertTrue(app.store.current.appAlwaysBlocked(x))
        app.actions.setBlockedApp(x, false)
        assertEquals(OdakState(), app.store.current)
    }

    /** Sıkı mod kilitliyken her zaman engelli olan odak listesine taşınamaz. */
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

    /** Eski sürümün tek anahtarı yeni listelere çevrilir, yeni kayıt aynen geri okunur. */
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
