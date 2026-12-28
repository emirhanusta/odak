package dev.odak.data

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
        minutes.takeIf { it > 0 }?.let { "günde $it dk" },
        opens.takeIf { it > 0 }?.let { "günde $it açılış" },
        opensPerHour.takeIf { it > 0 }?.let { "saatte $it açılış" },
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
    /** Siteler ve kelimeler her zaman mı engellensin, yoksa yalnızca odak/program sırasında mı? */
    val sitesAlways: Boolean = true,
    /** Engellenen kısa video bölümleri ([dev.odak.core.ShortForm.key]). */
    val shortsBlocked: Set<String> = emptySet(),
    /** Kısa videolar her zaman mı engellensin, yoksa yalnızca odak/program sırasında mı? */
    val shortsAlways: Boolean = true,
    /** Engel listesindeki uygulamalar her zaman mı engellensin, yoksa yalnızca odak/program sırasında mı? */
    val appsAlways: Boolean = true,
    /** Engel ekranında "bunun yerine" önerilen uygulamalar (en fazla 2). */
    val suggestedApps: List<String> = emptyList(),
    /** Site ve kelime adları listede ve engel ekranında bulanık gösterilsin mi? */
    val hideSiteNames: Boolean = true,
    val message: String = "Bir nefes al. Buraya neden geldin?",
    /** gün (yyyy-MM-dd) -> pkg (veya site:alanadı) -> engellenen deneme sayısı */
    val attempts: Map<String, Map<String, Int>> = emptyMap(),
    val onboardingDone: Boolean = false,
) {
    /** Bütün engeller günün her saati mi geçerli? */
    val alwaysOn: Boolean get() = appsAlways && sitesAlways && shortsAlways

    /** Bütün engeller yalnızca odak oturumu ve programlarda mı geçerli? */
    val scheduledOnly: Boolean get() = !appsAlways && !sitesAlways && !shortsAlways
}

enum class BlockKind { FOCUS, SCHEDULE, ALWAYS, LIMIT_TIME, LIMIT_OPENS, LIMIT_HOURLY }

data class BlockReason(
    val kind: BlockKind,
    val title: String,
    /** Engelin biteceği an; bilinmiyorsa null. */
    val until: Long?,
)
