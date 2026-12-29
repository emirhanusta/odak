package dev.odak.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import dev.odak.R
import dev.odak.tr
import dev.odak.ui.theme.C

/**
 * The curtain that covers a blocked feed. It is an accessibility window, so it needs no extra permission;
 * the tabs and the bottom bar stay uncovered, the feed cannot be touched.
 */
class FeedCurtain(private val service: AccessibilityService) {
    private val windows = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null
    val isUp: Boolean get() = view != null

    fun show(top: Int, title: String) {
        if (view != null) return
        val screen = windows.maximumWindowMetrics
        val nav = screen.windowInsets.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.navigationBars()).bottom
        val height = screen.bounds.height() - nav - dp(BOTTOM_BAR_DP) - top
        if (height <= 0) return
        val v = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(C.Bg.toArgb())
            // Our own window must not produce accessibility events and be taken for the app in front.
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            addView(line(title, 18f, C.Text.toArgb()))
            addView(line(tr(R.string.switching_to_following), 14f, C.Muted.toArgb()))
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            y = top
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        try {
            windows.addView(v, params)
            view = v
        } catch (e: Exception) {
            Log.w("Odak", "could not show the feed curtain", e)
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        runCatching { windows.removeViewImmediate(v) }
    }

    private fun line(text: String, size: Float, color: Int) = TextView(service).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        gravity = Gravity.CENTER
        setPadding(dp(24), dp(4), dp(24), dp(4))
    }

    private fun dp(v: Int) = (v * service.resources.displayMetrics.density).toInt()

    private companion object {
        /** Height of X's bottom bar. */
        const val BOTTOM_BAR_DP = 56
    }
}
