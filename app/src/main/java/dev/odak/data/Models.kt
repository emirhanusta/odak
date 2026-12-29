package dev.odak.data

import dev.odak.R
import dev.odak.tr
import dev.odak.trn
import java.util.UUID

/** Haftanın günleri bit maskesi: Pazartesi = bit 0 ... Pazar = bit 6. */
data class Schedule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val startMin: Int,
    val endMin: Int,
    val days: Int,
    val enabled: Boolean = true,
)

/** Limitler: bir alan 0 ise o limit yok demektir. [opensPerHour] son 60 dakikadaki açılışları sınırlar. */
data class AppLimit(
    val pkg: String,
    val minutes: Int = 0,
    val opens: Int = 0,
    val opensPerHour: Int = 0,
) {
    val isEmpty: Boolean get() = minutes <= 0 && opens <= 0 && opensPerHour <= 0

    /** Ekranda gösterilen kısa özet, ör. "Günde 30 dk · saatte 3 açılış". */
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

data class OdakState(
    val blockedApps: Set<String> = emptySet(),
    val blockedSites: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    val schedules: List<Schedule> = emptyList(),
    val limits: Map<String, AppLimit> = emptyMap(),
    val strict: StrictConfig = StrictConfig(),
    val focus: FocusSession? = null,
    val focusHistory: List<FocusRecord> = emptyList(),
    /** pkg -> bu zamana kadar izinli */
    val allowances: Map<String, Long> = emptyMap(),
    /** Sıkı moddan bekleyerek çıkma isteğinin başladığı an. */
    val unlockRequestAt: Long? = null,
    /** Sıkı modun kilitlerinin bu ana kadar askıda olduğu an. */
    val strictPausedUntil: Long = 0,
    val siteFilterEnabled: Boolean = false,
    /** Engellenen kısa video bölümleri ([dev.odak.core.ShortForm.key]). */
    val shortsBlocked: Set<String> = emptySet(),
    /** Engellerden yalnızca odak oturumu ya da program sırasında geçerli olanlar; geri kalanı her zaman geçerlidir. */
    val focusApps: Set<String> = emptySet(),
    /** Aynı ayrım site ve kelimeler için. */
    val focusSites: Set<String> = emptySet(),
    /** Aynı ayrım kısa video bölümleri için. */
    val focusShorts: Set<String> = emptySet(),
    /** Engel ekranında "bunun yerine" önerilen uygulamalar (en fazla 2). */
    val suggestedApps: List<String> = emptyList(),
    /** Site ve kelime adları listede ve engel ekranında yıldızla gizlensin mi? */
    val hideSiteNames: Boolean = true,
    /** Engel ekranındaki mesaj; boşsa seçili dildeki hazır mesaj gösterilir ([messageText]). */
    val message: String = "",
    /** gün (yyyy-MM-dd) -> pkg (veya site:alanadı) -> engellenen deneme sayısı */
    val attempts: Map<String, Map<String, Int>> = emptyMap(),
    val onboardingDone: Boolean = false,
    /** Odak oturumu için en son seçilen süre, dakika. */
    val focusMinutes: Int = 45,
) {
    val messageText: String get() = message.ifBlank { tr(R.string.take_a_breath_why_did_you) }

    fun appAlwaysBlocked(pkg: String): Boolean = pkg in blockedApps && pkg !in focusApps
}

enum class BlockKind { FOCUS, SCHEDULE, ALWAYS, LIMIT_TIME, LIMIT_OPENS, LIMIT_HOURLY }

data class BlockReason(
    val kind: BlockKind,
    /** Engelin biteceği an; bilinmiyorsa null. */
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
        BlockKind.LIMIT_HOURLY -> trn(R.plurals.hourly_limit_of_opens_reached, limit)
    }
}

/** Gizlenen site ya da kelime: harfler yıldız olur, nokta kalır ki site kelimeden ayrılabilsin. */
fun maskName(name: String): String = name.map { if (it == '.') '.' else '*' }.joinToString("")
