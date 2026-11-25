package app.opal.core.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.app.KeyguardManager
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.cancel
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

    private var connectionJob: kotlinx.coroutines.Job? = null
    private val transitions = ForegroundTransitions()
    private val foregroundPackage: String? get() = transitions.current
    private var pendingRePkg: String? = null
    private var pendingRe: Runnable? = null
    private var homePackages: Set<String> = emptySet()
    private var ignoredPackages: Set<String> = emptySet()
    private var launchRetry: Runnable? = null
    private var pendingLaunchId: String? = null
    private var pendingLaunchPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        AppGraph.init(applicationContext)
        homePackages = AppGraph.catalog.homePackages()
        connectionJob?.cancel()
        connectionJob = scope.launch(Dispatchers.Main) {
            runCatching { AppGraph.repository.awaitReady() }.onFailure {
                Log.e(TAG, "Protection configuration unavailable", it)
                return@launch
            }
            instance = this@OpalAccessibilityService
            connection.value = true
            val ime = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            ignoredPackages = (ime?.inputMethodList?.map { it.packageName }.orEmpty() +
                listOf("com.android.systemui", "com.android.permissioncontroller",
                    "com.google.android.permissioncontroller")).toSet()
            // Recover the current focused app after a system rebind, even without a new switch.
            handler.post { topApplicationPackage()?.let { onSwitch(it, "service connected") } }
        }
        Log.i(TAG, "connected; home packages=$homePackages")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // a crash here makes the system disable the service — swallow and log instead
        runCatching { handleEvent(event) }
            .onFailure { Log.e(TAG, "event handling failed", it) }
    }

    private fun handleEvent(event: AccessibilityEvent?) {
        if (event == null || instance !== this) return
        val type = event.eventType
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val pkg = event.packageName?.toString()
        if (pkg.isNullOrBlank() || pkg in ignoredPackages || !canIntervene()) return
        // Ignore stale/background windows (including PiP); focus is authoritative when available.
        if (pkg == foregroundPackage) return
        val focused = topApplicationPackage()
        if (focused != null && focused != pkg) return

        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            // Content events only recover a missing switch when the focused window confirms it.
            if (focused == pkg && pkg != foregroundPackage) {
                onSwitch(pkg, "focused content event", focused, true)
            }
            return
        }

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val delay = SystemClock.uptimeMillis() - event.eventTime
            onSwitch(pkg, "event delay ${delay}ms", focused)
        }
    }

    /** A single foreground transition path; system/IME windows never end a usage session. */
    private fun onSwitch(pkg: String, source: String, focused: String? = null, content: Boolean = false) {
        val previous = foregroundPackage
        if (!transitions.accept(pkg, focused, content, ignoredPackages, canIntervene())) return
        if (pkg != packageName && pkg != pendingLaunchPackage) cancelLaunch()
        if (pkg != pendingRePkg) cancelReIntervention()

        ForegroundProbe.record(pkg)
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

    private fun canIntervene(): Boolean {
        val power = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return power?.isInteractive != false && keyguard?.isKeyguardLocked != true
    }

    /** Only a focused application window can establish foreground ownership. */
    private fun topApplicationPackage(): String? = runCatching {
        windows?.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        }?.root?.packageName?.toString()
    }.getOrNull()

    fun currentForegroundPackage(): String? =
        if (canIntervene()) topApplicationPackage() else null

    /**
     * Schedules the “再干预” pause. The deadline is persisted in the repository, so switching
     * to another app for a moment does not lose it — the pause just fires when you come back.
     */
    fun scheduleReIntervention(pkg: String, seconds: Int) {
        val deadline = AppGraph.repository.reInterventionDeadline(pkg)
            ?: (System.currentTimeMillis() + seconds.coerceIn(60, 300) * 1000L).also {
                AppGraph.repository.markReIntervention(pkg, it)
            }
        armReIntervention(pkg, deadline)
    }

    private fun armReIntervention(pkg: String, deadline: Long) {
        cancelReIntervention()
        pendingRePkg = pkg
        val runnable = Runnable {
            pendingRePkg = null
            pendingRe = null
            if (AppGraph.repository.reInterventionDeadline(pkg) != deadline) return@Runnable
            if (System.currentTimeMillis() < deadline) {
                armReIntervention(pkg, deadline)
            } else if (currentForegroundPackage() == pkg) {
                fireReIntervention(pkg)
            }
        }
        pendingRe = runnable
        handler.postDelayed(runnable, (deadline - System.currentTimeMillis()).coerceAtLeast(1))
    }

    fun fireReIntervention(pkg: String) {
        if (AppGraph.repository.appFor(pkg)?.enabled != true ||
            currentForegroundPackage() != pkg) return
        val deadline = AppGraph.repository.reInterventionDeadline(pkg) ?: return
        if (System.currentTimeMillis() < deadline) return
        if (pendingLaunchPackage == pkg) return
        Log.d(TAG, "Re-intervening $pkg")
        launchIntervention(pkg, BlockKind.RE_INTERVENTION_SHIELD, 10_000)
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
            armReIntervention(pkg, deadline)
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

    private fun cancelLaunch() {
        launchRetry?.let { handler.removeCallbacks(it) }
        launchRetry = null
        pendingLaunchId = null
        pendingLaunchPackage = null
    }

    fun interventionVisible(requestId: String, pkg: String, requestedAt: Long) {
        if (requestId != pendingLaunchId || pkg != pendingLaunchPackage) return
        Log.i(TAG, "intervention visible: $pkg request=$requestId latency=${SystemClock.uptimeMillis() - requestedAt}ms")
        cancelLaunch()
    }

    private fun launchIntervention(pkg: String, kind: BlockKind, durationMs: Int) {
        if (pendingLaunchPackage == pkg) return
        cancelLaunch()
        val requestId = java.util.UUID.randomUUID().toString()
        pendingLaunchId = requestId
        pendingLaunchPackage = pkg
        val intent = Intent(this, InterventionActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(InterventionActivity.EXTRA_REQUEST_ID, requestId)
            putExtra(InterventionActivity.EXTRA_REQUESTED_AT, SystemClock.uptimeMillis())
            putExtra(InterventionActivity.EXTRA_PACKAGE, pkg)
            putExtra(InterventionActivity.EXTRA_KIND, kind.name)
            putExtra(InterventionActivity.EXTRA_DURATION_MS, durationMs)
        }
        fun start(): Boolean = runCatching { startActivity(intent); true }
            .getOrElse {
                Log.e(TAG, "Could not start intervention for $pkg", it)
                false
            }
        if (!start()) { cancelLaunch(); return }
        var tries = 0
        val retry = object : Runnable {
            override fun run() {
                if (pendingLaunchId != requestId) return
                // Never let a stale request steal focus from a different app or a locked screen.
                if (!canIntervene() || currentForegroundPackage() != pkg || tries >= 2) {
                    Log.w(TAG, "Intervention unconfirmed for $pkg; cancelling request=$requestId")
                    cancelLaunch()
                    return
                }
                tries++
                if (!start()) { cancelLaunch(); return }
                handler.postDelayed(this, 650)
            }
        }
        launchRetry = retry
        handler.postDelayed(retry, 650)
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
        connectionJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        Log.w(TAG, "accessibility unbound")
        instance = null
        connection.value = false
        cancelLaunch()
        cancelReIntervention()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        connection.value = false
        cancelLaunch()
        scope.cancel()
        cancelReIntervention()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        private val connection = kotlinx.coroutines.flow.MutableStateFlow(false)
        val connected: kotlinx.coroutines.flow.StateFlow<Boolean> = connection

        @Volatile
        var instance: OpalAccessibilityService? = null

        /** True while the system has the service bound (permission on *and* actually running). */
        val isConnected: Boolean get() = instance != null

        private const val TAG = "OpalAccessibility"
    }
}
