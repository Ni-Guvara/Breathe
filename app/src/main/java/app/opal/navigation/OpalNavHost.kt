package app.opal.navigation

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.service.OpalPermissions
import app.opal.feature.addapps.AddAppsScreen
import app.opal.feature.friction.FrictionScreen
import app.opal.feature.friction.RulesScreen
import app.opal.feature.home.HomeScreen
import app.opal.feature.permissions.PermissionsScreen
import app.opal.feature.quiet.QuietHoursScreen
import app.opal.feature.settings.SettingsScreen
import app.opal.feature.stats.StatsScreen

object Routes {
    const val HOME = "home"
    const val RULES = "rules"
    const val STATS = "stats"
    const val ME = "me"
    const val ADD_APPS = "add_apps"
    const val EDIT_APP = "edit/{pkg}"
    const val QUIET = "quiet"
    const val PERMISSIONS = "permissions"
    const val FRICTION = "friction"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "概览", Icons.Outlined.Home),
    Tab(Routes.RULES, "拦截", Icons.Outlined.Lock),
    Tab(Routes.STATS, "统计", Icons.Outlined.BarChart),
    Tab(Routes.ME, "设置", Icons.Outlined.Tune)
)

@Composable
fun OpalNavHost(navController: NavHostController = rememberNavController()) {
    val context = LocalContext.current
    // After every reinstall MIUI drops the accessibility binding, so land on the fix screen
    // instead of a home screen that silently does nothing.
    val startRoute = rememberSaveable {
        if (OpalPermissions.accessibilityEnabled(context)) Routes.HOME else Routes.PERMISSIONS
    }
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val showBar = current != null && tabs.any { it.route == current }

    // The bar takes its measured height. Only the remaining space belongs to the page.
    Column(Modifier.fillMaxSize().background(OpalColors.Base)
        .systemBarsPadding().displayCutoutPadding().imePadding()) {
        NavHost(
            navController = navController,
            startDestination = startRoute,
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onQuietHours = { navController.navigate(Routes.QUIET) { launchSingleTop = true } },
                    onAddApps = { navController.navigate(Routes.ADD_APPS) },
                    onOpenStats = { navController.navigate(Routes.STATS) },
                    onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) },
                    onOpenFriction = { navController.navigate(Routes.FRICTION) }
                )
            }
            composable(Routes.RULES) {
                RulesScreen(
                    onAddApps = { navController.navigate(Routes.ADD_APPS) },
                    onOpenFriction = { navController.navigate(Routes.FRICTION) },
                    onEditApp = { pkg ->
                        navController.navigate("edit/" + Uri.encode(pkg)) { launchSingleTop = true }
                    }
                )
            }
            composable(Routes.STATS) {
                StatsScreen(onCheckProtection = { navController.navigate(Routes.PERMISSIONS) })
            }
            composable(Routes.ME) {
                SettingsScreen(
                    onQuietHours = { navController.navigate(Routes.QUIET) { launchSingleTop = true } },
                    onAddApps = { navController.navigate(Routes.ADD_APPS) },
                    onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) }
                )
            }
            composable(Routes.QUIET) { QuietHoursScreen(onBack = { navController.popBackStack() }) }
            composable(Routes.ADD_APPS) { AddAppsScreen(onDone = { navController.popBackStack() }) }
            composable(Routes.EDIT_APP) { entry ->
                AddAppsScreen(
                    onDone = { navController.popBackStack() },
                    editPackage = entry.arguments?.getString("pkg")
                )
            }
            composable(Routes.PERMISSIONS) {
                fun finishSetup() {
                    if (!navController.popBackStack(Routes.HOME, inclusive = false)) {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.PERMISSIONS) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
                PermissionsScreen(
                    onBack = { navController.popBackStack() },
                    hasBack = navController.previousBackStackEntry != null,
                    onFinished = ::finishSetup,
                    onChooseApps = {
                        finishSetup()
                        navController.navigate(Routes.ADD_APPS) { launchSingleTop = true }
                    }
                )
            }
            composable(Routes.FRICTION) { FrictionScreen(onBack = { navController.popBackStack() }) }
        }

        if (showBar) {
            OpalBottomBar(
                current = current,
                onSelect = { route ->
                    if (route != current) {
                        navController.navigate(route) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                },
                modifier = Modifier.align(Alignment.CenterHorizontally)
                    .padding(horizontal = OpalDimens.BottomBarInset, vertical = 8.dp)
                    .widthIn(max = 540.dp)
            )
        }
    }
}

@Composable
private fun OpalBottomBar(
    current: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(17.dp)
    BoxWithConstraints(
        modifier.fillMaxWidth()
            .background(OpalColors.Panel, shape)
            .border(1.dp, OpalColors.Stroke, shape)
            .padding(6.dp)
    ) {
        // Reserve a full touch target for every tab. Tall text stacks below its icon.
        val inline = maxWidth / tabs.size >= 42.dp + with(LocalDensity.current) { 28.sp.toDp() }
        Row(
            Modifier.fillMaxWidth().selectableGroup(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val selected = current == tab.route
                val ink = if (selected) OpalColors.PrimaryInk else OpalColors.Muted
                val surface = if (selected) OpalColors.Lime else OpalColors.Panel
                Box(
                    Modifier.weight(1f)
                        .heightIn(min = OpalDimens.BottomBarHeight - 12.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(surface)
                        .selectable(selected, role = Role.Tab) { onSelect(tab.route) }
                        .padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (inline) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(tab.icon, contentDescription = null, tint = ink, modifier = Modifier.size(21.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(tab.label, fontSize = 13.sp, lineHeight = 17.sp,
                                fontWeight = FontWeight.Bold, color = ink)
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(tab.icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.height(2.dp))
                            Text(tab.label, fontSize = 12.sp, lineHeight = 15.sp,
                                fontWeight = FontWeight.Bold, color = ink)
                        }
                    }
                }
            }
        }
    }
}
