package app.opal.feature.intervention

import app.opal.core.model.FrictionMode
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.key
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
 * Leaving is done with a HOME intent — never finishAffinity/killProcess (see PRD §5.5):
 * the target app stays alive underneath, the user is simply taken to the launcher.
 *
 * The pause is `singleTask`, so a second pause for another app arrives through [onNewIntent].
 * Everything rendered reads from the observable state below — otherwise the ring/icon would keep
 * showing the previous app (B-02).
 */
class InterventionActivity : ComponentActivity() {

    private var currentPackage: String = ""
    private var declined: Boolean = false
    private var choiceMade = false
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
        if (!applyIntent(intent)) {
            finish()
            return
        }

        android.util.Log.d("OpalPause", "onCreate at ${android.os.SystemClock.uptimeMillis()}")
        setContent {
            OpalTheme {
                val pkg = packageState.value
                if (pkg.isNotBlank()) {
                    key(requestState.value) { InterventionScreen(
                        packageName = pkg,
                        kind = kindState.value,
                        durationMs = durationState.value,
                        initialStage = stageState.value,
                        onEnter = { seconds -> handleEnter(seconds) },
                        onLeave = { goHome() }
                    ) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // B-02: re-bind everything to the new app instead of reusing the previous render state.
        if (applyIntent(intent) && hasWindowFocus() && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) {
            confirmPause()
        }
    }

    private fun applyIntent(intent: Intent?): Boolean {
        val pkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: return false
        if (pkg.isBlank()) return false
        val request = intent.getStringExtra(EXTRA_REQUEST_ID)
        if (request != null && request == requestState.value) return true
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
        MediaPause.pause(this)
    }

    override fun onStop() {
        // After “返回桌面” the app stays in the background: hold the focus long enough that it
        // cannot silently resume playback behind the launcher.
        MediaPause.resumeSoon(this, if (declined) 6_000L else 900L)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        InstantCover.hide()
        if (hasWindowFocus()) confirmPause()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) confirmPause()
    }

    private fun pauseId(): Long? = requestState.value?.let { java.util.UUID.fromString(it).leastSignificantBits }

    private fun confirmPause() {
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

    override fun onDestroy() {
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
        OpalAccessibilityService.instance?.interventionFinished(requestState.value)
        val now = System.currentTimeMillis()
        val deadline = now + seconds * 1000L
        AppGraph.repository.continueFromPause(pkg, pauseId(), now, deadline)
        ReInterventionScheduler.schedule(this, pkg, deadline)
        OpalAccessibilityService.instance?.scheduleReIntervention(pkg, seconds)

        // F-01: jump straight into the target app instead of relying on “it is still behind us”
        AppLauncher.open(this, pkg)
        finish()
    }

    private fun goHome() {
        if (choiceMade) return
        choiceMade = true
        OpalAccessibilityService.instance?.interventionFinished(requestState.value)
        declined = true
        AppGraph.repository.dismissPause(pauseId())
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        // B-01: the user does not want to enter, so make the app stop its playback as well
        MediaPause.stopPlayback(this)
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(home) }
        finish()
    }

    companion object {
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
        setContent {
            OpalTheme {
                InterventionScreen(
                    packageName = "",
                    kind = BlockKind.INTERVENTION,
                    durationMs = 10_000,
                    preview = true,
                    previewMode = FrictionMode.entries.firstOrNull { it.name == intent.getStringExtra(MODE) },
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

        fun start(context: Context, mode: FrictionMode? = null, fromSettings: Boolean = false) {
            context.startActivity(Intent(context, PreviewActivity::class.java)
                .putExtra(MODE, mode?.name)
                .putExtra(FROM_SETTINGS, fromSettings))
        }
    }
}
