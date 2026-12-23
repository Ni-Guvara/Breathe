package app.opal.core.service

import app.opal.BuildConfig
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.widget.Toast
import app.opal.AppGraph
import app.opal.core.data.OpalState
import app.opal.core.model.BlockKind
import app.opal.core.model.OpenOutcome
import app.opal.core.model.PreludeMode
import app.opal.core.model.canRedirect
import java.util.UUID

/** Only the currently configured edge and the original, still-undecided pause may be used. */
internal fun OpalState.authorizesRedirect(source: String, target: String, pauseId: Long?): Boolean {
    val app = apps.firstOrNull { it.packageName == source && it.enabled } ?: return false
    if (app.prelude.mode != PreludeMode.REDIRECT || app.prelude.target != target) return false
    if (!canRedirect(source, target, apps)) return false
    // A real accessibility request has an ID. An explicit debug intervention does not.
    if (pauseId == null) return BuildConfig.DEBUG
    val pause = attempts.lastOrNull { it.id == pauseId } ?: return false
    return pause.packageName == source && pause.blockKind == BlockKind.INTERVENTION &&
        pause.outcome == OpenOutcome.PAUSE_SHOWN
}

/**
 * Open another app in as few frames as possible.
 *
 * Order of attempts (each one is a synchronous, no-network call):
 *   1. explicit launcher activity of the package
 *   2. App Links / VIEW intent for the package's web entry (when a deep link is supplied)
 *   3. the store page (so “未安装” still gives the user a way forward)
 */
object AppLauncher {

    private const val TAG = "OpalAppLauncher"

    /**
     * Start exactly one launcher activity after explicit confirmation. Failure leaves the same
     * pause active and undecided. Switching away grants neither package a new usage window.
     */
    fun redirect(context: Context, source: String, target: String, requestId: String?): Boolean {
        val pauseId = requestId?.let {
            runCatching { UUID.fromString(it).leastSignificantBits }.getOrNull() ?: return false
        }
        val repo = AppGraph.repository
        val state = repo.state.value
        if (!state.authorizesRedirect(source, target, pauseId)) return false
        val service = OpalAccessibilityService.instance
        if (state.apps.any { it.packageName == target && it.enabled } &&
            service?.canGuardRedirect(target) != true) return false
        val launch = AppGraph.catalog.launcherIntent(target) ?: return false
        if (!start(context, launch)) return false

        service?.redirectStarted(requestId, target)
        repo.dismissPause(pauseId)
        return true
    }

    /** Returns true when an activity was successfully started. */
    fun open(context: Context, packageName: String, deepLink: String? = null): Boolean {
        val pm = context.packageManager

        val launcher = runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
        if (launcher != null) {
            launcher.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            )
            if (start(context, launcher)) return true
        }

        if (!deepLink.isNullOrBlank()) {
            val view = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (canResolve(context, view) && start(context, view)) return true
        }

        return openStore(context, packageName)
    }

    fun isInstalled(context: Context, packageName: String): Boolean =
        runCatching {
            context.packageManager.getApplicationInfo(packageName, 0)
        }.isSuccess

    private fun openStore(context: Context, packageName: String): Boolean {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (canResolve(context, market) && start(context, market)) return true

        val web = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (start(context, web)) return true

        runCatching {
            Toast.makeText(context, "未安装该应用", Toast.LENGTH_SHORT).show()
        }
        return false
    }

    private fun canResolve(context: Context, intent: Intent): Boolean =
        runCatching {
            context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .isNotEmpty()
        }.getOrDefault(false)

    private fun start(context: Context, intent: Intent): Boolean =
        runCatching { context.startActivity(intent) }
            .onFailure { Log.e(TAG, "could not start $intent", it) }
            .isSuccess
}
