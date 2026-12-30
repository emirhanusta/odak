package dev.odak.core

import dev.odak.data.BlockKind
import dev.odak.data.BlockReason
import dev.odak.data.BreakRecord
import dev.odak.data.EscapeMode
import dev.odak.data.FocusRecord
import dev.odak.data.FocusSession
import dev.odak.data.MorningFocus
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import dev.odak.data.Store
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Pure rules that decide what is blocked and when. */
object Rules {
    const val HOUR_MS = 3_600_000L
    const val UNLOCK_WAIT_MS = 10 * 60_000L
    const val STRICT_PAUSE_MS = 15 * 60_000L
    const val ALLOWANCE_MS = 5 * 60_000L

    private fun local(now: Long): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())

    private fun toMillis(t: LocalDateTime): Long = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Monday = 0 */
    private fun dayIndex(t: LocalDateTime): Int = t.dayOfWeek.value - 1

    /** Returns the end time if the schedule is active now, otherwise null. */
    fun scheduleActiveUntil(s: Schedule, now: Long): Long? {
        if (!s.enabled || s.days == 0 || s.startMin == s.endMin) return null
        val t = local(now)
        val min = t.hour * 60 + t.minute
        val today = dayIndex(t)
        val yesterday = (today + 6) % 7
        fun has(d: Int) = s.days and (1 shl d) != 0
        val midnight = t.toLocalDate().atStartOfDay()
        return if (s.startMin < s.endMin) {
            if (has(today) && min >= s.startMin && min < s.endMin) toMillis(midnight.plusMinutes(s.endMin.toLong())) else null
        } else {
            when {
                has(today) && min >= s.startMin -> toMillis(midnight.plusDays(1).plusMinutes(s.endMin.toLong()))
                has(yesterday) && min < s.endMin -> toMillis(midnight.plusMinutes(s.endMin.toLong()))
                else -> null
            }
        }
    }

    /** The next start time (within 7 days), or null. */
    fun scheduleNextStart(s: Schedule, now: Long): Long? {
        if (!s.enabled || s.days == 0) return null
        val t = local(now)
        for (offset in 0..7) {
            val date = t.toLocalDate().plusDays(offset.toLong())
            val d = date.dayOfWeek.value - 1
            if (s.days and (1 shl d) == 0) continue
            val start = date.atStartOfDay().plusMinutes(s.startMin.toLong())
            if (start.isAfter(t)) return toMillis(start)
        }
        return null
    }

    fun focusActive(s: OdakState, now: Long): Boolean = s.focus?.let { now < it.endAt } ?: false

    fun activeSchedules(s: OdakState, now: Long): List<Pair<Schedule, Long>> =
        s.schedules.mapNotNull { sc -> scheduleActiveUntil(sc, now)?.let { sc to it } }

    /** The schedule that starts next, and when. */
    fun nextSchedule(s: OdakState, now: Long): Pair<Schedule, Long>? =
        s.schedules.mapNotNull { sc -> scheduleNextStart(sc, now)?.let { sc to it } }.minByOrNull { it.second }

    /** Is a focus session, a schedule or the morning focus turning blocking on right now? */
    fun blockingActive(s: OdakState, now: Long): Boolean =
        focusActive(s, now) || activeSchedules(s, now).isNotEmpty() || Morning.activeUntil(s, now) != null

    /** Is strict mode applying its locks right now? */
    fun strictLocked(s: OdakState, now: Long): Boolean =
        s.strict.enabled && blockingActive(s, now) && now >= s.strictPausedUntil

    fun appReason(s: OdakState, pkg: String, now: Long, usage: UsageToday?): BlockReason? {
        if ((s.allowances[pkg] ?: 0L) > now) return null
        if (pkg in s.blockedApps) {
            s.focus?.takeIf { now < it.endAt }?.let {
                return BlockReason(BlockKind.FOCUS, it.endAt)
            }
            val schedule = activeSchedules(s, now).maxByOrNull { it.second }
            // An app that is always blocked does not open when the morning ends, so it keeps its own reason.
            val morning = if (pkg in s.focusApps) Morning.activeUntil(s, now) else null
            if (morning != null && morning > (schedule?.second ?: 0L)) return BlockReason(BlockKind.MORNING, morning)
            schedule?.let { (sc, until) ->
                return BlockReason(BlockKind.SCHEDULE, until, schedule = sc.name)
            }
            if (pkg !in s.focusApps) return BlockReason(BlockKind.ALWAYS, null)
        }
        Breaks.active(s, pkg, now)?.let { return BlockReason(BlockKind.BREAK, it.endAt) }
        val limit = s.limits[pkg] ?: return null
        if (usage == null) return null
        val tomorrow = toMillis(local(now).toLocalDate().plusDays(1).atStartOfDay())
        if (limit.minutes > 0 && usage.millis(pkg) >= limit.minutes * 60_000L) {
            return BlockReason(BlockKind.LIMIT_TIME, tomorrow, limit = limit.minutes)
        }
        if (limit.opens > 0 && usage.opens(pkg) > limit.opens) {
            return BlockReason(BlockKind.LIMIT_OPENS, tomorrow, limit = limit.opens)
        }
        if (limit.opensPerHour > 0) {
            // Opens in the last 60 min, without the current one (the current session may have started a few seconds ago).
            val earlier = usage.startsOf(pkg).filter { it in (now - HOUR_MS)..(now - 5_000) }.sorted()
            if (earlier.size >= limit.opensPerHour) {
                val until = earlier[earlier.size - limit.opensPerHour] + HOUR_MS
                return BlockReason(BlockKind.LIMIT_HOURLY, until, limit = limit.opensPerHour)
            }
        }
        return null
    }

    /** Is this feed blocked right now? */
    fun shortsBlocked(s: OdakState, sf: ShortForm, now: Long): Boolean =
        sf.key in s.shortsBlocked && (sf.key !in s.focusShorts || blockingActive(s, now))

    /** Those of the given sites or words that apply right now. */
    private fun activeNames(s: OdakState, names: List<String>, now: Long): List<String> =
        if (s.focusSites.isEmpty() || blockingActive(s, now)) names else names.filter { it !in s.focusSites }

    fun domainBlocked(s: OdakState, domain: String, now: Long): Boolean {
        val d = domain.lowercase().trimEnd('.')
        if (activeNames(s, s.blockedSites, now).any { site -> d == site || d.endsWith(".$site") }) return true
        return activeNames(s, s.keywords, now).any { it.isNotBlank() && d.contains(it.lowercase()) }
    }

    /** Is the text in the browser's address bar blocked? (keywords also match the path) */
    fun urlBlocked(s: OdakState, url: String, now: Long): String? {
        val u = url.lowercase().trim()
        val host = u.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':')
        if (host.isNotEmpty() && host.contains('.')) {
            activeNames(s, s.blockedSites, now).firstOrNull { host == it || host.endsWith(".$it") }?.let { return it }
        }
        return activeNames(s, s.keywords, now).firstOrNull { it.isNotBlank() && u.contains(it.lowercase()) }
    }

    fun blockEndsAt(s: OdakState, now: Long): Long? {
        val times = buildList {
            s.focus?.takeIf { now < it.endAt }?.let { add(it.endAt) }
            activeSchedules(s, now).forEach { add(it.second) }
            Morning.activeUntil(s, now)?.let { add(it) }
        }
        return times.maxOrNull()
    }

    fun normalizeDomain(input: String): String? {
        var d = input.trim().lowercase()
        d = d.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        d = d.substringBefore('/').substringBefore('?').substringBefore(':').trimEnd('.')
        return if (Regex("^[a-z0-9.-]+\\.[a-z]{2,}$").matches(d)) d else null
    }
}

