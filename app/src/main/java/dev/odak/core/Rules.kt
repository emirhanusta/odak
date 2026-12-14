package dev.odak.core

import dev.odak.data.BlockKind
import dev.odak.data.BlockReason
import dev.odak.data.EscapeMode
import dev.odak.data.FocusRecord
import dev.odak.data.FocusSession
import dev.odak.data.OdakState
import dev.odak.data.Schedule
import dev.odak.data.Store
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Ne zaman neyin engelli olduğuna karar veren saf kurallar. */
object Rules {
    const val HOUR_MS = 3_600_000L
    const val UNLOCK_WAIT_MS = 10 * 60_000L
    const val STRICT_PAUSE_MS = 15 * 60_000L
    const val ALLOWANCE_MS = 5 * 60_000L

    private fun local(now: Long): LocalDateTime =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())

    private fun toMillis(t: LocalDateTime): Long = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Pazartesi = 0 */
    private fun dayIndex(t: LocalDateTime): Int = t.dayOfWeek.value - 1

    /** Program şu an açıksa bitiş anını, değilse null döner. */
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

    /** Bir sonraki başlangıç anı (7 gün içinde), yoksa null. */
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

    /** Odak oturumu ya da bir program şu an engellemeyi açıyor mu? */
    fun blockingActive(s: OdakState, now: Long): Boolean =
        focusActive(s, now) || activeSchedules(s, now).isNotEmpty()

    /** Sıkı mod şu an kilitleri uyguluyor mu? */
    fun strictLocked(s: OdakState, now: Long): Boolean =
        s.strict.enabled && blockingActive(s, now) && now >= s.strictPausedUntil

    fun appReason(s: OdakState, pkg: String, now: Long, usage: UsageToday?): BlockReason? {
        if ((s.allowances[pkg] ?: 0L) > now) return null
        if (pkg in s.blockedApps) {
            s.focus?.takeIf { now < it.endAt }?.let {
                return BlockReason(BlockKind.FOCUS, "Odak oturumu", it.endAt)
            }
            activeSchedules(s, now).maxByOrNull { it.second }?.let { (sc, until) ->
                return BlockReason(BlockKind.SCHEDULE, "“${sc.name}” kuralı", until)
            }
            if (s.appsAlways) return BlockReason(BlockKind.ALWAYS, "Engel listende", null)
        }
        val limit = s.limits[pkg] ?: return null
        if (usage == null) return null
        val tomorrow = toMillis(local(now).toLocalDate().plusDays(1).atStartOfDay())
        if (limit.minutes > 0 && usage.millis(pkg) >= limit.minutes * 60_000L) {
            return BlockReason(BlockKind.LIMIT_TIME, "Günlük ${limit.minutes} dk limitin doldu", tomorrow)
        }
        if (limit.opens > 0 && usage.opens(pkg) > limit.opens) {
            return BlockReason(BlockKind.LIMIT_OPENS, "Günlük ${limit.opens} açılış limitin doldu", tomorrow)
        }
        if (limit.opensPerHour > 0) {
            // Şu anki açılış hariç son 60 dk'daki açılışlar (şimdiki oturum birkaç sn önce başlamış olabilir).
            val earlier = usage.startsOf(pkg).filter { it in (now - HOUR_MS)..(now - 5_000) }.sorted()
            if (earlier.size >= limit.opensPerHour) {
                val until = earlier[earlier.size - limit.opensPerHour] + HOUR_MS
                return BlockReason(BlockKind.LIMIT_HOURLY, "Saatte ${limit.opensPerHour} açılış limitin doldu", until)
            }
        }
        return null
    }

    /** Alan adı engelli mi? Engelleme yalnızca odak oturumu veya program açıkken geçerli. */
    /** Bu kısa video bölümü şu an engelli mi? */
    fun shortsBlocked(s: OdakState, sf: ShortForm, now: Long): Boolean =
        sf.key in s.shortsBlocked && (s.shortsAlways || blockingActive(s, now))

    /** Site ve kelime engeli şu an geçerli mi? */
    fun sitesActive(s: OdakState, now: Long): Boolean = s.sitesAlways || blockingActive(s, now)

    fun domainBlocked(s: OdakState, domain: String, now: Long): Boolean {
        if (!sitesActive(s, now)) return false
        val d = domain.lowercase().trimEnd('.')
        if (s.blockedSites.any { site -> d == site || d.endsWith(".$site") }) return true
        return s.keywords.any { it.isNotBlank() && d.contains(it.lowercase()) }
    }

    /** Tarayıcı adres çubuğundaki metin engelli mi? (anahtar kelimeler yoldaki metni de yakalar) */
    fun urlBlocked(s: OdakState, url: String, now: Long): String? {
        if (!sitesActive(s, now)) return null
        val u = url.lowercase().trim()
        val host = u.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':')
        if (host.isNotEmpty() && host.contains('.')) {
            s.blockedSites.firstOrNull { host == it || host.endsWith(".$it") }?.let { return it }
        }
        return s.keywords.firstOrNull { it.isNotBlank() && u.contains(it.lowercase()) }
    }

    fun blockEndsAt(s: OdakState, now: Long): Long? {
        val times = buildList {
            s.focus?.takeIf { now < it.endAt }?.let { add(it.endAt) }
            activeSchedules(s, now).forEach { add(it.second) }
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

/** Kullanıcı eylemleri: sıkı mod kilitlerine uyarak durumu değiştirir. */
class Actions(private val store: Store) {
    private val now get() = System.currentTimeMillis()
    private val s get() = store.current

    fun locked(): Boolean = Rules.strictLocked(s, now)
    fun lockedList(): Boolean = locked() && s.strict.lockList
    fun lockedRules(): Boolean = locked() && s.strict.lockRules
    fun lockedSession(): Boolean = locked() && s.strict.lockSession

    fun startFocus(minutes: Int) = store.update {
        val t = now
        it.copy(focus = FocusSession(t, t + minutes * 60_000L))
    }

    /** Oturumu bitirir; sıkı mod kilitliyse false döner. */
    fun endFocus(): Boolean {
        val f = s.focus ?: return true
        if (now < f.endAt && lockedSession()) return false
        store.update { it.copy(focus = null, focusHistory = it.focusHistory + FocusRecord(f.startAt, f.endAt, minOf(now, f.endAt))) }
        return true
    }

    /** Süresi dolan oturumu tarihçeye taşır. */
    fun settleFocus() {
        val f = s.focus ?: return
        if (now >= f.endAt) store.update {
            it.copy(focus = null, focusHistory = it.focusHistory + FocusRecord(f.startAt, f.endAt, f.endAt))
        }
    }

    fun setBlockedApp(pkg: String, blocked: Boolean): Boolean {
        if (!blocked && lockedList()) return false
        store.update { it.copy(blockedApps = if (blocked) it.blockedApps + pkg else it.blockedApps - pkg) }
        return true
    }

    fun setShortBlocked(key: String, on: Boolean): Boolean {
        if (!on && lockedList()) return false
        store.update { it.copy(shortsBlocked = if (on) it.shortsBlocked + key else it.shortsBlocked - key) }
        return true
    }

    fun setShortsAlways(on: Boolean): Boolean {
        if (!on && lockedList()) return false
        store.update { it.copy(shortsAlways = on) }
        return true
    }

    fun setSitesAlways(on: Boolean): Boolean {
        if (!on && lockedList()) return false
        store.update { it.copy(sitesAlways = on) }
        return true
    }

    fun addSite(domain: String): Boolean {
        val d = Rules.normalizeDomain(domain) ?: return false
        store.update { if (d in it.blockedSites) it else it.copy(blockedSites = it.blockedSites + d) }
        return true
    }

    fun removeSite(domain: String): Boolean {
        if (lockedList()) return false
        store.update { it.copy(blockedSites = it.blockedSites - domain) }
        return true
    }

    fun addKeyword(k: String) {
        val w = k.trim().lowercase()
        if (w.length >= 2) store.update { if (w in it.keywords) it else it.copy(keywords = it.keywords + w) }
    }

    fun removeKeyword(k: String): Boolean {
        if (lockedList()) return false
        store.update { it.copy(keywords = it.keywords - k) }
        return true
    }

    /** Programı kaydeder; sıkı modda yalnızca yeni program eklemek serbesttir. */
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

    fun saveLimit(pkg: String, minutes: Int, opens: Int, perHour: Int = 0): Boolean {
        val old = s.limits[pkg]
        fun looser(o: Int, n: Int) = o > 0 && (n == 0 || n > o)
        val loosens = old != null && (looser(old.minutes, minutes) || looser(old.opens, opens) || looser(old.opensPerHour, perHour))
        if (loosens && lockedRules()) return false
        val limit = dev.odak.data.AppLimit(pkg, minutes, opens, perHour)
        store.update { st -> st.copy(limits = if (limit.isEmpty) st.limits - pkg else st.limits + (pkg to limit)) }
        return true
    }

    fun setAppsAlways(on: Boolean): Boolean {
        if (!on && lockedList()) return false
        store.update { it.copy(appsAlways = on) }
        return true
    }

    fun setStrictEnabled(enabled: Boolean): Boolean {
        if (!enabled && locked()) return false
        store.update { it.copy(strict = it.strict.copy(enabled = enabled)) }
        return true
    }

    /** Sıkı mod ayarlarını değiştirir; kilitliyken yalnızca daha sıkı hale getirilebilir. */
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

    /** Bekleme süresi dolduysa sıkı modu 15 dk askıya alır. */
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
