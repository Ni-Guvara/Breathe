package app.opal.core.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import app.opal.AppGraph
import app.opal.core.model.BlockKind
import app.opal.core.model.Decision
import app.opal.core.model.OpenAttempt
import app.opal.core.model.OpenOutcome
import app.opal.core.policy.SessionAccounting
import app.opal.feature.intervention.InterventionActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Foreground detector + decision pipeline.
 *
 * Contract (see PRD §5.1): only WINDOW_STATE_CHANGED / WINDOW_CONTENT_CHANGED are handled;
 * same-package events, internal activity switches and IME windows are dropped; everything else
 * goes through PolicyEngine and ends in Allow, Intervene or Block.
 *
 * The decision path must stay cheap: it runs on the main thread, and every millisecond here is
 * time the user stares at the target app before the pause appears.
 */
class OpalAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())

    private var foregroundPackage: String? = null
    private var pendingRePkg: String? = null
    private var pendingRe: Runnable? = null
    private var lastContentAt = 0L
    private var homePackages: Set<String> = emptySet()
    private var lastHomeAt = 0L
    private var lastAppBeforeHome: String? = null
    private var watchdogStarted = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        AppGraph.init(applicationContext)
        homePackages = AppGraph.catalog.homePackages()
        GuardService.start(applicationContext)
        instance = this
        startWatchdog()
        Log.i(TAG, "connected; home packages=$homePackages")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // a crash here makes the system disable the service — swallow and log instead
        runCatching { handleEvent(event) }
            .onFailure { Log.e(TAG, "event handling failed", it) }
    }

    private fun handleEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val pkg = event.packageName?.toString()
        if (pkg.isNullOrBlank()) return

        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            handleContentChanged(pkg, event)
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val delay = SystemClock.uptimeMillis() - event.eventTime
            onSwitch(pkg, "event delay ${delay}ms")
        }
    }

    /**
     * Single entry point for “the foreground app changed”, fed both by accessibility events and
     * by the watchdog below. MIUI sometimes batches window events with 500ms delay, so waiting
     * for them alone makes the pause feel late.
     */
    private fun onSwitch(pkg: String, source: String) {
        if (pkg == foregroundPackage) return
        val previous = foregroundPackage
        val now = SystemClock.uptimeMillis()

        // Exiting an app can emit a late window event for the package we just left.
        if (pkg in homePackages) {
            lastHomeAt = now
            lastAppBeforeHome = previous?.takeIf { it !in homePackages }
        } else if (lastAppBeforeHome == pkg && now - lastHomeAt < 400) {
            return
        }

        foregroundPackage = pkg
        Log.d(TAG, "App switch: $previous -> $pkg ($source)")

        endPreviousSession(previous, pkg)
        // Any switch away from a managed app ends the session: the next entry pauses again.
        if (previous != null && previous != pkg &&
            AppGraph.repository.appFor(previous)?.enabled == true
        ) {
            AppGraph.repository.clearLastOpen(previous)
        }
        onForegroundChanged(pkg)
    }

    // ---- watchdog -------------------------------------------------------------------------

    private fun startWatchdog() {
        if (watchdogStarted) return
        watchdogStarted = true
        handler.postDelayed(watchdog, WATCHDOG_MS)
    }

    private val watchdog = object : Runnable {
        override fun run() {
            runCatching { watchdogTick() }
                .onFailure { Log.e(TAG, "watchdog failed", it) }
            handler.postDelayed(this, WATCHDOG_MS)
        }
    }

    private fun watchdogTick() {
        val power = getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (power != null && !power.isInteractive) return

        // 1) UsageStats gives the authoritative “activity resumed” package, even when the
        //    window list still holds stale windows from previous apps.
        val started = SystemClock.uptimeMillis()
        val fromUsage = latestResumedPackage()
        if (fromUsage != null && fromUsage != foregroundPackage && fromUsage != packageName) {
            Log.d(TAG, "usage-stats caught $fromUsage in ${SystemClock.uptimeMillis() - started}ms")
            onSwitch(fromUsage, "usage-stats")
            return
        }

        // 2) fall back to the window list
        val top = topApplicationPackage() ?: return
        if (top == foregroundPackage || top == packageName) return
        onSwitch(top, "watchdog")
    }

    private var lastUsageTs = 0L

    /** Most recent ACTIVITY_RESUMED package from UsageStats, only when it is newer than last seen. */
    private fun latestResumedPackage(): String? = runCatching {
        val manager = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val now = System.currentTimeMillis()
        val events = manager.queryEvents(now - 4_000, now) ?: return null
        val event = UsageEvents.Event()
        var latestPkg: String? = null
        var latestTs = lastUsageTs
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val resumed = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            if (resumed && event.timeStamp > latestTs) {
                latestTs = event.timeStamp
                latestPkg = event.packageName
            }
        }
        if (latestPkg != null) lastUsageTs = latestTs
        latestPkg
    }.getOrNull()

    /** Top-most *application* (not status bar / IME) window owner. */
    private fun topApplicationPackage(): String? = runCatching {
        val list = windows ?: return null
        list.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            ?.root?.packageName?.toString()
    }.getOrNull()

    /**
     * Schedules the “再干预” pause. The deadline is persisted in the repository, so switching
     * to another app for a moment does not lose it — the pause just fires when you come back.
     */
    fun scheduleReIntervention(pkg: String, seconds: Int) {
        cancelReIntervention()
        val delay = seconds.coerceIn(60, 300) * 1000L
        AppGraph.repository.markReIntervention(pkg, System.currentTimeMillis() + delay)
        pendingRePkg = pkg
        val runnable = Runnable {
            // the alarm may already have fired and cleared the deadline
            if (AppGraph.repository.reInterventionDeadline(pkg) != null && foregroundPackage == pkg) {
                Log.d(TAG, "Re-intervention due for $pkg")
                fireReIntervention(pkg)
            }
            pendingRePkg = null
            pendingRe = null
        }
        pendingRe = runnable
        handler.postDelayed(runnable, delay)
        Log.d(TAG, "Re-intervention for $pkg in ${delay / 1000}s")
    }

    private fun fireReIntervention(pkg: String) {
        val before = InterventionActivity.lastResumeAt
        Log.d(TAG, "Re-intervening $pkg")
        launchIntervention(pkg, BlockKind.RE_INTERVENTION_SHIELD, 10_000)
        handler.postDelayed({
            if (InterventionActivity.lastResumeAt == before) {
                Log.w(TAG, "Re-intervention for $pkg did not surface; keeping it pending")
            }
        }, 2_500)
    }

    private fun cancelReIntervention() {
        pendingRe?.let { handler.removeCallbacks(it) }
        pendingRe = null
        pendingRePkg = null
    }

    private fun onForegroundChanged(pkg: String) {
        val repo = AppGraph.repository
        val managed = repo.appFor(pkg)
        if (managed == null || !managed.enabled) {
            // not managed: nothing to do, but keep the session clock clean
            AppGraph.sessions.cancel()
            return
        }

        val now = System.currentTimeMillis()

        // The user picked a usage window: never pause again before it ends.
        val deadline = repo.reInterventionDeadline(pkg)
        if (deadline != null && now < deadline) {
            Log.d(TAG, "Quiet until re-intervention for $pkg (${(deadline - now) / 1000}s left)")
            AppGraph.sessions.begin(pkg, SystemClock.elapsedRealtime())
            return
        }
        if (deadline != null && now >= deadline) {
            Log.d(TAG, "Re-intervention overdue for $pkg — firing now")
            AppGraph.sessions.begin(pkg, SystemClock.elapsedRealtime())
            recordBlock(pkg, BlockKind.RE_INTERVENTION_SHIELD)
            fireReIntervention(pkg)
            return
        }

        val decision = AppGraph.engine.evaluate(pkg, repo.snapshot(now))
        when (decision) {
            is Decision.Allow -> {
                Log.d(TAG, "Allowing $pkg (${decision.reason})")
                AppGraph.sessions.begin(pkg, SystemClock.elapsedRealtime())
            }
            is Decision.Intervene -> {
                Log.d(TAG, "App $pkg is blocked — showing intervention")
                recordBlock(pkg, decision.kind)
                AppGraph.sessions.begin(pkg, SystemClock.elapsedRealtime())
                launchIntervention(pkg, decision.kind, decision.durationMs)
            }
            is Decision.Block -> {
                Log.d(TAG, "Hard-blocking $pkg (${decision.kind})")
                recordBlock(pkg, decision.kind)
                launchIntervention(pkg, decision.kind, 0)
            }
        }
    }

    /** URL / content rules. Throttled: WINDOW_CONTENT_CHANGED can fire dozens of times a second. */
    private fun handleContentChanged(pkg: String, event: AccessibilityEvent) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastContentAt < CONTENT_THROTTLE_MS) return
        lastContentAt = now
        // TODO(P1): walk event.source for address-bar nodes (URL rules) and content keywords.
    }

    private fun launchIntervention(pkg: String, kind: BlockKind, durationMs: Int) {
        // paint the screen before the target app's first frame
        InstantCover.show(this, pkg, AppGraph.catalog.labelOf(pkg) ?: pkg)
        val intent = Intent(this, InterventionActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(InterventionActivity.EXTRA_PACKAGE, pkg)
            putExtra(InterventionActivity.EXTRA_KIND, kind.name)
            putExtra(InterventionActivity.EXTRA_DURATION_MS, durationMs)
        }
        val launchAt = System.currentTimeMillis()
        runCatching { startActivity(intent) }
            .onFailure {
                Log.e(TAG, "Could not start intervention (background start blocked?)", it)
                InstantCover.hide()
            }

        // The app that is still starting can be placed above our pause window (MIUI re-orders the
        // launching task), leaving the user on the app's splash. Keep the cover up and re-ask for
        // the pause until it is actually resumed.
        var tries = 0
        val bringToFront = object : Runnable {
            override fun run() {
                if (InterventionActivity.lastResumeAt >= launchAt) return
                tries += 1
                if (tries > 5) {
                    Log.w(TAG, "Intervention never surfaced for $pkg; giving up")
                    InstantCover.hide()
                    return
                }
                Log.d(TAG, "Pause not focused yet, bringing to front (try $tries)")
                intent.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                runCatching { startActivity(intent) }
                    .onFailure { Log.e(TAG, "retry failed", it) }
                handler.postDelayed(this, 600L * tries)
            }
        }
        handler.postDelayed(bringToFront, 650)
    }

    private fun endPreviousSession(previous: String?, next: String?) {
        if (previous == null) return
        val endedByHome = next != null && next in homePackages
        val session = AppGraph.sessions.end(SystemClock.elapsedRealtime()) ?: return
        val (pkg, duration) = session
        val threshold = AppGraph.repository.state.value.settings.validOpenThresholdMs
        val outcome = SessionAccounting.classify(duration, endedByHome, threshold)
        Log.d(
            TAG,
            if (outcome == OpenOutcome.VALID) {
                "Closing restricted app $pkg — saving closing time (${duration}ms)"
            } else {
                "Closing restricted app $pkg — NOT saving (open <${threshold}ms and not going home)"
            }
        )
        scope.launch {
            AppGraph.repository.recordAttempt(
                OpenAttempt(
                    packageName = pkg,
                    startedAt = System.currentTimeMillis() - duration,
                    endedAt = System.currentTimeMillis(),
                    durationMs = duration,
                    outcome = outcome,
                    endedByHome = endedByHome
                )
            )
        }
    }

    private fun recordBlock(pkg: String, kind: BlockKind?) {
        if (kind == null) return
        // synchronous: the pause screen must already see this pause in its counter
        AppGraph.repository.recordPauseNow(pkg, kind)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        Log.w(TAG, "accessibility unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        cancelReIntervention()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: OpalAccessibilityService? = null

        /** True while the system has the service bound (permission on *and* actually running). */
        val isConnected: Boolean get() = instance != null

        private const val TAG = "OpalAccessibility"
        private const val CONTENT_THROTTLE_MS = 500L
        private const val WATCHDOG_MS = 80L
    }
}