/** User actions: change the state while respecting the locks of strict mode. */
class Actions(private val store: Store) {
    private val now get() = System.currentTimeMillis()
    private val s get() = store.current

    fun locked(): Boolean = Rules.strictLocked(s, now)
    fun lockedList(): Boolean = locked() && s.strict.lockList
    fun lockedRules(): Boolean = locked() && s.strict.lockRules
    fun lockedSession(): Boolean = locked() && s.strict.lockSession

    fun startFocus(minutes: Int) = store.update {
        val t = now
        it.copy(focus = FocusSession(t, t + minutes * 60_000L), focusMinutes = minutes)
    }

    /** Ends the session; returns false if strict mode has locked it. */
    fun endFocus(): Boolean {
        val f = s.focus ?: return true
        if (now < f.endAt && lockedSession()) return false
        store.update { it.copy(focus = null, focusHistory = it.focusHistory + FocusRecord(f.startAt, f.endAt, minOf(now, f.endAt))) }
        return true
    }

    /** Moves an expired session to the history. */
    fun settleFocus() {
        val f = s.focus ?: return
        if (now >= f.endAt) store.update {
            it.copy(focus = null, focusHistory = it.focusHistory + FocusRecord(f.startAt, f.endAt, f.endAt))
        }
    }

    /**
     * A block is on one of two lists: always, or [focusOnly] (only during focus sessions and schedules).
     * Removing a block or moving it from "always" to the focus list loosens it; returns false while strict mode is locked.
     */
    fun setBlockedApp(pkg: String, blocked: Boolean, focusOnly: Boolean = false): Boolean {
        if ((!blocked || (s.appAlwaysBlocked(pkg) && focusOnly)) && lockedList()) return false
        store.update {
            it.copy(
                blockedApps = if (blocked) it.blockedApps + pkg else it.blockedApps - pkg,
                focusApps = if (blocked && focusOnly) it.focusApps + pkg else it.focusApps - pkg,
            )
        }
        return true
    }

