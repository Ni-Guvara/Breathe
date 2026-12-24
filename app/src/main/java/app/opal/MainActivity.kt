package app.opal

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalColors
import app.opal.core.design.WaveMark
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import app.opal.feature.intervention.PreviewActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.opal.core.design.OpalTheme
import app.opal.core.service.OpalAccessibilityService
import app.opal.core.service.ReInterventionScheduler
import app.opal.navigation.OpalNavHost

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        AppGraph.init(this)
        // Retire any legacy polling service; accessibility is bound by the system.
        app.opal.core.service.GuardService.start(this)
        lifecycleScope.launch {
            runCatching { AppGraph.repository.awaitReady() }
                .onSuccess { handleDebugIntent(intent) }
                .onFailure { Log.e(TAG, "Protection configuration unavailable", it) }
        }
        setContent {
            OpalTheme {
                val ready by AppGraph.repository.ready.collectAsState()
                val failed by AppGraph.repository.loadFailed.collectAsState()
                if (ready) OpalNavHost()
                else OpalBackground {
                    Column(Modifier.align(Alignment.Center).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        WaveMark()
                        if (failed) androidx.compose.material3.Text(
                            "保护设置读取失败，请重新打开 breathe", color = OpalColors.Text)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lifecycleScope.launch {
            runCatching { AppGraph.repository.awaitReady() }
                .onSuccess { handleDebugIntent(intent) }
                .onFailure { Log.e(TAG, "Protection configuration unavailable", it) }
        }
    }

    /**
     * Debug-only hooks so the pause timeline can be driven from adb:
     *
     *   adb shell am start -n app.opal.onesec/app.opal.MainActivity \
     *       --es debug_cmd continue --es debug_pkg tv.danmaku.bili --ei debug_sec 60
     */
    private fun handleDebugIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG || (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) return
        val cmd = intent?.getStringExtra("debug_cmd") ?: return
        val pkg = intent.getStringExtra("debug_pkg") ?: "tv.danmaku.bili"
        when (cmd) {
            "preview" -> PreviewActivity.start(this)
            "continue" -> {
                val sec = intent.getIntExtra("debug_sec", 60).coerceIn(10, 300)
                val deadline = System.currentTimeMillis() + sec * 1000L
                AppGraph.repository.markOpenNow(pkg)
                AppGraph.repository.markReIntervention(pkg, deadline)
                ReInterventionScheduler.schedule(this, pkg, deadline)
                OpalAccessibilityService.instance?.scheduleReIntervention(pkg, sec)
                Log.d(TAG, "debug continue $pkg, re-intervention in ${sec}s")
            }
            "intervene" -> {
                val launch = Intent(this, app.opal.feature.intervention.InterventionActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    putExtra(app.opal.feature.intervention.InterventionActivity.EXTRA_PACKAGE, pkg)
                    putExtra(
                        app.opal.feature.intervention.InterventionActivity.EXTRA_KIND,
                        app.opal.core.model.BlockKind.INTERVENTION.name
                    )
                }
                runCatching { startActivity(launch) }
            }
            "reset" -> {
                AppGraph.repository.clearLastOpen(pkg)
                AppGraph.repository.clearReIntervention(pkg)
                Log.d(TAG, "debug reset $pkg")
            }
            "cover" -> {
                app.opal.core.service.InstantCover.show(
                    this,
                    pkg,
                    AppGraph.catalog.labelOf(pkg) ?: pkg
                )
                Log.d(TAG, "cover shown")
            }
            "uncover" -> {
                app.opal.core.service.InstantCover.hide()
                Log.d(TAG, "cover hidden")
            }
            "analytics" -> {
                val days = intent.getIntExtra("debug_days", 30).coerceIn(1, 365)
                Log.d(TAG, "analytics($days)=" + AppGraph.repository.analyticsJson(days))
            }
            "state" -> {
                val state = AppGraph.repository.state.value
                Log.d(
                    TAG,
                    "debug state: opens24h=${AppGraph.repository.opensLast24h(pkg)} " +
                        "lastOpen=${state.lastOpenAt[pkg]} reAt=${state.reInterventionAt[pkg]} " +
                        "attempts=${state.attempts.size}"
                )
            }
            "clear" -> {
                AppGraph.repository.clearReIntervention(pkg)
                ReInterventionScheduler.cancel(this, pkg)
                Log.d(TAG, "debug cleared $pkg")
            }
        }
    }

    companion object {
        private const val TAG = "OpalDebug"
    }
}
