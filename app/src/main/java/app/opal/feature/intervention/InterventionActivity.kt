package app.opal.feature.intervention

import android.os.SystemClock
import app.opal.core.service.RedirectWatch
import app.opal.core.model.ManagedApp
import app.opal.core.model.Prelude
import app.opal.core.model.PreludeMode
import app.opal.core.model.FrictionMode
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import app.opal.feature.quiet.rememberQuietActive
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import app.opal.AppGraph
import app.opal.core.design.OpalTheme
import app.opal.core.model.BlockKind
import app.opal.core.service.AppLauncher
import app.opal.core.service.InstantCover
import app.opal.core.service.MediaPause
import app.opal.core.service.OpalAccessibilityService
import app.opal.core.service.ReInterventionScheduler

/**
 * The pause screen. Single instance, excluded from recents, portrait.
 *
 * Returning home keeps the target process alive. Only a verified Channels pause also
 * closes the viewer, so reopening WeChat restores the ordinary page.
 *
 * The pause is `singleTask`, so a second pause for another app arrives through [onNewIntent].
 * Everything rendered reads from the observable state below — otherwise the ring/icon would keep
 * showing the previous app (B-02).
 */
class InterventionActivity : ComponentActivity() {

    private var currentPackage: String = ""
    private var declined: Boolean = false
    private var quietExit = false
    private var choiceMade = false
    private var redirectWatch: RedirectWatch? = null
    private val redirecting = mutableStateOf(false)
    private val redirectError = mutableStateOf(false)
    private val requestState = mutableStateOf<String?>(null)
    private val packageState = mutableStateOf("")
    private val kindState = mutableStateOf(BlockKind.INTERVENTION)
    private val stageState = mutableIntStateOf(0)
    private val durationState = mutableIntStateOf(10_000)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // kill the OEM “card” transition: the pause must appear as a cut, not a slide
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        AppGraph.init(this)
        if (finishIfSuppressed(intent.getStringExtra(EXTRA_REQUEST_ID))) return
        if (!applyIntent(intent)) {
            finish()
            return
        }