    fun setShortBlocked(key: String, on: Boolean, focusOnly: Boolean = false): Boolean {
        val always = key in s.shortsBlocked && key !in s.focusShorts
        if ((!on || (always && focusOnly)) && lockedList()) return false
        store.update {
            it.copy(
                shortsBlocked = if (on) it.shortsBlocked + key else it.shortsBlocked - key,
                focusShorts = if (on && focusOnly) it.focusShorts + key else it.focusShorts - key,
            )
        }
        return true
    }

    /** Adds the typed text as a site (if it looks like a domain) or as a word; returns the added name, or null if it cannot be added. */
    fun addName(text: String, focusOnly: Boolean = false): String? {
        val site = Rules.normalizeDomain(text)
        val name = site ?: text.trim().lowercase()
        if (name.length < 2) return null
        val always = (name in s.blockedSites || name in s.keywords) && name !in s.focusSites
        if (always && focusOnly && lockedList()) return null
        store.update {
            it.copy(
                blockedSites = if (site != null && name !in it.blockedSites) it.blockedSites + name else it.blockedSites,
                keywords = if (site == null && name !in it.keywords) it.keywords + name else it.keywords,
                focusSites = if (focusOnly) it.focusSites + name else it.focusSites - name,
            )
        }
        return name
    }

    /** Removes a site or word block. */
    fun removeName(name: String): Boolean {
        if (lockedList()) return false
        store.update { it.copy(blockedSites = it.blockedSites - name, keywords = it.keywords - name, focusSites = it.focusSites - name) }
        return true
    }

    /** Saves the schedule; in strict mode only adding a new one is allowed. */
    fun saveSchedule(sc: Schedule): Boolean {
        val exists = s.schedules.any { it.id == sc.id }
        if (exists && lockedRules()) return false
        store.update { st ->
            st.copy(schedules = if (exists) st.schedules.map { if (it.id == sc.id) sc else it } else st.schedules + sc)
        }
        return true
    }

    fun setScheduleEnabled(id: String, enabled: Boolean): Boolean {
        if (!enabled && lockedRules()) return false
        store.update { st -> st.copy(schedules = st.schedules.map { if (it.id == id) it.copy(enabled = enabled) else it }) }
        return true
    }

    fun deleteSchedule(id: String): Boolean {
        if (lockedRules()) return false
        store.update { st -> st.copy(schedules = st.schedules.filterNot { it.id == id }) }
        return true
    }

    /** Changes the morning focus; while strict mode is locked it can only be turned on. */
    fun updateMorning(transform: (MorningFocus) -> MorningFocus): Boolean {
        if (s.morning.enabled && lockedRules()) return false
        store.update { it.copy(morning = transform(it.morning)) }
        return true
    }

    /** Starts the morning focus if the phone is used for the first time after sleep. */
    fun startMorningIfDue(lastUseAt: Long, now: Long): Boolean {
        val m = s.morning
        if (!Morning.shouldStart(m, lastUseAt, now)) return false
        store.update { it.copy(morning = m.copy(startedAt = now, endAt = now + m.minutes * 60_000L, lastUseAt = now)) }
        return true
    }

    /** Ends the morning focus for today; returns false if strict mode has locked it. */
    fun endMorning(): Boolean {
        if (lockedSession()) return false
        store.update { it.copy(morning = it.morning.copy(endAt = minOf(now, it.morning.endAt))) }
        return true
    }

    fun saveLimit(pkg: String, minutes: Int, opens: Int, perHour: Int = 0): Boolean {
        val old = s.limits[pkg]
        fun looser(o: Int, n: Int) = o > 0 && (n == 0 || n > o)
        val loosens = old != null && (looser(old.minutes, minutes) || looser(old.opens, opens) || looser(old.opensPerHour, perHour))
        if (loosens && lockedRules()) return false
        val limit = dev.odak.data.AppLimit(pkg, minutes, opens, perHour)
        store.update { st -> st.copy(limits = if (limit.isEmpty) st.limits - pkg else st.limits + (pkg to limit)) }
        return true
    }

