package app.opal.core.model

/** Why a pause/block is being shown. Mirrors the 8 reasons recovered from one sec 2.9.5. */
enum class BlockKind {
    /** Normal open of a managed app: show the pause screen. */
    INTERVENTION,

    /** A selected usage window expired, in the foreground or before the next open. */
    RE_INTERVENTION_SHIELD,

    /** User asked for an immediate block (global switch). */
    INSTANT_BLOCK,

    /** Inside a schedule window. */
    RECURRING_BLOCK,

    /** Daily allowance exhausted. */
    DAILY_BUDGET,

    /** A website rule matched (address bar URL). */
    WEBSITE_BLOCKED,

    /** In-app content matched a rule. */
    APP_CONTENT,

    /** Partner / externally supplied schedule (one sec's NHS variant). */
    PARTNER_SCHEDULE;

    /** The same saved choice precedes both kinds of pause, never a hard block. */
    val isSoftPause: Boolean
        get() = this == INTERVENTION || this == RE_INTERVENTION_SHIELD

    fun allowsPrelude(stage: Int): Boolean = stage == 0 && isSoftPause
}

/** Pure reasons for an allow decision, so analytics can explain "why nothing happened". */
enum class DecisionReason {
    WITHIN_GRACE_WINDOW,
    NOT_CURRENTLY_BLOCKED,
    NO_PREVIOUS_APP,
    NOT_RESTRICTED,
    SCHEDULE_SUPPRESSED,
    QUIET_PERIOD
}

/** How much friction a managed app gets. Progressive by design (deck slide 8). */
enum class FrictionMode(val waitSeconds: Int) {
    WAIT_10S(10),
    BREATHING(10),
    WRITE_REASON(6)
}

/** Outcome of one open attempt. */
enum class OpenOutcome {
    /** >= threshold and ended by going home. Counts toward screen time. */
    VALID,

    /** Shorter than the threshold, or ended by switching apps. */
    IMPULSE,

    /** The user chose home or another app instead of entering the original app. */
    DISMISSED,

    /** A confirmed pause without a recorded choice yet. */
    PAUSE_SHOWN,
    CONTINUED
}

const val WECHAT_PACKAGE = "com.tencent.mm"

data class ManagedApp(
    val packageName: String,
    val label: String,
    val enabled: Boolean = true,
    val dailyLimit: Int? = null,
    val cooldownSeconds: Int = 300,
    val graceSeconds: Int = 60,
    val interventionMs: Int? = null,
    val friction: FrictionMode = FrictionMode.BREATHING,
    val reason: String? = null,
    val prelude: Prelude = Prelude(),
    val channelsOnly: Boolean = false
) {
    val protectsChannelsOnly: Boolean get() = channelsOnly && packageName == WECHAT_PACKAGE
    val protectionLabel: String get() = if (protectsChannelsOnly) "微信视频号" else label
}

data class ScheduleWindow(
    val id: Long,
    val packageName: String? = null,
    /** Bit 0 = Monday … bit 6 = Sunday. */
    val daysMask: Int = 0b1111111,
    val startMinute: Int,
    val endMinute: Int,
    val enabled: Boolean = true
)

data class OpenAttempt(
    val id: Long = 0,
    val packageName: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val durationMs: Long = 0,
    val outcome: OpenOutcome = OpenOutcome.IMPULSE,
    val blockKind: BlockKind? = null,
    val endedByHome: Boolean = false
)

data class UserSettings(
    val interventionMs: Int = 1_000,
    val defaultFriction: FrictionMode = FrictionMode.BREATHING,
    val cooldownSeconds: Int = 300,
    val graceSeconds: Int = 60,
    val validOpenThresholdMs: Long = 5_000,
    val onDeviceOnly: Boolean = true,
    /** DeepSeek key entered by the user; empty means AI features stay off. */
    val aiApiKey: String = "",
    val aiModel: String = "deepseek-chat",
    /** Set when the user taps “完成设置”; 0 means never confirmed. */
    val setupCompletedAt: Long = 0L
)

/** Result of evaluating one foreground event. */
sealed interface Decision {
    data class Allow(val reason: DecisionReason) : Decision
    data class Intervene(val kind: BlockKind, val durationMs: Int) : Decision
    data class Block(val kind: BlockKind, val untilMillis: Long? = null) : Decision
}
