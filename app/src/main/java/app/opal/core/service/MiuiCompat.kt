package app.opal.core.service

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * MIUI (and HyperOS) add a per-app switch — “后台弹出界面” — on top of Android's
 * SYSTEM_ALERT_WINDOW. With that switch off, `startActivity` from a background service
 * returns without an exception but the window never appears (MIUI logs
 * “Permission Denied Activity”). There is no public API to read it, so we detect the
 * vendor and deep-link the user to the right screen.
 */
object MiuiCompat {

    val isMiui: Boolean by lazy {
        listOf(Build.MANUFACTURER, Build.BRAND).any { it.equals("xiaomi", true) } ||
            listOf(Build.MANUFACTURER, Build.BRAND).any { it.equals("redmi", true) } ||
            Build.DISPLAY.contains("MIUI", true) ||
            Build.DISPLAY.contains("HyperOS", true)
    }

    /** Opens MIUI's per-app permission editor; falls back to the system app-details page. */
    fun openPermissionEditor(context: Context): Boolean {
        val candidates = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                putExtra("extra_pkgname", context.packageName)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        for (intent in candidates) {
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
        return false
    }
}
