package app.opal.core.service

/**
 * Per-package session clock. Never mixes packages, never trusts wall-clock time:
 * callers pass `SystemClock.elapsedRealtime()`.
 */
class SessionTracker {

    private var packageName: String? = null
    private var startedAtElapsed: Long = 0L

    fun begin(pkg: String, elapsedRealtime: Long) {
        packageName = pkg
        startedAtElapsed = elapsedRealtime
    }

    /** Ends the current session and returns (pkg, durationMs), or null if none was open. */
    fun end(elapsedRealtime: Long): Pair<String, Long>? {
        val pkg = packageName ?: return null
        packageName = null
        val duration = (elapsedRealtime - startedAtElapsed).coerceAtLeast(0L)
        return pkg to duration
    }

    fun cancel() {
        packageName = null
    }

    fun current(): String? = packageName

    fun duration(elapsedRealtime: Long): Long =
        if (packageName == null) 0L else (elapsedRealtime - startedAtElapsed).coerceAtLeast(0L)
}
