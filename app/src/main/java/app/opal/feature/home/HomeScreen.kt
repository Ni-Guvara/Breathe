package app.opal.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.opal.AppGraph
import app.opal.core.design.OpalActivityRow
import app.opal.core.design.AppIcon
import app.opal.core.design.OpalBackground
import app.opal.core.design.opalEnter
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalLiveLabel
import app.opal.core.design.OpalMicro
import app.opal.core.design.OpalRing
import app.opal.core.design.OpalRuleCard
import app.opal.core.design.OpalSectionHeader
import app.opal.core.design.OpalStatLine
import app.opal.core.design.clickableNoRipple
import app.opal.core.model.FrictionMode
import app.opal.core.model.OpenOutcome
import app.opal.core.service.OpalAccessibilityService
import app.opal.core.service.OpalPermissions
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun HomeScreen(
    onAddApps: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenFriction: () -> Unit
) {
    val context = LocalContext.current
    val state by AppGraph.repository.state.collectAsState()
    var protection by remember { mutableIntStateOf(OpalPermissions.protectionScore(context)) }
    var accessibilityOn by remember { mutableStateOf(OpalPermissions.accessibilityEnabled(context)) }
    val serviceAlive by OpalAccessibilityService.connected.collectAsState()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        protection = OpalPermissions.protectionScore(context)
        accessibilityOn = OpalPermissions.accessibilityEnabled(context)
    }

    val managed = state.apps.filter { it.enabled }
    val screenMs = AppGraph.repository.todayScreenMs()
    val todaySavedMs = remember(state.attempts.size) { AppGraph.repository.analytics(1).totals.savedMs }
    val weekSavedMs = remember(state.attempts.size) { AppGraph.repository.analytics(7).totals.savedMs }
    val monthSavedMs = remember(state.attempts.size) { AppGraph.repository.analytics(30).totals.savedMs }
    val interventions = AppGraph.repository.todayInterventions()
    val impulses = AppGraph.repository.todayImpulses()
    val heroProgress = (todaySavedMs / (2 * 60 * 60 * 1000f)).coerceIn(0.02f, 1f)

    val todayStart = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val todayAttempts = state.attempts.filter { it.startedAt >= todayStart }
    val validMinutesByPkg = todayAttempts
        .filter { it.outcome == OpenOutcome.VALID }
        .groupBy { it.packageName }
        .mapValues { (_, list) -> list.sumOf { it.durationMs } / 60_000 }
    val pausedToday = todayAttempts
        .filter { it.blockKind != null }
        .groupBy { it.packageName }
        .map { (pkg, list) ->
            PausedApp(
                pkg = pkg,
                label = AppGraph.catalog.labelOf(pkg) ?: pkg,
                pauses = list.size,
                minutes = validMinutesByPkg[pkg] ?: 0L
            )
        }
        .sortedByDescending { it.pauses }
    var showAll by remember { mutableStateOf(false) }

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = OpalDimens.PageH)
                .opalEnter()
        ) {
            Spacer(Modifier.height(26.dp))

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("概览", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
                OpalLiveLabel(
                    text = when {
                        !accessibilityOn -> "保护未生效"
                        !serviceAlive -> "保护服务未连接"
                        managed.isEmpty() -> "尚未添加应用"
                        else -> "保护已开启"
                    },
                    color = if (accessibilityOn && serviceAlive) OpalColors.Accent else OpalColors.Coral
                )
            }

            Spacer(Modifier.height(18.dp))

            if (!accessibilityOn) {
                FixBanner(
                    title = "无障碍未开启",
                    detail = "拦截不会生效，点此去开启",
                    onFix = onOpenPermissions
                )
                Spacer(Modifier.height(10.dp))
            } else if (!serviceAlive) {
                FixBanner(
                    title = "无障碍服务未连接",
                    detail = "已授权但服务没有运行，请关闭再重新开启",
                    onFix = onOpenPermissions
                )
                Spacer(Modifier.height(10.dp))

            }

            // ---- hero ----
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(285.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                OpalMicro("今日节省时间", color = OpalColors.Muted)
                Spacer(Modifier.height(14.dp))
                OpalRing(progress = heroProgress, size = 211.dp) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            formatDuration(todaySavedMs),
                            color = OpalColors.Text,
                            fontSize = 40.sp,
                            fontWeight = FontWeight.Medium,
                            letterSpacing = (-0.055).sp,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                        )
                        Spacer(Modifier.height(10.dp))
                        OpalMicro("今天已拦截 $interventions 次", color = OpalColors.Muted)
                    }
                }
            }

            // ---- stat line ----
            OpalDivider()
            OpalStatLine(
                first = "专注评分" to "${score(screenMs, impulses)}↗",
                second = "屏幕时间" to formatDuration(screenMs),
                third = "保护应用" to "${managed.size}个"
            )
            OpalDivider()

            Spacer(Modifier.height(12.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("本周节省 ${formatDuration(weekSavedMs)}", color = OpalColors.Muted, fontSize = 12.sp)
                Text("本月节省 ${formatDuration(monthSavedMs)}", color = OpalColors.Muted, fontSize = 12.sp)
            }

            Spacer(Modifier.height(10.dp))

            // ---- protection rules ----
            OpalSectionHeader(
                title = "应用保护",
                action = "管理应用",
                onAction = onAddApps
            )
            Spacer(Modifier.height(4.dp))

            OpalRuleCard(onClick = onOpenFriction) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        frictionHeadline(state.apps.firstOrNull()?.friction ?: state.settings.defaultFriction),
                        color = OpalColors.Text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Text("›", color = OpalColors.Muted, fontSize = 18.sp)
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (state.schedules.isEmpty()) "尚未设置保护时段" else "${state.schedules.size} 条保护时段",
                        color = OpalColors.Muted,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "每次打开前",
                        color = OpalColors.Quiet,
                        fontSize = 11.sp,
                        letterSpacing = 0.07.sp
                    )
                }
                Spacer(Modifier.height(15.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    managed.take(4).forEachIndexed { index, app ->
                        AppIcon(app.packageName, app.label, 29.dp, index)
                        Spacer(Modifier.width(5.dp))
                    }
                    if (managed.isEmpty()) {
                        Text("先添加你想保护的应用", color = OpalColors.Muted, fontSize = 12.sp)
                    } else {
                        Spacer(Modifier.width(6.dp))
                        Text("${managed.size} 个应用", color = OpalColors.Muted, fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // ---- today ----
            OpalSectionHeader(
                title = "今天的暂停",
                action = "查看统计",
                onAction = onOpenStats
            )
            Spacer(Modifier.height(2.dp))

            if (pausedToday.isEmpty()) {
                OpalCard {
                    Text(
                        "今天还没有被拦截",
                        color = OpalColors.Text,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "拦截生效后，这里会出现每一次暂停。",
                        color = OpalColors.Muted,
                        fontSize = 12.sp
                    )
                }
            } else {
                val visible = if (showAll) pausedToday else pausedToday.take(3)
                OpalCard(contentPadding = 0.dp) {
                    visible.forEachIndexed { index, item ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(item.pkg, item.label, 29.dp, index)
                            Spacer(Modifier.width(11.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.label,
                                    color = OpalColors.Text,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "已暂停 ${item.pauses} 次",
                                    color = OpalColors.Muted,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                if (item.minutes > 0) "${item.minutes} 分钟" else "—",
                                color = OpalColors.Quiet,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (index != visible.lastIndex) {
                            OpalDivider(Modifier.padding(horizontal = 16.dp))
                        }
                    }
                    if (pausedToday.size > 3) {
                        OpalDivider(Modifier.padding(horizontal = 16.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clickableNoRipple(true) { showAll = !showAll }
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (showAll) "收起" else "展开全部 ${pausedToday.size} 个应用",
                                color = OpalColors.Accent,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun FixBanner(title: String, detail: String, onFix: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OpalColors.Coral.copy(alpha = 0.08f))
            .clickableNoRipple(true, onFix)
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Column {
            Text(title, color = OpalColors.Coral, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            Text(detail, color = OpalColors.Coral.copy(alpha = 0.8f), fontSize = 12.sp)
        }
    }
}

private fun frictionHeadline(mode: FrictionMode): String = when (mode) {
    FrictionMode.WAIT_10S -> "打开前等待 10 秒"
    FrictionMode.BREATHING -> "打开前先呼吸"
    FrictionMode.WRITE_REASON -> "打开前写下理由"
}

internal fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0m"
    val minutes = ms / 60_000
    val hours = minutes / 60
    return if (hours > 0) "${hours}h ${minutes % 60}m" else "${minutes}m"
}

internal fun score(screenMs: Long, impulses: Int): Int {
    val base = 60 + (screenMs / 60_000).toInt().coerceAtMost(30) + impulses.coerceAtMost(10)
    return base.coerceIn(0, 100)
}

private data class PausedApp(
    val pkg: String,
    val label: String,
    val pauses: Int,
    val minutes: Long
)
