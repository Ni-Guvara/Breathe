package app.opal.core.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.app.KeyguardManager
import kotlinx.coroutines.cancel
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import app.opal.AppGraph
import app.opal.core.model.BlockKind
import app.opal.core.model.Decision
import app.opal.core.model.OpenAttempt
import app.opal.core.model.WECHAT_PACKAGE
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
 * same-package events are dropped except for verified WeChat pages when the user explicitly
 * chooses Channels. IME windows are ignored. Never inspect text or traverse the view tree.
 *
 * The decision path must stay cheap: it runs on the main thread, and every millisecond here is
 * time the user stares at the target app before the pause appears.
 */
class OpalAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())

    private var connectionJob: kotlinx.coroutines.Job? = null
    private val transitions = ForegroundTransitions()
    private val channels = ChannelsVisit()
    private var channelsExit: ChannelsExit? = null
    private var exitCover: ChannelsExitCover? = null
    private var awaitingCard: String? = null
    private var pageTicket = 0L
    private val foregroundPackage: String? get() = transitions.current
    private var pendingRePkg: String? = null
    private var pendingRe: Runnable? = null
    private var launchers: Set<String> = emptySet()
    private var homePackages: Set<String> = emptySet()
    private var ignoredPackages: Set<String> = emptySet()
    private var launchRetry: Runnable? = null
    private var pendingLaunchId: String? = null
    private var pendingLaunchPackage: String? = null
    private data class VisiblePause(val pkg: String, val id: String, val intent: Intent, val confirmedAt: Long)
    private var visiblePause: VisiblePause? = null
    private var pendingPauseIntent: Intent? = null
    private var redirect: RedirectWatch? = null
    private var redirectResult: ((Boolean) -> Unit)? = null
    private var redirectPoll: Runnable? = null
    private var lastHandoff: Pair<String, Long>? = null

    private var screenReceiverRegistered = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (instance !== this@OpalAccessibilityService) return
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    resolveRedirect(false)
                    lastHandoff = null
                    endPreviousSession(endedByHome = false)
                    resetChannels()
                    removeExitCover()
                    transitions.reset()
                    cancelLaunch()
                    visiblePause = null
                    cancelReIntervention()
                }
                Intent.ACTION_USER_PRESENT -> currentForegroundPackage()?.let { onSwitch(it, "screen unlocked") }
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> {
                    // Handler delays use uptime, while quiet periods use local wall time.
                    pendingRePkg?.let { pkg ->
                        if (pkg == foregroundPackage && currentForegroundPackage() == pkg) {
                            cancelReIntervention()
                            onForegroundChanged(pkg)
                        }
                    }
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        AppGraph.init(applicationContext)
        launchers = AppGraph.catalog.launcherPackages()
        homePackages = AppGraph.catalog.homePackages(launchers)
        if (!screenReceiverRegistered) {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            screenReceiverRegistered = true
        }
        connectionJob?.cancel()
        connectionJob = scope.launch(Dispatchers.Main) {
            runCatching { AppGraph.repository.awaitReady() }.onFailure {
                Log.e(TAG, "Protection configuration unavailable", it)
                return@launch
            }
            instance = this@OpalAccessibilityService
            connection.value = true
            ignoredPackages = AppGraph.catalog.ignoredPackages()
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
        if (pkg.isNullOrBlank() || pkg in ignoredPackages) return
        // Finishing the pause briefly exposes the same viewer. Only the exit operation should
        // handle these events, otherwise the expired timer can immediately open another pause.
        val exit = channelsExit
        if (exit != null && pkg == WECHAT_PACKAGE) {
            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                exit.page(event.className?.toString(), event.windowId, event.eventTime)
            }
            return
        }
        val handoff = lastHandoff
        if (handoff?.first == pkg && event.eventTime < handoff.second) return
        val watch = redirect
        // The viewer and normal WeChat share a package. Never probe scrolling/content events.
        val page = if (pkg == WECHAT_PACKAGE && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            channelsMode()) WeChatPage.identify(pkg, event.className?.toString()) else null
        if (watch == null && page == null && pkg == foregroundPackage) return
        val pause = visiblePause
        if (pause?.pkg == pkg && event.eventTime <= pause.confirmedAt) return
        // Drop duplicate events before crossing into the power and keyguard services.
        if (!canIntervene()) return
        val window = focusedApplication()
        val focused = window?.pkg
        if (watch != null) {
            val confirmed = focused ?: activeTarget(watch)
            when (watch.observe(SystemClock.uptimeMillis(), confirmed, packageName, pkg, event.eventTime)) {
                RedirectWatch.Action.CONFIRM -> {
                    confirmDestination(watch)
                    if (page != null && watch.target == WECHAT_PACKAGE) {
                        onWeChatPage(page, event.windowId, event.eventTime, window)
                    }
                    return
                }
                RedirectWatch.Action.CANCEL -> resolveRedirect(false)
                RedirectWatch.Action.DROP -> return
                RedirectWatch.Action.WAIT -> Unit
            }
        }
        if (page != null) {
            onWeChatPage(page, event.windowId, event.eventTime, window)
            return
        }
        if (pkg == foregroundPackage || (focused != null && focused != pkg)) return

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

    private fun channelsMode(): Boolean {
        val app = AppGraph.repository.appFor(WECHAT_PACKAGE)
        return app != null && app.enabled && app.protectsChannelsOnly
    }

    /** On some ROMs a window event precedes the focus change. Keep only IDs, never the event. */
    private fun onWeChatPage(page: WeChatPage, id: Int, at: Long, first: Focus?) {
        val ticket = ++pageTicket
        fun verify(focus: Focus?, retries: Int) {
            if (ticket != pageTicket || instance !== this || !channelsMode() || !canIntervene()) return
            if (focus?.pkg != WECHAT_PACKAGE || (id >= 0 && id != focus.id)) {
                if (retries > 0) handler.postDelayed({ verify(focusedApplication(), retries - 1) }, 95L)
                return
            }
            val change = channels.observe(page, focus.id, at)
            if (change == ChannelsVisit.Change.LEAVE) {
                if (foregroundPackage == WECHAT_PACKAGE) endPreviousSession(endedByHome = false)
                clearChannelsTimers()
            } else if (change == ChannelsVisit.Change.ENTER) {
                // A restarted service may have a persisted allowance from an earlier visit.
                clearChannelsTimers()
            }
            if (foregroundPackage != WECHAT_PACKAGE) {
                onSwitch(WECHAT_PACKAGE, "WeChat page", focused = WECHAT_PACKAGE)
            } else if (change == ChannelsVisit.Change.ENTER) {
                onForegroundChanged(WECHAT_PACKAGE)
            }
        }
        verify(first, 3)
    }

    private fun clearChannelsTimers() {
        if (pendingRePkg == WECHAT_PACKAGE) cancelReIntervention()
        if (pendingLaunchPackage == WECHAT_PACKAGE) cancelLaunch()
        if (visiblePause?.pkg == WECHAT_PACKAGE) visiblePause = null
        if (AppGraph.repository.reInterventionDeadline(WECHAT_PACKAGE) != null) {
            ReInterventionScheduler.cancel(this, WECHAT_PACKAGE)
        }
        AppGraph.repository.endChannelsVisit()
    }

    private fun resetChannels() {
        channelsExit = null
        pageTicket++
        if (!channels.active) return
        channels.reset(SystemClock.uptimeMillis())
        clearChannelsTimers()
    }

    /** Require the actual viewer window again for expiry, retry and quiet-period wakeups. */
    private fun inScope(pkg: String): Boolean {
        if (pkg != WECHAT_PACKAGE) return true
        if (channelsExit != null) return false
        val app = AppGraph.repository.appFor(pkg) ?: return false
        if (!app.enabled || !app.protectsChannelsOnly) return app.enabled
        if (!channels.active) return false
        val focus = focusedApplication() ?: return false
        return channels.owns(focus.pkg, focus.id)
    }

    internal fun hasChannelsRequest(id: String?): Boolean =
        id != null && channels.active && channelsMode() &&
            (id == pendingLaunchId || id == visiblePause?.id)

    /**
     * Invoked only by a user's dismissal on a real Channels pause. The pause activity must finish
     * before Android Back can reach WeChat. Do not simulate clicks or relaunch the WeChat task.
     */
    internal fun leaveChannelsForHome(
        requestId: String?, window: android.view.Window, finishPause: () -> Unit
    ): Boolean {
        if (instance !== this || !canIntervene() || !hasChannelsRequest(requestId)) return false
        val original = channels.feedWindow ?: return false
        val started = SystemClock.uptimeMillis()
        val exit = ChannelsExit(original, started)
        resetChannels() // invalidates page retries, the old pause, and its persisted timer
        removeExitCover()
        channelsExit = exit
        val cover = ChannelsExitCover(this)
        exitCover = cover
        val poll = object : Runnable {
            // We already checked the viewer when the pause opened. Reuse its identity
            // for sampling only; the actual Back still requires a fresh foreground check.
            private var cached: Focus? = Focus(WECHAT_PACKAGE, original)
            private var backMs = -1L

            override fun run() {
                if (channelsExit !== exit) return
                if (instance !== this@OpalAccessibilityService || !canIntervene() || !channelsMode()) {
                    channelsExit = null
                    removeExitCover()
                    return
                }
                // Window IDs are enough to track stability. Avoid asking the busy viewer
                // for its root on every frame. Recheck the full identity before each action.
                val apps = runCatching { windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION } }
                    .getOrDefault(emptyList())
                val active = apps.firstOrNull { it.isFocused }
                val focus = active?.let { w ->
                    cached?.takeIf { it.id == w.id } ?: runCatching {
                        w.root?.packageName?.toString()?.let { Focus(it, w.id) }
                    }.getOrNull()
                }
                cached = focus ?: Focus(WECHAT_PACKAGE, original)
                if (focus != null && focus.pkg != WECHAT_PACKAGE && focus.pkg != packageName) {
                    channelsExit = null
                    removeExitCover()
                    return
                }
                val viewer = focus?.takeIf { it.pkg == WECHAT_PACKAGE }?.id
                when (exit.next(SystemClock.uptimeMillis(), viewer)) {
                    ChannelsExit.Action.WAIT -> Unit
                    ChannelsExit.Action.BACK -> {
                        // Only the original, stably focused viewer may receive this single Back.
                        if (focusedApplication() == focus) {
                            backMs = SystemClock.uptimeMillis() - started
                            runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
                        }
                    }
                    ChannelsExit.Action.HOME -> {
                        channelsExit = null
                        lastHandoff = WECHAT_PACKAGE to SystemClock.uptimeMillis()
                        // The exit animation can hand off to LauncherUI between checks.
                        // Both are WeChat, but never send Home to another foreground app.
                        if (focusedApplication()?.pkg == WECHAT_PACKAGE) {
                            Log.d("OpalTransition", "back=$backMs home=${SystemClock.uptimeMillis() - started}ms")
                            returnHomeAfterViewer(cover)
                        } else removeExitCover()
                        return
                    }
                    ChannelsExit.Action.CANCEL -> {
                        channelsExit = null
                        removeExitCover()
                        return
                    }
                }
                handler.postDelayed(this, if (SystemClock.uptimeMillis() - started < 1_000L) 16L else 36L)
            }
        }
        cover.show(window) {
            // Keep the Activity until the copy is actually visible, not just queued for drawing.
            val current = channelsExit === exit && window.decorView.hasWindowFocus()
            finishPause()
            if (current) handler.post(poll)
            else if (channelsExit === exit) {
                channelsExit = null
                removeExitCover()
            }
        }
        return true
    }

    private fun sendHome(): Boolean {
        if (runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }.getOrDefault(false)) return true
        return runCatching { startActivity(InterventionActivity.homeIntent()) }.isSuccess
    }

    private fun returnHomeAfterViewer(cover: ChannelsExitCover) {
        if (!cover.isShowing) {
            sendHome()
            return
        }
        awaitingCard = cover.ticket
        val handoff = Intent(this, ChannelsHomeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            putExtra(ChannelsHomeActivity.EXTRA_TICKET, cover.ticket)
        }
        val requested = runCatching { startActivity(handoff) }.isSuccess
        // Background activity launches may be silently rejected by an OEM.
        handler.postDelayed({
            if (exitCover !== cover || awaitingCard != cover.ticket) return@postDelayed
            awaitingCard = null
            if (instance === this && canIntervene() && topApplicationPackage() == WECHAT_PACKAGE) {
                sendHome()
                cover.revealDesktop { topApplicationPackage() in launchers }
            } else removeExitCover()
        }, if (requested) 450L else 0L)
    }

    internal fun homeCover(ticket: String?): ChannelsExitCover? {
        if (ticket == null || ticket != awaitingCard || instance !== this || !canIntervene()) return null
        return exitCover?.takeIf { it.ticket == ticket && it.isShowing }
    }

    internal fun showHomeFromCard(ticket: String?): Boolean {
        val cover = homeCover(ticket) ?: return false
        // The caller has committed its first frame and holds window focus. Android
        // now animates this Breathe window, so no WeChat frame can become its card.
        awaitingCard = null
        cover.cardReady()
        val sent = sendHome()
        removeExitCover()
        return sent
    }

    private fun removeExitCover() {
        awaitingCard = null
        val previous = exitCover
        exitCover = null
        previous?.remove()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        removeExitCover()
    }

    /** A single foreground transition path; system/IME windows never end a usage session. */
    private fun onSwitch(
        pkg: String, source: String, focused: String? = null, content: Boolean = false,
        endedByIntervention: Boolean = false
    ) {
        val previous = foregroundPackage
        if (!transitions.accept(pkg, focused, content, ignoredPackages, canIntervene())) return
        val coveringChannels = pkg == packageName &&
            (pendingLaunchPackage == WECHAT_PACKAGE || visiblePause?.pkg == WECHAT_PACKAGE)
        if (pkg != WECHAT_PACKAGE && !coveringChannels && !(pkg == packageName && awaitingCard != null)) {
            // The user can press system Home before our own Back/Home completes.
            val interrupted = channelsExit != null
            resetChannels()
            if (interrupted || pkg !in homePackages) removeExitCover()
        }
        if (pkg != packageName && pkg != pendingLaunchPackage) cancelLaunch()
        if (pkg in launchers || (pkg != packageName && AppGraph.repository.appFor(pkg)?.enabled == true)) {
            resolveRedirect(false)
        }
        if (redirect == null && pkg != packageName && pkg != visiblePause?.pkg) visiblePause = null
        if (pkg != pendingRePkg) cancelReIntervention()

        Log.d(TAG, "App switch: $previous -> $pkg ($source)")

        endPreviousSession(pkg in homePackages, endedByIntervention || (pkg == packageName && pendingLaunchId != null))
        // Any switch away from a managed app ends the session: the next entry pauses again.
        if (previous != null && previous != pkg &&
            AppGraph.repository.appFor(previous)?.enabled == true
        ) {
            AppGraph.repository.clearLastOpen(previous)
        }
        // Returning home must always be a safe exit, even with a legacy launcher rule.
        if (pkg in launchers) {
            AppGraph.sessions.cancel()
            return
        }
        val pause = visiblePause
        if (pause?.pkg == pkg && AppGraph.repository.appFor(pkg)?.enabled == true) {
            // A competing splash can move above an already visible pause. Restore the same request.
            startPause(pause.pkg, pause.id, pause.intent)
        } else {
            onForegroundChanged(pkg)
        }
    }

    private fun canIntervene(): Boolean {
        val power = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val keyguard = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return power?.isInteractive != false && keyguard?.isKeyguardLocked != true
    }

    /** Only a focused application window can establish foreground ownership. */
    private data class Focus(val pkg: String, val id: Int)
    private fun focusedApplication(): Focus? = runCatching {
        val window = windows?.firstOrNull {
            it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused
        } ?: return@runCatching null
        val pkg = window.root?.packageName?.toString() ?: return@runCatching null
        Focus(pkg, window.id)
    }.getOrNull()

    private fun topApplicationPackage(): String? = focusedApplication()?.pkg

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
            currentForegroundPackage() != pkg || !inScope(pkg)) return
        val deadline = AppGraph.repository.reInterventionDeadline(pkg) ?: return
        if (System.currentTimeMillis() < deadline) return
        if (pendingLaunchPackage == pkg || respectQuietPeriod(pkg)) return
        Log.d(TAG, "Re-intervening $pkg")
        launchIntervention(pkg, BlockKind.RE_INTERVENTION_SHIELD, 10_000)
    }

    private fun cancelReIntervention() {
        pendingRe?.let { handler.removeCallbacks(it) }
        pendingRe = null
        pendingRePkg = null
    }

    // Keep the original usage deadline intact. A quiet period suppresses both the alarm and
    // the Handler retry, and needs no new alarm or wakeup while the screen is off.
    private fun respectQuietPeriod(pkg: String, now: Long = System.currentTimeMillis()): Boolean {
        val until = AppGraph.repository.quietUntil(now) ?: return false
        if (pendingLaunchPackage == pkg) cancelLaunch()
        if (visiblePause?.pkg == pkg) visiblePause = null
        if (pkg != foregroundPackage) return true
        AppGraph.sessions.begin(pkg, SystemClock.elapsedRealtime(), now)
        cancelReIntervention()
        pendingRePkg = pkg
        val recheck = Runnable {
            pendingRePkg = null
            pendingRe = null
            // Recheck overlaps, timers, enabled state and real focus before showing anything.
            if (instance === this && foregroundPackage == pkg && currentForegroundPackage() == pkg) {
                onForegroundChanged(pkg)
            }
        }
        pendingRe = recheck
        handler.postDelayed(recheck, (until - now).coerceAtLeast(1L))
        return true
    }

    private fun onForegroundChanged(pkg: String) {
        val repo = AppGraph.repository
        val managed = repo.appFor(pkg)
        if (managed == null || !managed.enabled || !inScope(pkg)) {
            // not managed: nothing to do, but keep the session clock clean
            AppGraph.sessions.cancel()
            return
        }

        val now = System.currentTimeMillis()

        if (respectQuietPeriod(pkg, now)) return

        // The user picked a usage window: never pause again before it ends.
        val deadline = repo.reInterventionDeadline(pkg)
        if (deadline != null && now < deadline) {
            Log.d(TAG, "Quiet until re-intervention for $pkg (${(deadline - now) / 1000}s left)")
            AppGraph.sessions.begin(pkg, SystemClock.elapsedRealtime(), System.currentTimeMillis())
            armReIntervention(pkg, deadline)
            return
        }
        if (deadline != null && now >= deadline) {
            Log.d(TAG, "Re-intervention overdue for $pkg — firing now")
            launchIntervention(pkg, BlockKind.RE_INTERVENTION_SHIELD, 10_000)
            return
        }

        val snapshot = repo.snapshot(pkg, now)
        val decision = AppGraph.engine.evaluate(pkg,
            if (managed.protectsChannelsOnly) snapshot.copy(inChannels = true) else snapshot)
        when (decision) {
            is Decision.Allow -> {
                Log.d(TAG, "Allowing $pkg (${decision.reason})")
                AppGraph.sessions.begin(pkg, SystemClock.elapsedRealtime(), System.currentTimeMillis())
            }
            is Decision.Intervene -> {
                Log.d(TAG, "App $pkg is blocked — showing intervention")
                launchIntervention(pkg, decision.kind, decision.durationMs)
            }
            is Decision.Block -> {
                Log.d(TAG, "Hard-blocking $pkg (${decision.kind})")
                launchIntervention(pkg, decision.kind, 0)
            }
        }
    }

    private fun cancelLaunch() {
        launchRetry?.let { handler.removeCallbacks(it) }
        launchRetry = null
        pendingLaunchId = null
        pendingLaunchPackage = null
        pendingPauseIntent = null
    }

    fun interventionVisible(requestId: String, pkg: String, requestedAt: Long) {
        if (requestId != pendingLaunchId || pkg != pendingLaunchPackage) return
        val launch = pendingPauseIntent ?: return
        visiblePause = VisiblePause(pkg, requestId, launch, SystemClock.uptimeMillis())
        Log.i(TAG, "intervention visible: $pkg request=$requestId latency=${SystemClock.uptimeMillis() - requestedAt}ms")
        cancelLaunch()
        onSwitch(packageName, "intervention resumed", endedByIntervention = true)
    }

    fun interventionFinished(requestId: String?) {
        if (visiblePause?.id == requestId) visiblePause = null
        if (pendingLaunchId == requestId) cancelLaunch()
    }

    internal fun canGuardRedirect(target: String): Boolean =
        instance === this && target !in ignoredPackages && target !in launchers && canIntervene()

    // Some vendors omit a focused window during the first few frames of a task switch.
    // Only a root belonging to the requested app counts as a positive result.
    private fun activeTarget(watch: RedirectWatch): String? = runCatching {
        rootInActiveWindow?.packageName?.toString()?.takeIf { it == watch.target }
    }.getOrNull()

    internal fun watchRedirect(watch: RedirectWatch, onResult: (Boolean) -> Unit) {
        resolveRedirect(false)
        redirect = watch
        redirectResult = onResult
        val poll = object : Runnable {
            override fun run() {
                if (redirect !== watch) return
                if (instance !== this@OpalAccessibilityService || !canIntervene()) {
                    resolveRedirect(false)
                    return
                }
                val top = topApplicationPackage() ?: activeTarget(watch)
                val now = SystemClock.uptimeMillis()
                when (watch.observe(now, top, packageName)) {
                    RedirectWatch.Action.CONFIRM -> confirmDestination(watch)
                    RedirectWatch.Action.CANCEL -> {
                        resolveRedirect(false)
                        if (top == watch.source) onSwitch(top, "source returned", top)
                    }
                    else -> handler.postDelayed(this, if (now - watch.issuedAt < 2500L) 150L else 500L)
                }
            }
        }
        redirectPoll = poll
        handler.postDelayed(poll, 100L)
    }

    private fun confirmDestination(watch: RedirectWatch) {
        if (redirect !== watch) return
        lastHandoff = watch.source to SystemClock.uptimeMillis()
        interventionFinished(watch.requestId)
        // Complete the original activity before a protected target reuses its singleTask.
        resolveRedirect(true)
        onSwitch(watch.target, "redirect confirmed", focused = watch.target)
    }

    internal fun cancelRedirect(watch: RedirectWatch) {
        if (redirect === watch) resolveRedirect(false)
    }

    private fun resolveRedirect(success: Boolean) {
        val callback = redirectResult ?: return
        redirectPoll?.let { handler.removeCallbacks(it) }
        redirectPoll = null
        redirectResult = null
        redirect = null
        callback(success)
    }

    private fun launchIntervention(pkg: String, kind: BlockKind, durationMs: Int) {
        removeExitCover()
        if (pendingLaunchPackage == pkg) return
        val requestId = java.util.UUID.randomUUID().toString()
        val intent = Intent(this, InterventionActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION
            )
            putExtra(InterventionActivity.EXTRA_REQUEST_ID, requestId)
            putExtra(InterventionActivity.EXTRA_REQUESTED_AT, SystemClock.uptimeMillis())
            putExtra(InterventionActivity.EXTRA_PACKAGE, pkg)
            if (pkg == WECHAT_PACKAGE && channelsMode()) putExtra(InterventionActivity.EXTRA_CHANNELS, true)
            putExtra(InterventionActivity.EXTRA_KIND, kind.name)
            putExtra(InterventionActivity.EXTRA_DURATION_MS, durationMs)
        }
        startPause(pkg, requestId, intent)
    }

    private fun startPause(pkg: String, requestId: String, intent: Intent) {
        if (pendingLaunchId == requestId || !inScope(pkg) || respectQuietPeriod(pkg)) return
        cancelLaunch()
        pendingLaunchId = requestId
        pendingLaunchPackage = pkg
        pendingPauseIntent = intent
        fun start(): Boolean = runCatching { startActivity(intent); true }
            .getOrElse {
                Log.e(TAG, "Could not start intervention for $pkg", it)
                false
            }
        if (!start()) { cancelLaunch(); return }
        var tries = 0
        val retry = object : Runnable {
            override fun run() {
                if (pendingLaunchId != requestId || respectQuietPeriod(pkg)) return
                // Never let a stale request steal focus from a different app or a locked screen.
                if (!canIntervene() || currentForegroundPackage() != pkg || !inScope(pkg) || tries >= 2) {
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

    private fun endPreviousSession(endedByHome: Boolean, endedByIntervention: Boolean = false) {
        val session = AppGraph.sessions.end(SystemClock.elapsedRealtime()) ?: return
        if (session.durationMs == 0L) return
        val repository = AppGraph.repository
        val threshold = repository.state.value.settings.validOpenThresholdMs
        repository.recordAttempt(OpenAttempt(
            packageName = session.pkg,
            startedAt = session.startedAt,
            endedAt = session.startedAt + session.durationMs,
            durationMs = session.durationMs,
            outcome = SessionAccounting.classify(session.durationMs, endedByHome, threshold, endedByIntervention),
            endedByHome = endedByHome
        ))
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        resolveRedirect(false)
        connectionJob?.cancel()
        handler.removeCallbacksAndMessages(null)
        endPreviousSession(endedByHome = false)
        resetChannels()
        removeExitCover()
        transitions.reset()
        visiblePause = null
        Log.w(TAG, "accessibility unbound")
        instance = null
        connection.value = false
        cancelLaunch()
        cancelReIntervention()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        resolveRedirect(false)
        resetChannels()
        removeExitCover()
        if (screenReceiverRegistered) unregisterReceiver(screenReceiver)
        endPreviousSession(endedByHome = false)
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
