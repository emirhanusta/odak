package dev.odak.core

import dev.odak.data.MorningFocus
import dev.odak.data.OdakState
import dev.odak.data.Store
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Pure rules of the morning focus and of the bedtime suggestion. */
object Morning {
    /** A pause this long between two uses of the phone counts as sleep. */
    const val SLEEP_MS = 3 * 3_600_000L
    private const val MIN_NIGHTS = 3
    private const val NOON = 12 * 60
    private const val DAY = 24 * 60
    /** A schedule made from the bedtime suggestion ends at this time. */
    const val BEDTIME_END = 7 * 60

    private fun local(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault())

    /** End of the morning focus that is running now, or null. */
    fun activeUntil(s: OdakState, now: Long): Long? =
        s.morning.endAt.takeIf { s.morning.enabled && now >= s.morning.startedAt && now < it }

    /** Is the phone being used for the first time after sleep? [lastUseAt] is the last moment it was in use, 0 if unknown. */
    fun shouldStart(m: MorningFocus, lastUseAt: Long, now: Long): Boolean {
        if (!m.enabled || lastUseAt <= 0 || now - lastUseAt < SLEEP_MS) return false
        val t = local(now)
        return m.days and (1 shl (t.dayOfWeek.value - 1)) != 0 && t.hour * 60 + t.minute in m.fromMin until m.toMin &&
            Store.dayKey(m.startedAt) != Store.dayKey(now)
    }

    /**
     * The minute of the day the phone is usually put down for the night, or null if too few nights are known.
     * A night is a long pause that starts between 20:00 and 05:00; the pause going on now is not known to be one.
     */
    fun usualBedtime(sessions: List<UsageSession>): Int? {
        val nights = mutableMapOf<LocalDate, Int>()
        var end = 0L
        for (s in sessions.sortedBy { it.start }) {
            if (end > 0 && s.start - end >= SLEEP_MS) {
                val t = local(end)
                // Counted from noon, so that 23:50 and 00:10 are close and belong to the same night.
                val fromNoon = (t.hour * 60 + t.minute - NOON + DAY) % DAY
                if (fromNoon in 8 * 60 until 17 * 60) nights[t.minusHours(12).toLocalDate()] = fromNoon
            }
            end = maxOf(end, s.end)
        }
        if (nights.size < MIN_NIGHTS) return null
        return (nights.values.sorted()[nights.size / 2] + NOON) % DAY
    }

    /** Half an hour before the usual bedtime, on a round ten minutes. */
    fun bedtimeStart(bedtime: Int): Int = (bedtime - 30 + DAY) % DAY / 10 * 10

    /** A schedule that runs over the night or already covers [start] makes the suggestion pointless. */
    fun nightCovered(s: OdakState, start: Int): Boolean =
        s.schedules.any { it.endMin <= it.startMin || start in it.startMin until it.endMin }
}
