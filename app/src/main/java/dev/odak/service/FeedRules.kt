package dev.odak.service

import kotlin.math.abs

/** Engelli sekme seçiliyken ne zaman dokunulacağına ve perdenin ne zaman kapanacağına karar verir. */
class TabSwitch {
    data class Step(val click: Boolean, val cover: Boolean, val again: Boolean)

    private var clickedAt = 0L
    private var coveredAt = 0L
    private var leftAt = 0L

    /** [blocked]: engelli sekme seçili mi; sekmeler ekranda değilse null. */
    fun step(blocked: Boolean?, now: Long): Step = when (blocked) {
        true -> {
            leftAt = 0
            if (coveredAt == 0L) coveredAt = now
            val click = now - clickedAt >= CLICK_GAP_MS
            if (click) clickedAt = now
            // Uygulama sekmeyi değiştirmiyorsa perde takılı kalmasın.
            val cover = now - coveredAt < MAX_COVER_MS
            Step(click, cover, again = cover)
        }
        false -> {
            // Sekme değişti ama yeni akış çiziliyor olabilir: perdeyi biraz daha tut.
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

/** Kaydırma olaylarını toplar: parmak videoyu ekranın dörtte biri kadar sürükleyince "kaydırdı" der. */
class SwipeMeter {
    private var moved = 0
    private var lastAt = 0L

    fun add(deltaY: Int, height: Int, now: Long): Boolean {
        if (now - lastAt > PAUSE_MS) moved = 0
        lastAt = now
        moved += deltaY
        if (height <= 0 || abs(moved) < height / 4) return false
        moved = 0
        return true
    }

    fun reset() { moved = 0 }

    private companion object { const val PAUSE_MS = 700L }
}
