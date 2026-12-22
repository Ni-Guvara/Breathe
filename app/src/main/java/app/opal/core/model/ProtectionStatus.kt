package app.opal.core.model

enum class ProtectionStatus { NEED_PERMISSION, DISCONNECTED, NO_APPS, ACTIVE }

/** Only count enabled apps. Optional permissions do not determine service readiness. */
fun protectionStatus(
    accessibilityOn: Boolean,
    connected: Boolean,
    appCount: Int
): ProtectionStatus = when {
    !accessibilityOn -> ProtectionStatus.NEED_PERMISSION
    !connected -> ProtectionStatus.DISCONNECTED
    appCount <= 0 -> ProtectionStatus.NO_APPS
    else -> ProtectionStatus.ACTIVE
}
