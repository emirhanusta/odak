package dev.odak.core

import dev.odak.R
import dev.odak.tr
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.concurrent.ConcurrentHashMap

data class AppInfo(val pkg: String, val label: String, val category: String)

/** Name, icon and category of the installed apps. */
class AppCatalog(private val context: Context) {
    private val pm = context.packageManager
    private val labels = ConcurrentHashMap<String, String>()
    private val icons = ConcurrentHashMap<String, Bitmap>()

    fun launcherApps(): List<AppInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { AppInfo(it, label(it), category(it)) }
            .sortedBy { it.label.lowercase() }
    }

    fun label(pkg: String): String = labels.getOrPut(pkg) {
        try {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            pkg.substringAfterLast('.')
        }
    }

    fun isOdak(pkg: String): Boolean = pkg == context.packageName

    fun isInstalled(pkg: String): Boolean = try {
        pm.getApplicationInfo(pkg, 0); true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun icon(pkg: String): Bitmap? = icons[pkg] ?: try {
        pm.getApplicationIcon(pkg).toBitmap(ICON_PX, ICON_PX).also { icons[pkg] = it }
    } catch (e: Exception) {
        null
    }

    /** Social, video, games and news: the kinds of apps that are easy to stay in for too long. */
    fun isPastime(pkg: String): Boolean {
        if (pkg in COMMUNICATION) return false
        if (ShortForm.entries.any { pkg in it.packages }) return true
        val c = try { pm.getApplicationInfo(pkg, 0).category } catch (e: Exception) { return false }
        return c in setOf(ApplicationInfo.CATEGORY_SOCIAL, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_GAME, ApplicationInfo.CATEGORY_NEWS)
    }

    fun category(pkg: String): String {
        val c = try { pm.getApplicationInfo(pkg, 0).category } catch (e: Exception) { ApplicationInfo.CATEGORY_UNDEFINED }
        return when (c) {
            ApplicationInfo.CATEGORY_SOCIAL -> tr(R.string.social)
            ApplicationInfo.CATEGORY_VIDEO -> tr(R.string.video)
            ApplicationInfo.CATEGORY_AUDIO -> tr(R.string.music)
            ApplicationInfo.CATEGORY_GAME -> tr(R.string.games)
            ApplicationInfo.CATEGORY_NEWS -> tr(R.string.news)
            ApplicationInfo.CATEGORY_IMAGE -> tr(R.string.photos)
            ApplicationInfo.CATEGORY_MAPS -> tr(R.string.maps)
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> tr(R.string.productivity)
            else -> if (pkg in COMMUNICATION) tr(R.string.communication) else tr(R.string.other)
        }
    }

    companion object {
        /** Large enough to look sharp on the block screen too. */
        private const val ICON_PX = 192

        private val COMMUNICATION = setOf(
            "com.whatsapp", "org.telegram.messenger", "com.google.android.apps.messaging",
            "com.samsung.android.messaging", "com.google.android.gm", "com.discord", "org.thoughtcrime.securesms",
        )
    }
}
