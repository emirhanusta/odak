package dev.odak.data

import dev.odak.core.ShortForm
import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * All settings of the app are kept in a single JSON file. The data is small, so instead of a database
 * a StateFlow in memory and a file write on every change are enough.
 */
class Store(context: Context) {
    private val file = File(context.filesDir, "state.json")
    private val _state = MutableStateFlow(load())
    val state: StateFlow<OdakState> = _state.asStateFlow()
    val current: OdakState get() = _state.value

    @Synchronized
    fun update(transform: (OdakState) -> OdakState) {
        val next = transform(_state.value)
        if (next == _state.value) return
        _state.value = next
        save(next)
    }

    fun recordAttempt(key: String, now: Long = System.currentTimeMillis()) = update { s ->
        val day = dayKey(now)
        val today = s.attempts[day].orEmpty()
        val updated = s.attempts + (day to (today + (key to (today[key] ?: 0) + 1)))
        // Drop records older than 40 days
        val cutoff = LocalDate.now().minusDays(40).toString()
        s.copy(attempts = updated.filterKeys { it >= cutoff })
    }

    fun attemptsToday(key: String): Int = current.attempts[dayKey(System.currentTimeMillis())]?.get(key) ?: 0

    private fun load(): OdakState = try {
        if (file.exists()) fromJson(JSONObject(file.readText())) else OdakState()
    } catch (e: Exception) {
        OdakState()
    }

    private fun save(s: OdakState) {
        val tmp = File(file.parentFile, "state.json.tmp")
        tmp.writeText(toJson(s).toString())
        tmp.renameTo(file)
    }

