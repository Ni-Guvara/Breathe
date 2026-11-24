package app.opal.core.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo

data class InstalledApp(val packageName: String, val label: String)

/** Reads the launcher-visible app list. Kept in one place so the UI never touches PackageManager. */
class AppCatalog(context: Context) {

    private val pm: PackageManager = context.applicationContext.packageManager
    private val selfPackage: String = context.applicationContext.packageName

    @Suppress("DEPRECATION")
    fun launcherApps(): List<InstalledApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)
        return resolved
            .mapNotNull { ri ->
                val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                InstalledApp(pkg, ri.loadLabel(pm).toString())
            }
            .filterNot { it.packageName == selfPackage }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    /** Every package that can be a home screen. */
    @Suppress("DEPRECATION")
    fun homePackages(): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val declared = pm.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .toSet()
        // OEM launchers launch several helper windows (app drawer, search, assistant) whose
        // package is not registered as HOME. Treat them as “on the launcher” as well.
        val helperNames = listOf(
            "com.miui.personalassistant",
            "com.miui.newhome",
            "com.android.quicksearchbox",
            "com.google.android.apps.nexuslauncher",
            "com.android.launcher3"
        )
        val helpers = helperNames.filter { pkg ->
            runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess
        }
        return declared + helpers
    }

    fun labelOf(pkg: String): String? = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()

    fun isInstalled(pkg: String): Boolean =
        runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess
}