    /** Turning smart breaks off loosens a rule. */
    fun setBreaksEnabled(on: Boolean): Boolean {
        if (!on && lockedRules()) return false
        store.update { it.copy(breaks = it.breaks.copy(enabled = on)) }
        return true
    }

    /** Adding an app also turns smart breaks on. */
    fun setBreakApp(pkg: String, on: Boolean, usualMin: Int = 0): Boolean {
        if (!on && lockedRules()) return false
        store.update {
            val b = it.breaks
            it.copy(breaks = if (on) b.copy(enabled = true, apps = b.apps + (pkg to usualMin)) else b.copy(apps = b.apps - pkg))
        }
        return true
    }

    /** Refreshes the usual run of the chosen apps; what is known is kept if there is too little new data. */
    fun learnHabits(habits: Map<String, Habit>) = store.update {
        it.copy(breaks = it.breaks.copy(apps = it.breaks.apps.mapValues { (p, old) -> habits[p]?.usualMin?.takeIf { m -> m > 0 } ?: old }))
    }

    /** Starts a break if the current run has reached the limit; returns the reason to block, or null. */
    fun startBreakIfDue(pkg: String, run: Run, now: Long): BlockReason? {
        val st = s
        if (!st.breaks.watches(pkg) || (st.allowances[pkg] ?: 0L) > now) return null
        val extraEnd = st.breaks.extras[pkg]?.let { it + Breaks.EXTRA_MS } ?: 0L
        if (extraEnd > now) return null
        // After "5 more minutes" the break starts again even if the time on the block screen had ended the run.
        if (run.start >= extraEnd && Breaks.timeLeft(st, pkg, run) > 0) return null
        val end = now + Breaks.lengthMinutes(st, pkg, now) * 60_000L
        val record = BreakRecord(pkg, now, end, (run.ms / 60_000L).toInt(), st.breaks.apps[pkg] ?: 0)
        store.update {
            // Summary looks back a month at most.
            val kept = it.breaks.records.filter { r -> r.startAt > now - 40 * 86_400_000L }
            it.copy(breaks = it.breaks.copy(records = kept + record))
        }
        return BlockReason(BlockKind.BREAK, end)
    }

    /** Puts the running break off for 5 minutes; it does not count as a break until it starts again. */
    fun takeExtra(pkg: String): Boolean {
        val t = now
        if (!Breaks.canTakeExtra(s, pkg, t)) return false
        store.update {
            val b = it.breaks
            it.copy(breaks = b.copy(extras = b.extras + (pkg to t), records = b.records.filterNot { r -> r.pkg == pkg && r.endAt > t }))
        }
        return true
    }

    fun setStrictEnabled(enabled: Boolean): Boolean {
        if (!enabled && locked()) return false
        store.update { it.copy(strict = it.strict.copy(enabled = enabled)) }
        return true
    }

    /** Changes the strict mode settings; while locked they can only be made stricter. */
    fun updateStrict(transform: (dev.odak.data.StrictConfig) -> dev.odak.data.StrictConfig): Boolean {
        val old = s.strict
        val new = transform(old)
        val loosens = (old.lockSession && !new.lockSession) || (old.lockList && !new.lockList) ||
            (old.lockRules && !new.lockRules) || (old.lockSettings && !new.lockSettings) ||
            (old.lockUninstall && !new.lockUninstall) || (old.lockClock && !new.lockClock) ||
            new.escape.ordinal > old.escape.ordinal
        if (loosens && locked()) return false
        store.update { it.copy(strict = new) }
        return true
    }

    fun requestUnlockWait() = store.update { it.copy(unlockRequestAt = now) }
    fun cancelUnlock() = store.update { it.copy(unlockRequestAt = null) }

    /** Suspends strict mode for 15 min once the waiting time is over. */
    fun completeUnlockIfReady(): Boolean {
        val req = s.unlockRequestAt ?: return false
        if (s.strict.escape != EscapeMode.WAIT || now - req < Rules.UNLOCK_WAIT_MS) return false
        store.update { it.copy(unlockRequestAt = null, strictPausedUntil = now + Rules.STRICT_PAUSE_MS) }
        return true
    }

    fun unlockByTyping() {
        if (s.strict.escape == EscapeMode.TYPE) {
            store.update { it.copy(strictPausedUntil = now + Rules.STRICT_PAUSE_MS) }
        }
    }

    fun grantAllowance(pkg: String) = store.update {
        it.copy(allowances = it.allowances.filterValues { v -> v > now } + (pkg to now + Rules.ALLOWANCE_MS))
    }
}
