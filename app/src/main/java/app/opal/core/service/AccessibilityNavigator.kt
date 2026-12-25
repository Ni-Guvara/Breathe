package app.opal.core.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings

/** Some ROMs expose the detail page. On stock Android it normally needs a signature permission. */
internal enum class AccessRoute { DETAIL, HIGHLIGHT, LIST, SETTINGS }

internal fun chooseAccessRoute(
    detailAvailable: Boolean,
    open: (AccessRoute) -> Boolean
): AccessRoute? {
    for (route in AccessRoute.entries) {
        if (route == AccessRoute.DETAIL && !detailAvailable) continue
        try {
            if (open(route)) return route
        } catch (_: SecurityException) {
            // An OEM may enforce additional permissions at launch.
        } catch (_: android.content.ActivityNotFoundException) {
            // A component can disappear between resolution and launch.
        } catch (_: IllegalArgumentException) {
            // Some settings apps reject extras.
        }
    }
    return null
}

internal class AccessibilityNavigator(private val context: Context) {
    private val service = ComponentName(context, OpalAccessibilityService::class.java).flattenToString()
    private val detail = resolveSystem(DETAIL_ACTION)
    val canOpenDetail get() = detail != null

    // Only pass service identifiers to an exported system activity usable by this UID.
    @Suppress("DEPRECATION")
    private fun resolveSystem(action: String): ComponentName? = runCatching {
        val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_SYSTEM_ONLY
        context.packageManager.queryIntentActivities(Intent(action), flags)
            .mapNotNull { it.activityInfo }
            .firstOrNull {
                it.exported && it.enabled && it.applicationInfo.enabled &&
                    (it.permission.isNullOrEmpty() ||
                        context.checkSelfPermission(it.permission) == PackageManager.PERMISSION_GRANTED)
            }?.let { ComponentName(it.packageName, it.name) }
    }.getOrNull()

    fun open(listOnly: Boolean = false): AccessRoute? =
        chooseAccessRoute(canOpenDetail && !listOnly) { route ->
            val intent = when (route) {
                AccessRoute.DETAIL -> Intent(DETAIL_ACTION)
                    .setComponent(requireNotNull(detail))
                    .putExtra(Intent.EXTRA_COMPONENT_NAME, service)
                AccessRoute.HIGHLIGHT -> {
                    val page = resolveSystem(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        ?: return@chooseAccessRoute false
                    // These optional preference hints scroll to the service on compatible lists.
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).setComponent(page)
                        .putExtra(HIGHLIGHT_KEY, service)
                        .putExtra(":settings:show_fragment_args", Bundle().apply {
                            putString(HIGHLIGHT_KEY, service)
                        })
                }
                AccessRoute.LIST -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                AccessRoute.SETTINGS -> Intent(Settings.ACTION_SETTINGS)
            }
            context.startActivity(intent)
            true
        }

    private companion object {
        const val DETAIL_ACTION = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
        const val HIGHLIGHT_KEY = ":settings:fragment_args_key"
    }
}
