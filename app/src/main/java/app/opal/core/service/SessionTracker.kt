package app.opal.core.service

/** Wall time anchors calendar reports. Elapsed time measures duration across clock changes. */
class SessionTracker {
    private data class Active(val pkg: String, val elapsed: Long, val startedAt: Long)
    data class Completed(val pkg: String, val startedAt: Long, val durationMs: Long)

    private var active: Active? = null

    fun begin(pkg: String, elapsedRealtime: Long, startedAt: Long) {
        // Re-evaluating a timer or overlapping quiet period must not restart the usage clock.
        if (active?.pkg != pkg) active = Active(pkg, elapsedRealtime, startedAt)
    }

    fun end(elapsedRealtime: Long): Completed? {
        val session = active ?: return null
        active = null
        return Completed(session.pkg, session.startedAt, (elapsedRealtime - session.elapsed).coerceAtLeast(0))
    }

    fun cancel() { active = null }
}
