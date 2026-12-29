package dev.odak.service

import kotlin.math.abs

/** Decides when to tap while the blocked tab is selected and when the curtain comes down. */
class TabSwitch {
    data class Step(val click: Boolean, val cover: Boolean, val again: Boolean)

    private var clickedAt = 0L
    private var coveredAt = 0L
    private var leftAt = 0L

    /** [blocked]: is the blocked tab selected; null if the tabs are not on screen. */
    fun step(blocked: Boolean?, now: Long): Step = when (blocked) {
        true -> {
            leftAt = 0
            if (coveredAt == 0L) coveredAt = now
            val click = now - clickedAt >= CLICK_GAP_MS
            if (click) clickedAt = now
            // If the app does not switch the tab, the curtain must not get stuck.
            val cover = now - coveredAt < MAX_COVER_MS
            Step(click, cover, again = cover)
        }
        false -> {
            // The tab has changed but the new feed may still be drawing: hold the curtain a little longer.
            if (coveredAt != 0L && leftAt == 0L) leftAt = now
            val settling = coveredAt != 0L && now - leftAt < SETTLE_MS && now - coveredAt < MAX_COVER_MS
            if (!settling) reset()
            Step(click = false, cover = settling, again = settling)
        }
        null -> {
            reset()
            Step(click = false, cover = false, again = false)
        }
    }

    private fun reset() {
        coveredAt = 0
        leftAt = 0
    }

    companion object {
        const val CLICK_GAP_MS = 700L
        const val SETTLE_MS = 250L
        const val MAX_COVER_MS = 3000L
    }
}

/** Follows the position of the pager: reports a swipe once the finger has dragged the video a quarter of the screen. */
class SwipeMeter {
    private var from: Int? = null
    private var lastAt = 0L

    fun moveTo(position: Int, height: Int, now: Long): Boolean {
        val start = from?.takeIf { now - lastAt <= PAUSE_MS }
        lastAt = now
        if (start == null) from = position
        if (start == null || height <= 0 || abs(position - start) < height / 4) return false
        from = null
        return true
    }

    fun reset() { from = null }

    private companion object { const val PAUSE_MS = 700L }
}