    companion object {
        /** 0.7.2 and older also saved the default message; it counts as empty so that it follows the language. */
        private const val OLD_DEFAULT_MESSAGE = "Bir nefes al. Buraya neden geldin?"

        fun dayKey(millis: Long): String =
            java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()

        fun toJson(s: OdakState): JSONObject = JSONObject().apply {
            put("blockedApps", JSONArray(s.blockedApps.toList()))
            put("blockedSites", JSONArray(s.blockedSites))
            put("keywords", JSONArray(s.keywords))
            put("schedules", JSONArray(s.schedules.map {
                JSONObject().put("id", it.id).put("name", it.name).put("start", it.startMin)
                    .put("end", it.endMin).put("days", it.days).put("enabled", it.enabled)
            }))
            put("limits", JSONArray(s.limits.values.map {
                JSONObject().put("pkg", it.pkg).put("minutes", it.minutes).put("opens", it.opens).put("perHour", it.opensPerHour)
            }))
            put("strict", JSONObject().apply {
                val c = s.strict
                put("enabled", c.enabled); put("lockSession", c.lockSession); put("lockList", c.lockList)
                put("lockRules", c.lockRules); put("lockSettings", c.lockSettings)
                put("lockUninstall", c.lockUninstall); put("lockClock", c.lockClock); put("escape", c.escape.name)
            })
            s.focus?.let { put("focus", JSONObject().put("start", it.startAt).put("end", it.endAt)) }
            put("focusHistory", JSONArray(s.focusHistory.takeLast(300).map {
                JSONObject().put("start", it.startAt).put("planned", it.plannedEndAt).put("ended", it.endedAt)
            }))
            put("allowances", JSONObject(s.allowances.mapValues { it.value }))
            s.unlockRequestAt?.let { put("unlockRequestAt", it) }
            put("strictPausedUntil", s.strictPausedUntil)
            put("siteFilterEnabled", s.siteFilterEnabled)
            put("shortsBlocked", JSONArray(s.shortsBlocked.toList()))
            put("focusApps", JSONArray(s.focusApps.toList()))
            put("focusSites", JSONArray(s.focusSites.toList()))
            put("focusShorts", JSONArray(s.focusShorts.toList()))
            put("suggestedApps", JSONArray(s.suggestedApps))
            put("hideSiteNames", s.hideSiteNames)
            put("focusMinutes", s.focusMinutes)
            put("breaks", JSONObject().apply {
                val b = s.breaks
                put("enabled", b.enabled); put("apps", JSONObject(b.apps)); put("extras", JSONObject(b.extras))
                put("records", JSONArray(b.records.map {
                    JSONObject().put("pkg", it.pkg).put("start", it.startAt).put("end", it.endAt).put("ran", it.ranMin).put("usual", it.usualMin)
                }))
            })
            put("morning", JSONObject().apply {
                val m = s.morning
                put("enabled", m.enabled); put("minutes", m.minutes); put("from", m.fromMin); put("to", m.toMin); put("days", m.days)
                put("started", m.startedAt); put("end", m.endAt); put("lastUse", m.lastUseAt)
            })
            put("message", s.message)
            put("attempts", JSONObject().apply {
                s.attempts.forEach { (day, m) -> put(day, JSONObject(m.mapValues { it.value })) }
            })
            put("onboardingDone", s.onboardingDone)
        }

        fun fromJson(o: JSONObject): OdakState {
            fun JSONArray?.strings(): List<String> =
                if (this == null) emptyList() else List(length()) { getString(it) }
            fun JSONArray?.objects(): List<JSONObject> =
                if (this == null) emptyList() else List(length()) { getJSONObject(it) }
            fun JSONObject?.longMap(): Map<String, Long> =
                if (this == null) emptyMap() else keys().asSequence().associateWith { getLong(it) }

            // In 0.6.3 and older the split was one switch for the whole list: if it was off, everything moves to the focus list.
            fun focusOnly(key: String, oldFlag: String, vararg lists: String): Set<String> = when {
                o.has(key) -> o.optJSONArray(key).strings().toSet()
                o.optBoolean(oldFlag, true) -> emptySet()
                else -> lists.flatMap { o.optJSONArray(it).strings() }.toSet()
            }

            val st = o.optJSONObject("strict")
            return OdakState(
                blockedApps = o.optJSONArray("blockedApps").strings().toSet(),
                blockedSites = o.optJSONArray("blockedSites").strings(),
                keywords = o.optJSONArray("keywords").strings(),
                schedules = o.optJSONArray("schedules").objects().map {
                    Schedule(it.getString("id"), it.getString("name"), it.getInt("start"),
                        it.getInt("end"), it.getInt("days"), it.optBoolean("enabled", true))
                },
                limits = o.optJSONArray("limits").objects().associate {
                    it.getString("pkg") to AppLimit(it.getString("pkg"), it.optInt("minutes"), it.optInt("opens"), it.optInt("perHour"))
                },
                strict = if (st == null) StrictConfig() else StrictConfig(
                    enabled = st.optBoolean("enabled"),
                    lockSession = st.optBoolean("lockSession", true),
                    lockList = st.optBoolean("lockList", true),
                    lockRules = st.optBoolean("lockRules", true),
                    lockSettings = st.optBoolean("lockSettings", true),
                    lockUninstall = st.optBoolean("lockUninstall", true),
                    lockClock = st.optBoolean("lockClock", false),
                    escape = runCatching { EscapeMode.valueOf(st.optString("escape")) }.getOrDefault(EscapeMode.WAIT),
                ),
                focus = o.optJSONObject("focus")?.let { FocusSession(it.getLong("start"), it.getLong("end")) },
                focusHistory = o.optJSONArray("focusHistory").objects().map {
                    FocusRecord(it.getLong("start"), it.getLong("planned"), it.getLong("ended"))
                },
                allowances = o.optJSONObject("allowances").longMap(),
                unlockRequestAt = if (o.has("unlockRequestAt")) o.getLong("unlockRequestAt") else null,
                strictPausedUntil = o.optLong("strictPausedUntil"),
                siteFilterEnabled = o.optBoolean("siteFilterEnabled"),
                // A feed that this version does not know must not look enabled or be counted.
                shortsBlocked = o.optJSONArray("shortsBlocked").strings().filter { ShortForm.byKey(it) != null }.toSet(),
                focusApps = focusOnly("focusApps", "appsAlways", "blockedApps"),
                focusSites = focusOnly("focusSites", "sitesAlways", "blockedSites", "keywords"),
                focusShorts = focusOnly("focusShorts", "shortsAlways", "shortsBlocked"),
                suggestedApps = o.optJSONArray("suggestedApps")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
                hideSiteNames = o.optBoolean("hideSiteNames", true),
                focusMinutes = o.optInt("focusMinutes", 45),
                breaks = o.optJSONObject("breaks")?.let { b ->
                    SmartBreaks(
                        enabled = b.optBoolean("enabled"),
                        apps = b.optJSONObject("apps").longMap().mapValues { it.value.toInt() },
                        extras = b.optJSONObject("extras").longMap(),
                        records = b.optJSONArray("records").objects().map {
                            BreakRecord(it.getString("pkg"), it.getLong("start"), it.getLong("end"), it.optInt("ran"), it.optInt("usual"))
                        },
                    )
                } ?: SmartBreaks(),
                morning = o.optJSONObject("morning")?.let { m ->
                    MorningFocus(m.optBoolean("enabled"), m.optInt("minutes", 15), m.optInt("from", 300), m.optInt("to", 720), m.optInt("days", 31),
                        m.optLong("started"), m.optLong("end"), m.optLong("lastUse"))
                } ?: MorningFocus(),
                message = o.optString("message").takeIf { it != OLD_DEFAULT_MESSAGE }.orEmpty(),
                attempts = o.optJSONObject("attempts")?.let { a ->
                    a.keys().asSequence().associateWith { day ->
                        val m = a.getJSONObject(day)
                        m.keys().asSequence().associateWith { m.getInt(it) }
                    }
                } ?: emptyMap(),
                onboardingDone = o.optBoolean("onboardingDone"),
            )
        }
    }
}
