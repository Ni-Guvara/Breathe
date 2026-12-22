package app.opal.navigation

import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import app.opal.feature.friction.RulesScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.platform.LocalContext
import app.opal.core.service.OpalPermissions
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.feature.addapps.AddAppsScreen
import app.opal.feature.friction.FrictionScreen
import app.opal.feature.home.HomeScreen
import app.opal.feature.permissions.PermissionsScreen
import app.opal.feature.settings.SettingsScreen
import app.opal.feature.stats.StatsScreen

object Routes {
    const val HOME = "home"
    const val RULES = "rules"
    const val STATS = "stats"
    const val ME = "me"
    const val ADD_APPS = "add_apps"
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
                    onAddApps = { navController.navigate(Routes.ADD_APPS) },
                    onOpenStats = { navController.navigate(Routes.STATS) },
                    onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) },
                    onOpenFriction = { navController.navigate(Routes.FRICTION) }
                )
            }
            composable(Routes.RULES) {
                RulesScreen(
                    onAddApps = { navController.navigate(Routes.ADD_APPS) },
                    onOpenFriction = { navController.navigate(Routes.FRICTION) }
                )
            }
            composable(Routes.STATS) {
                StatsScreen(onCheckProtection = { navController.navigate(Routes.PERMISSIONS) })
            }
            composable(Routes.ME) {
                SettingsScreen(
                    onAddApps = { navController.navigate(Routes.ADD_APPS) },
                    onOpenPermissions = { navController.navigate(Routes.PERMISSIONS) }
                )
            }
            composable(Routes.ADD_APPS) { AddAppsScreen(onDone = { navController.popBackStack() }) }
            composable(Routes.PERMISSIONS) {
                PermissionsScreen(
                    onBack = { navController.popBackStack() },
                    hasBack = navController.previousBackStackEntry != null,
                    onFinished = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.PERMISSIONS) { inclusive = true }
                            launchSingleTop = true
                        }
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
                modifier = Modifier
                    .padding(horizontal = OpalDimens.BottomBarInset, vertical = 10.dp)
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
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(OpalDimens.BottomBarHeight)
            .background(Color(0xEB1C2941), RoundedCornerShape(OpalDimens.BottomBarRadius))
            .border(1.dp, Color(0x12BAD7DE), RoundedCornerShape(OpalDimens.BottomBarRadius)),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { tab ->
            val selected = current == tab.route
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .size(width = 72.dp, height = 56.dp)
                    .selectable(selected, role = Role.Tab) { onSelect(tab.route) },
                verticalArrangement = Arrangement.Center
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (selected) {
                        Box(
                            Modifier
                                .size(width = 43.dp, height = 28.dp)
                                .background(
                                    OpalColors.Accent.copy(alpha = 0.07f),
                                    RoundedCornerShape(12.dp)
                                )
                        )
                    }
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = null,
                        tint = if (selected) OpalColors.Accent else OpalColors.Quiet,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Text(
                    text = tab.label,
                    color = if (selected) OpalColors.Accent else OpalColors.Quiet,
                    fontSize = 10.sp
                )
            }
        }
    }
}
