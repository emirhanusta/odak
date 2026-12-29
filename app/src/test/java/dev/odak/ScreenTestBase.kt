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

/** Shared part of the tests that draw the pages with sample data; the images are written to [folder]. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class ScreenTestBase {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    protected open val folder = "build/screens"
    protected val app get() = OdakApp.instance
    protected val x = "com.twitter.android"
    protected val yt = "com.google.android.youtube"

    protected open val sampleApps = listOf("com.twitter.android" to "X", "com.google.android.youtube" to "YouTube",
        "com.instagram.android" to "Instagram", "com.duolingo" to "Duolingo", "com.whatsapp" to "WhatsApp",
        "com.android.chrome" to "Chrome", "com.spotify.music" to "Spotify")

    @Before open fun seed() {
        val pm = shadowOf(app.packageManager)
        val apps = sampleApps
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
        sessions(now, apps.map { it.first }).filter { (_, start, end) -> start < now && end <= now }.sortedBy { it.second }.forEach { (pkg, start, end) ->
            usm.addEvent(pkg, start, UsageEvents.Event.ACTIVITY_RESUMED)
            usm.addEvent(pkg, end, UsageEvents.Event.ACTIVITY_PAUSED)
        }
    }

    /** Sample usage: (app, start, end). */
    protected open fun sessions(now: Long, apps: List<String>): List<Triple<String, Long, Long>> = (200 downTo 1).map { h ->
        val t = now - h * 3_600_000L
        Triple(apps[(h * 7) % apps.size], t, t + (5 + h % 20) * 60_000L)
    }

    protected val full = OdakState(
        blockedApps = setOf("com.instagram.android"),
        blockedSites = listOf("ornek.com", "haber.net"), keywords = listOf("bahis"),
        limits = mapOf(x to AppLimit(x, 30, 0, 3), yt to AppLimit(yt, 60, 10)),
        shortsBlocked = setOf("youtube", "instagram"),
        schedules = listOf(Schedule(id = "a", name = "İş saatleri", startMin = 540, endMin = 1080, days = 31),
            Schedule(id = "b", name = "Uyku", startMin = 1380, endMin = 420, days = 127)),
        suggestedApps = listOf("com.duolingo"), onboardingDone = true,
    )

    protected fun render(name: String, state: OdakState, act: () -> Unit = {}, content: @Composable (OdakState) -> Unit) {
        app.store.update { state }
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val s by app.store.state.collectAsState()
            OdakTheme { Box(Modifier.fillMaxSize().background(C.Bg)) { content(s) } }
        }
        // Usage data is calculated in the background: advance frames until the screen shows it.
        repeat(10) {
            rule.mainClock.advanceTimeBy(100)
            Thread.sleep(50)
        }
        act()
        rule.mainClock.advanceTimeBy(500)
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(bmp))
        val dir = File(folder).apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val colors = HashSet<Int>()
        for (y in 0 until bmp.height step 7) for (px in 0 until bmp.width step 7) colors += bmp.getPixel(px, y)
        assertTrue("$name was drawn empty", colors.size > 5)
    }
}
