package app.opal.core.service

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.core.app.NotificationManagerCompat

/** Only public Android screens. Some OEMs omit a page or reject package: data. */
internal enum class SettingsPage(val action: String, val forApp: Boolean = false) {
    ACCESSIBILITY(Settings.ACTION_ACCESSIBILITY_SETTINGS),
    APP_INFO(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true),
    APPS(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS),
    BATTERY(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
    USAGE(Settings.ACTION_USAGE_ACCESS_SETTINGS),
    APP_OVERLAY(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true),
    OVERLAYS(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
    SYSTEM(Settings.ACTION_SETTINGS);

    private fun fallback(): SettingsPage? = when (this) {
        BATTERY -> APP_INFO
        APP_INFO -> APPS
        APP_OVERLAY -> OVERLAYS
        SYSTEM -> null
        else -> SYSTEM
    }

    fun open(launch: (SettingsPage) -> Unit): SettingsPage? {
        var page: SettingsPage? = this
        while (page != null) {
            try {
                launch(page)
                return page
            } catch (_: RuntimeException) {
                // Includes missing, non-exported and manufacturer-restricted activities.
                page = page.fallback()
            }
        }
        return null
    }
}

object OpalPermissions {
    fun accessibilityEnabled(context: Context): Boolean {
        val expected = ComponentName(context, OpalAccessibilityService::class.java)
        val enabled = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull()
        if (enabled.orEmpty().split(':').any { ComponentName.unflattenFromString(it.trim()) == expected }) {
            return true
        }
        // A filtered or inaccessible secure setting need not mean the service is disabled.
        return runCatching {
            context.getSystemService(AccessibilityManager::class.java)
                ?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.any { info -> info.id?.let { ComponentName.unflattenFromString(it) } == expected } == true
        }.getOrDefault(false)
    }

    // Unknown is distinct from denied on systems that restrict the query itself.
    fun overlayEnabled(context: Context): Boolean? = runCatching { Settings.canDrawOverlays(context) }.getOrNull()

    fun usageAccessEnabled(context: Context): Boolean? = runCatching {
        context.getSystemService(AppOpsManager::class.java)?.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        )?.let { it == AppOpsManager.MODE_ALLOWED }
    }.getOrNull()

    fun isIgnoringBatteryOptimizations(context: Context): Boolean? = runCatching {
        context.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName)
    }.getOrNull()

    fun notificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    internal fun open(context: Context, target: SettingsPage): SettingsPage? = target.open { page ->
        val intent = Intent(page.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (page.forApp) intent.data = Uri.fromParts("package", context.packageName, null)
        context.startActivity(intent)
    }
}
