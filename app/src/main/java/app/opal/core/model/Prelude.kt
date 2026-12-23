package app.opal.core.model

import app.opal.BuildConfig

const val DEFAULT_PRELUDE_MESSAGE = "不要继续！不要继续！不要继续！"
const val MAX_PRELUDE_MESSAGE_LENGTH = 80

enum class PreludeMode { NONE, REDIRECT, MESSAGE }

/** One optional decision before the normal pause. An empty note follows the default copy. */
data class Prelude(
    val mode: PreludeMode = PreludeMode.NONE,
    val target: String = "",
    val message: String = ""
) {
    val displayMessage: String get() = message.ifBlank { DEFAULT_PRELUDE_MESSAGE }

    // Never persist the previous target or a private note after changing modes.
    internal fun normalized(): Prelude = when (mode) {
        PreludeMode.NONE -> Prelude()
        PreludeMode.REDIRECT -> Prelude(mode, target = target)
        PreludeMode.MESSAGE -> {
            val text = message.trim().take(MAX_PRELUDE_MESSAGE_LENGTH)
            val safeText = if (text.lastOrNull()?.isHighSurrogate() == true) text.dropLast(1) else text
            Prelude(mode, message = safeText)
        }
    }
}

private val packageSyntax = Regex("[A-Za-z][A-Za-z0-9_]*(?:[.][A-Za-z][A-Za-z0-9_]*)*")

private fun validEndpoint(pkg: String): Boolean =
    pkg != BuildConfig.APPLICATION_ID && pkg.length in 1..255 && packageSyntax.matches(pkg)

/**
 * Validate the proposed edge, replacing the source's previous edge. A redirect always needs
 * a tap, even when another protected app is its destination. Walk only the reachable chain,
 * including disabled rules so that re-enabling one can never complete a cycle.
 */
fun canRedirect(source: String, target: String, apps: List<ManagedApp>): Boolean {
    if (!validEndpoint(source)) return false
    val visited = hashSetOf(source)
    var next = target
    while (true) {
        if (!validEndpoint(next) || !visited.add(next)) return false
        val rule = apps.firstOrNull { it.packageName == next }?.prelude ?: return true
        if (rule.mode != PreludeMode.REDIRECT) return true
        next = rule.target
    }
}

/** Ignore damaged or cyclic edges without losing any protected app or its normal pause. */
internal fun restoreApps(apps: List<ManagedApp>): List<ManagedApp> {
    val unique = apps.distinctBy { it.packageName }
    return unique.map { app ->
        val rule = app.prelude.normalized()
        if (rule.mode == PreludeMode.REDIRECT && !canRedirect(app.packageName, rule.target, unique)) {
            app.copy(prelude = Prelude())
        } else {
            app.copy(prelude = rule)
        }
    }
}
