package app.opal.core.data

import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo

data class InstalledApp(val packageName: String, val label: String)

/** Reads the launcher-visible app list. Kept in one place so the UI never touches PackageManager. */
class AppCatalog(context: Context) {

    private val appContext = context.applicationContext
    private val pm: PackageManager = context.applicationContext.packageManager
    private val selfPackage: String = context.applicationContext.packageName

    @Suppress("DEPRECATION")
    private fun launcherActivities(pkg: String? = null): List<ResolveInfo> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)
        val excluded = launcherPackages() + ignoredPackages()
        return pm.queryIntentActivities(intent, 0).filter { result ->
            val activity = result.activityInfo ?: return@filter false
            val app = activity.applicationInfo ?: return@filter false
            activity.packageName != selfPackage && activity.packageName !in excluded && (pkg == null || activity.packageName == pkg) &&
                activity.exported && activity.enabled && app.enabled &&
                (app.flags and ApplicationInfo.FLAG_SUSPENDED) == 0
        }
    }

    fun launcherApps(): List<InstalledApp> =
        launcherActivities()
            .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }

    fun canLaunch(pkg: String): Boolean = launcherIntent(pkg) != null

    /** Resolve the same launcher-visible entry as the picker. Never use a URL or app store. */
    internal fun launcherIntent(pkg: String): Intent? {
        if (pkg.isBlank() || pkg == selfPackage) return null
        val candidates = runCatching { launcherActivities(pkg) }.getOrNull().orEmpty()
        if (candidates.isEmpty()) return null
        // Prefer Android's front door over arbitrary query order (e.g. launcher aliases).
        // Only accept an exported, enabled launcher component from the chosen package.
        val frontDoor = runCatching { pm.getLaunchIntentForPackage(pkg)?.component }.getOrNull()
        val entry = candidates.firstOrNull {
            frontDoor?.packageName == pkg && frontDoor.className == it.activityInfo.name
        } ?: candidates.first()
        return Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(pkg, entry.activityInfo.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }

    // The service ignores keyboards and system panels, so never offer them as protected apps.
    internal fun ignoredPackages(): Set<String> {
        val ime = appContext.getSystemService(InputMethodManager::class.java)
        return ime?.inputMethodList.orEmpty().map { it.packageName }.toSet() + setOf(
            "com.android.systemui", "miui.systemui.plugin", "com.android.permissioncontroller",
            "com.google.android.permissioncontroller"
        )
    }

    @Suppress("DEPRECATION")
    internal fun launcherPackages(): Set<String> =
        pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            .mapNotNull { it.activityInfo?.packageName }.toSet()

    fun homePackages(launchers: Set<String> = launcherPackages()): Set<String> {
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
        return launchers + helpers
    }

    fun labelOf(pkg: String): String? = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()

    fun isInstalled(pkg: String): Boolean =
        runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess
}
