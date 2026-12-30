package dev.odak.data

import dev.odak.R
import dev.odak.tr
import dev.odak.trn
import java.util.UUID

/** Weekday bit mask: Monday = bit 0 ... Sunday = bit 6. */
data class Schedule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val startMin: Int,
    val endMin: Int,
    val days: Int,
    val enabled: Boolean = true,
)

/** Limits: a field of 0 means there is no such limit. [opensPerHour] limits the opens in the last 60 minutes. */
data class AppLimit(
    val pkg: String,
    val minutes: Int = 0,
    val opens: Int = 0,
    val opensPerHour: Int = 0,
) {
    val isEmpty: Boolean get() = minutes <= 0 && opens <= 0 && opensPerHour <= 0

    /** Short summary shown on screen, e.g. "30 min a day · 3 opens an hour". */
    fun summary(): String = listOfNotNull(
        minutes.takeIf { it > 0 }?.let { tr(R.string.min_a_day, it) },
        opens.takeIf { it > 0 }?.let { trn(R.plurals.opens_a_day, it) },
        opensPerHour.takeIf { it > 0 }?.let { trn(R.plurals.opens_an_hour, it) },
    ).joinToString(" · ").replaceFirstChar { it.uppercase() }
}

enum class EscapeMode { NONE, WAIT, TYPE }

data class StrictConfig(
    val enabled: Boolean = false,
    val lockSession: Boolean = true,
    val lockList: Boolean = true,
    val lockRules: Boolean = true,
    val lockSettings: Boolean = true,
    val lockUninstall: Boolean = true,
    val lockClock: Boolean = false,
    val escape: EscapeMode = EscapeMode.WAIT,
)

data class FocusSession(
    val startAt: Long,
    val endAt: Long,
)

data class FocusRecord(
    val startAt: Long,
    val plannedEndAt: Long,
    val endedAt: Long,
) {
    val completed: Boolean get() = endedAt >= plannedEndAt
}

/** One break: [ranMin] is how long the app was used before it, [usualMin] the usual run at that time (0: unknown). */
data class BreakRecord(val pkg: String, val startAt: Long, val endAt: Long, val ranMin: Int, val usualMin: Int)

data class SmartBreaks(
    val enabled: Boolean = false,
    /** pkg -> usual run in minutes, learned from the recent usage; 0 while unknown. */
    val apps: Map<String, Int> = emptyMap(),
    /** pkg -> when "5 more minutes" was last taken. */
    val extras: Map<String, Long> = emptyMap(),
    val records: List<BreakRecord> = emptyList(),
) {
    fun watches(pkg: String): Boolean = enabled && pkg in apps
}

/** A focus that starts by itself when the phone is used for the first time after sleep. */
data class MorningFocus(
    val enabled: Boolean = false,
    val minutes: Int = 15,
    val fromMin: Int = 5 * 60,
    val toMin: Int = 12 * 60,
    val days: Int = 0b0011111,
    /** The last one; it starts at most once a day. */
    val startedAt: Long = 0,
    val endAt: Long = 0,
    /** The last moment the phone was in use, kept so that a restart during the night does not lose it. */
    val lastUseAt: Long = 0,
)

data class OdakState(
    val blockedApps: Set<String> = emptySet(),
    val blockedSites: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val schedules: List<Schedule> = emptyList(),
    val limits: Map<String, AppLimit> = emptyMap(),
    val strict: StrictConfig = StrictConfig(),
    val focus: FocusSession? = null,
    val focusHistory: List<FocusRecord> = emptyList(),
    /** pkg -> allowed until this time */
    val allowances: Map<String, Long> = emptyMap(),
    /** When the request to leave strict mode by waiting started. */
    val unlockRequestAt: Long? = null,
    /** The locks of strict mode are suspended until this time. */
    val strictPausedUntil: Long = 0,
    val siteFilterEnabled: Boolean = false,
    /** Blocked feeds ([dev.odak.core.ShortForm.key]). */
    val shortsBlocked: Set<String> = emptySet(),
    /** The blocks that apply only during a focus session or schedule; the rest always apply. */
    val focusApps: Set<String> = emptySet(),
    /** The same split for sites and words. */
    val focusSites: Set<String> = emptySet(),
    /** The same split for feeds. */
    val focusShorts: Set<String> = emptySet(),
    /** Apps suggested as "do this instead" on the block screen (at most 2). */
    val suggestedApps: List<String> = emptyList(),
    /** Should site and word names be hidden with stars in the list and on the block screen? */
    val hideSiteNames: Boolean = true,
    /** Message on the block screen; if empty, the default one in the selected language is shown ([messageText]). */
    val message: String = "",
    /** day (yyyy-MM-dd) -> pkg (or site:domain) -> number of blocked attempts */
    val attempts: Map<String, Map<String, Int>> = emptyMap(),
    val onboardingDone: Boolean = false,
    /** The last length picked for a focus session, in minutes. */
    val focusMinutes: Int = 45,
    val breaks: SmartBreaks = SmartBreaks(),
    val morning: MorningFocus = MorningFocus(),
) {
    val messageText: String get() = message.ifBlank { tr(R.string.take_a_breath_why_did_you) }

    /** Is there anything that a focus session or a schedule would block? */
    val focusListEmpty: Boolean get() = focusApps.isEmpty() && focusSites.isEmpty() && focusShorts.isEmpty()

    fun appAlwaysBlocked(pkg: String): Boolean = pkg in blockedApps && pkg !in focusApps
}

enum class BlockKind { FOCUS, SCHEDULE, ALWAYS, LIMIT_TIME, LIMIT_OPENS, LIMIT_HOURLY, BREAK, MORNING }

data class BlockReason(
    val kind: BlockKind,
    /** When the block ends; null if unknown. */
    val until: Long?,
    val schedule: String = "",
    val limit: Int = 0,
) {
    val title: String get() = when (kind) {
        BlockKind.FOCUS -> tr(R.string.focus_session)
        BlockKind.SCHEDULE -> tr(R.string.schedule, schedule)
        BlockKind.ALWAYS -> tr(R.string.on_your_block_list)
        BlockKind.LIMIT_TIME -> tr(R.string.daily_limit_of_min_reached, limit)
        BlockKind.LIMIT_OPENS -> trn(R.plurals.daily_limit_of_opens_reached, limit)
        BlockKind.BREAK -> tr(R.string.smart_breaks)
        BlockKind.MORNING -> tr(R.string.morning_focus)
        BlockKind.LIMIT_HOURLY -> trn(R.plurals.hourly_limit_of_opens_reached, limit)
    }
}

/** A hidden site or word: letters become stars, the dot stays so a site can be told from a word. */
fun maskName(name: String): String = name.map { if (it == '.') '.' else '*' }.joinToString("")
