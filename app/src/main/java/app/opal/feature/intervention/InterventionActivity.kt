package app.opal.feature.intervention

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import app.opal.AppGraph
import app.opal.core.design.OpalTheme
import app.opal.core.model.BlockKind
import app.opal.core.service.AppLauncher
import app.opal.core.service.InstantCover
import app.opal.core.service.MediaPause
import app.opal.core.service.OpalAccessibilityService
import app.opal.core.service.ReInterventionScheduler
import kotlinx.coroutines.launch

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
    private val packageState = mutableStateOf("")
    private val kindState = mutableStateOf(BlockKind.INTERVENTION)
    private val stageState = mutableIntStateOf(0)
    private val durationState = mutableIntStateOf(10_000)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // kill the OEM “card” transition: the pause must appear as a cut, not a slide
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        enableEdgeToEdge()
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
                    InterventionScreen(
                        packageName = pkg,
                        kind = kindState.value,
                        durationMs = durationState.value,
                        initialStage = stageState.value,
                        onEnter = { seconds -> handleEnter(seconds) },
                        onLeave = { goHome() }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // B-02: re-bind everything to the new app instead of reusing the previous render state.
        applyIntent(intent)
    }

    private fun applyIntent(intent: Intent?): Boolean {
        val pkg = intent?.getStringExtra(EXTRA_PACKAGE) ?: return false
        if (pkg.isBlank()) return false
        declined = false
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
        // After “我不想进入” the app stays in the background: hold the focus long enough that it
        // cannot silently resume playback behind the launcher.
        MediaPause.resumeSoon(this, if (declined) 6_000L else 900L)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        InstantCover.hide()
        lastResumeAt = System.currentTimeMillis()
        intent.getStringExtra(EXTRA_REQUEST_ID)?.let {
            OpalAccessibilityService.instance?.interventionVisible(
                it, currentPackage, intent.getLongExtra(EXTRA_REQUESTED_AT, 0L)
            )
        }
        // the pause is really on screen — the reminder is consumed
        if (currentPackage.isNotBlank()) {
            AppGraph.repository.clearReIntervention(currentPackage)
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
        // quiet window first: the next foreground event must not re-trigger the pause
        AppGraph.repository.markOpenNow(pkg)
        val deadline = System.currentTimeMillis() + seconds * 1000L
        AppGraph.repository.markReIntervention(pkg, deadline)
        // survives background freezing: an exact alarm re-opens the pause
        ReInterventionScheduler.schedule(this, pkg, deadline)
        lifecycleScope.launch { AppGraph.repository.consumeAllowance(pkg) }
        OpalAccessibilityService.instance?.scheduleReIntervention(pkg, seconds)

        // F-01: jump straight into the target app instead of relying on “it is still behind us”
        AppLauncher.open(this, pkg)
        finish()
    }

    private fun goHome() {
        declined = true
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

        /** Diagnostics: lets the service verify a re-intervention actually surfaced. */
        @Volatile
        var lastResumeAt: Long = 0L

        /** Opens the pause screen from a foreground context (used by the “测试” row in Settings). */
        fun startTest(context: Context, packageName: String) {
            val intent = Intent(context, InterventionActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_PACKAGE, packageName)
                putExtra(EXTRA_KIND, BlockKind.INTERVENTION.name)
                putExtra(EXTRA_DURATION_MS, 10_000)
            }
            context.startActivity(intent)
        }
    }
}
