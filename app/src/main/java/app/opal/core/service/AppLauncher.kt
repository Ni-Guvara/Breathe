package app.opal.core.service

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.widget.Toast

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
