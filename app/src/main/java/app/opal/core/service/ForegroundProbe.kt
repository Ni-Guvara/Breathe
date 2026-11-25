package app.opal.core.service

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.SystemClock

/**
 * Answers “which app is on screen right now?” outside the accessibility service.
 *
 * The re-intervention alarm must never pop the pause screen over an unrelated app, so both the
 * alarm receiver and the in-service timer consult this before showing anything.
 */
object ForegroundProbe {

    /** Updated by the accessibility service on every foreground switch. */
    @Volatile
    private var cachedPackage: String? = null

    @Volatile
    private var cachedAt = 0L

    fun record(packageName: String) {
        cachedPackage = packageName
        cachedAt = SystemClock.uptimeMillis()
    }

    /**
     * Cached value when it is fresh, otherwise a direct UsageStats lookup. Returns null when the
     * answer is unknown (callers should treat null as “do not interrupt”).
     */
    fun current(context: Context): String? {
        OpalAccessibilityService.instance?.let { return it.currentForegroundPackage() }
        val cached = cachedPackage
        if (cached != null && SystemClock.uptimeMillis() - cachedAt < 5_000L) return cached
        return fromUsageStats(context)?.also { record(it) }
    }

    /** Always queries UsageStats, ignoring the cache. Used by the polling fallback detector. */
    fun currentFresh(context: Context): String? =
        fromUsageStats(context)?.also { record(it) }

    private fun fromUsageStats(context: Context): String? = runCatching {
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null
        val now = System.currentTimeMillis()
        // A long window matters: if the user has been sitting in the app for minutes there are no
        // “resumed” events in the last few seconds, and a short window would answer null.
        val events = manager.queryEvents(now - 10 * 60_000L, now) ?: return null
        val event = UsageEvents.Event()
        var latestPkg: String? = null
        var latestTs = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp > latestTs) {
                latestTs = event.timeStamp
                latestPkg = event.packageName
            }
        }
        latestPkg ?: lastUsedPackage(manager, now)
    }.getOrNull()

    /** Fallback when no resume events are in the window at all. */
    private fun lastUsedPackage(manager: UsageStatsManager, now: Long): String? = runCatching {
        manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 86_400_000L, now)
            ?.filter { it.lastTimeUsed > 0 }
            ?.maxByOrNull { it.lastTimeUsed }
            ?.packageName
    }.getOrNull()
}