        android.util.Log.d("OpalPause", "onCreate at ${android.os.SystemClock.uptimeMillis()}")
        setContent {
            OpalTheme {
                val pkg = packageState.value
                val state by AppGraph.repository.state.collectAsState()
                if (rememberQuietActive(state.quietPeriods)) {
                    // A scheduled period can start while the pause or message is on screen.
                    LaunchedEffect(requestState.value) { finishIfSuppressed() }
                } else if (pkg.isNotBlank()) {
                    val request = requestState.value
                    key(request, pkg) {
                        fun current() = !choiceMade && pkg == currentPackage &&
                            request == requestState.value && !finishIfSuppressed()
                        PauseFlow(
                            packageName = pkg,
                            kind = kindState.value,
                            durationMs = durationState.value,
                            initialStage = stageState.value,
                            redirecting = redirecting.value,
                            redirectError = redirectError.value,
                            onRedirect = { target ->
                                if (current() && !redirecting.value) startRedirect(pkg, target, request)
                            },
                            onEnter = { seconds -> if (current()) handleEnter(seconds) },
                            onLeave = { if (current()) goHome() }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (finishIfSuppressed(intent.getStringExtra(EXTRA_REQUEST_ID))) return
        // B-02: re-bind everything to the new app instead of reusing the previous render state.
        if (applyIntent(intent) && hasWindowFocus() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            confirmPause()
        }
    }

    // Do not debit an allowance, record a dismissal, start a new timer or send the user home.
    private fun finishIfSuppressed(incoming: String? = null): Boolean {
        // A late or restored viewer request must never cover a normal WeChat page.
        val staleViewer = intent.getBooleanExtra(EXTRA_CHANNELS, false) &&
            OpalAccessibilityService.instance?.hasChannelsRequest(incoming ?: requestState.value) != true
        if (!staleViewer && AppGraph.repository.quietUntil() == null) return false
        if (!quietExit) {
            quietExit = true
            choiceMade = true
            stopWatchingRedirect()
            OpalAccessibilityService.instance?.interventionFinished(requestState.value)
            InstantCover.hide()
            finish()
        }
        if (incoming != null) OpalAccessibilityService.instance?.interventionFinished(incoming)
        return true
    }

    private fun applyIntent(intent: Intent?): Boolean {
        val pkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: return false
        if (pkg.isBlank()) return false
        val request = intent.getStringExtra(EXTRA_REQUEST_ID)
        if (request != null && request == requestState.value) return true
        stopWatchingRedirect()
        redirectError.value = false
        requestState.value = request
        declined = false
        choiceMade = false
        currentPackage = pkg
        packageState.value = pkg
        kindState.value = runCatching {
            BlockKind.valueOf(intent.getStringExtra(EXTRA_KIND) ?: "")
        }.getOrDefault(BlockKind.INTERVENTION)
        stageState.value = intent.getIntExtra(EXTRA_STAGE, 0)
        durationState.value = intent.getIntExtra(EXTRA_DURATION_MS, 10_000)
        return true
    }

    override fun onStart() {
        super.onStart()
        android.util.Log.d("OpalPause", "onStart at ${android.os.SystemClock.uptimeMillis()}")
        // freeze whatever the managed app is playing (video / music / podcast)
        if (!finishIfSuppressed()) MediaPause.pause(this)
    }

    override fun onStop() {
        // After “返回桌面” the app stays in the background: hold the focus long enough that it
        // cannot silently resume playback behind the launcher.
        // Only a debug intervention lacks a service request. It has no pause record to settle.
        if (redirecting.value && requestState.value == null) {
            choiceMade = true
            redirecting.value = false
            finish()
        }
        MediaPause.resumeSoon(this, if (quietExit) 0L else if (declined) 6_000L else 900L)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        InstantCover.hide()
        if (hasWindowFocus()) confirmPause()
    }

    override fun onPostResume() {
        super.onPostResume()
        if (hasWindowFocus()) confirmPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) confirmPause()
    }

    private fun pauseId(): Long? = requestState.value?.let { java.util.UUID.fromString(it).leastSignificantBits }

    private fun confirmPause() {
        if (choiceMade || finishIfSuppressed()) return
        val request = requestState.value ?: return
        val id = pauseId() ?: return
        val repo = AppGraph.repository
        repo.recordPauseNow(id, currentPackage, kindState.value)
        OpalAccessibilityService.instance?.interventionVisible(
            request, currentPackage, intent.getLongExtra(EXTRA_REQUESTED_AT, 0L)
        )
        if (kindState.value == BlockKind.RE_INTERVENTION_SHIELD &&
            repo.reInterventionDeadline(currentPackage)?.let { it <= System.currentTimeMillis() } == true) {
            repo.clearReIntervention(currentPackage)
            ReInterventionScheduler.cancel(this, currentPackage)
        }
    }

    private fun startRedirect(pkg: String, target: String, request: String?) {
        if (!hasWindowFocus() || !kindState.value.allowsPrelude(stageState.value)) return
        // A fast tap can precede the first RESUMED focus callback on some devices.
        confirmPause()
        if (choiceMade) return
        val service = OpalAccessibilityService.instance
        val issuedAt = SystemClock.uptimeMillis()
        redirectError.value = false
        if (!AppLauncher.requestRedirect(this, pkg, target, request)) {
            redirectError.value = true
            return
        }
        redirecting.value = true
        if (request == null) return
        if (service == null) {
            redirecting.value = false
            redirectError.value = true
            return
        }
        val watch = RedirectWatch(request, pkg, target, issuedAt)
        redirectWatch = watch
        // Keep the opaque activity in place under OEM confirmation dialogs. Closing it now
        // would expose the protected app and immediately trigger another intervention.
        service.watchRedirect(watch) { success ->
            if (redirectWatch !== watch || requestState.value != request || choiceMade) return@watchRedirect
            redirectWatch = null
            redirecting.value = false
            redirectError.value = !success
            if (success) {
                choiceMade = true
                AppGraph.repository.dismissPause(pauseId())
                finish()
            }
        }
    }

    private fun stopWatchingRedirect() {
        val watch = redirectWatch
        redirectWatch = null
        redirecting.value = false
        if (watch != null) OpalAccessibilityService.instance?.cancelRedirect(watch)
    }

    override fun onDestroy() {
        stopWatchingRedirect()
        InstantCover.hide()
        super.onDestroy()
    }

    private fun handleEnter(seconds: Int) {
        val pkg = currentPackage
        if (pkg.isBlank()) {
            finish()
            return
        }
        if (choiceMade) return
        choiceMade = true
        stopWatchingRedirect()
        OpalAccessibilityService.instance?.interventionFinished(requestState.value)
        val now = System.currentTimeMillis()
        val deadline = now + seconds * 1000L
        AppGraph.repository.continueFromPause(pkg, pauseId(), now, deadline)
        ReInterventionScheduler.schedule(this, pkg, deadline)
        OpalAccessibilityService.instance?.scheduleReIntervention(pkg, seconds)

        // Channels lives inside WeChat. Relaunching WeChat here can replace the feed with chats.
        if (AppGraph.repository.appFor(pkg)?.protectsChannelsOnly != true) AppLauncher.open(this, pkg)
        finish()
    }

    private fun goHome() {
        if (choiceMade) return
        choiceMade = true
        stopWatchingRedirect()
        val service = OpalAccessibilityService.instance
        val request = requestState.value
        val leaveViewer = intent.getBooleanExtra(EXTRA_CHANNELS, false) && hasWindowFocus() &&
            service?.leaveChannelsForHome(request, window) {
                // A new intent can reuse this Activity while the transition is being drawn.
                if (requestState.value == request && !isFinishing && !isDestroyed) {
                    finish()
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                }
            } == true
        service?.interventionFinished(request)
        declined = true
        AppGraph.repository.dismissPause(pauseId())
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        // B-01: the user does not want to enter, so make the app stop its playback as well
        MediaPause.stopPlayback(this)
        if (!leaveViewer) {
            runCatching { startActivity(homeIntent()) }
            finish()
        }
    }

    companion object {
        internal fun homeIntent() = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        const val EXTRA_CHANNELS = "extra_channels"
        const val EXTRA_REQUEST_ID = "extra_request_id"
        const val EXTRA_REQUESTED_AT = "extra_requested_at"
        const val EXTRA_PACKAGE = "extra_package"
        const val EXTRA_KIND = "extra_kind"
        const val EXTRA_DURATION_MS = "extra_duration_ms"
        const val EXTRA_STAGE = "extra_stage"
    }
}

/** Previews can show a draft without committing rules or triggering a real intervention. */
class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        AppGraph.init(this)
        val mode = FrictionMode.entries.firstOrNull { it.name == intent.getStringExtra(MODE) }
        val sample = intent.getStringExtra(PACKAGE)?.let { pkg ->
            ManagedApp(
                packageName = pkg,
                label = intent.getStringExtra(LABEL) ?: pkg,
                friction = mode ?: FrictionMode.BREATHING,
                prelude = Prelude(
                    mode = PreludeMode.entries.firstOrNull { it.name == intent.getStringExtra(PRELUDE) }
                        ?: PreludeMode.NONE,
                    target = intent.getStringExtra(TARGET).orEmpty(),
                    message = intent.getStringExtra(MESSAGE).orEmpty()
                )
            )
        }
        setContent {
            OpalTheme {
                PauseFlow(
                    packageName = sample?.packageName.orEmpty(),
                    sample = sample,
                    kind = BlockKind.INTERVENTION,
                    durationMs = 10_000,
                    preview = true,
                    previewMode = mode,
                    fromSettings = intent.getBooleanExtra(FROM_SETTINGS, false),
                    onEnter = { finish() },
                    onLeave = { finish() }
                )
            }
        }
    }

    companion object {
        private const val MODE = "preview_mode"
        private const val FROM_SETTINGS = "from_settings"

        private const val PACKAGE = "preview_package"
        private const val LABEL = "preview_label"
        private const val PRELUDE = "preview_prelude"
        private const val TARGET = "preview_target"
        private const val MESSAGE = "preview_message"

        fun start(
            context: Context,
            mode: FrictionMode? = null,
            fromSettings: Boolean = false,
            sample: ManagedApp? = null
        ) {
            context.startActivity(Intent(context, PreviewActivity::class.java).apply {
                putExtra(MODE, (sample?.friction ?: mode)?.name)
                putExtra(FROM_SETTINGS, fromSettings)
                sample?.let {
                    putExtra(PACKAGE, it.packageName)
                    putExtra(LABEL, it.protectionLabel)
                    putExtra(PRELUDE, it.prelude.mode.name)
                    putExtra(TARGET, it.prelude.target)
                    putExtra(MESSAGE, it.prelude.message)
                }
            })
        }
    }
}
