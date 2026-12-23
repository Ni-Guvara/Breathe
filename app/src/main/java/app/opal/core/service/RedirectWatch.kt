package app.opal.core.service

/**
 * A launcher may show a system confirmation before the destination owns a window.
 * A background event from the source is not evidence that it has been reopened.
 * Timestamps are uptime milliseconds, matching AccessibilityEvent.eventTime.
 */
internal class RedirectWatch(
    val requestId: String,
    val source: String,
    val target: String,
    val issuedAt: Long
) {
    enum class Action { WAIT, CONFIRM, CANCEL, DROP }

    fun observe(
        now: Long,
        foreground: String?,
        owner: String,
        eventPackage: String? = null,
        eventTime: Long = now
    ): Action = when {
        eventTime < issuedAt -> Action.DROP
        foreground == target -> Action.CONFIRM
        foreground == source -> Action.CANCEL
        // A system dialog may own focus for as long as the user needs to decide.
        now - issuedAt >= 60_000L -> Action.CANCEL
        foreground == owner && now - issuedAt >= 2_200L -> Action.CANCEL
        // A protected destination may report its splash underneath a system prompt.
        // Do not feed an unconfirmed target event back through the normal policy path.
        foreground == null && (eventPackage == source || eventPackage == target) -> Action.DROP
        else -> Action.WAIT
    }
}
