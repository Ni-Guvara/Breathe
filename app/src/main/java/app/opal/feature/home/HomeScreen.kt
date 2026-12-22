package app.opal.feature.home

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.AppIcon
import app.opal.core.design.OpalActivityRow
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalLiveLabel
import app.opal.core.design.OpalMicro
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalRing
import app.opal.core.design.OpalRuleCard
import app.opal.core.design.OpalSectionHeader
import app.opal.core.design.OpalStatLine
import app.opal.core.design.clickableNoRipple
import app.opal.core.design.opalEnter
import app.opal.core.design.rememberUsageDate
import app.opal.core.model.AnalyticsTotals
import app.opal.core.model.FrictionMode
import app.opal.core.model.ProtectionStatus
import app.opal.core.model.aggregateUsage
import app.opal.feature.permissions.rememberProtectionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onAddApps: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenFriction: () -> Unit
) {
    val state by AppGraph.repository.state.collectAsState()
    val managed = state.apps.filter { it.enabled }
    val status = rememberProtectionStatus(managed.size)
    val active = status == ProtectionStatus.ACTIVE
    val (today, zone) = rememberUsageDate()
    val attempts = state.attempts
    val summary by produceState<HomeSummary?>(null, attempts, today, zone) {
        value = withContext(Dispatchers.Default) {
            val daily = aggregateUsage(attempts, 1, zone, today)
            val paused = daily.apps.filter { it.pauses > 0 }.sortedByDescending { it.pauses }.map {
                PausedApp(it.pkg, AppGraph.catalog.labelOf(it.pkg) ?: it.pkg, it.pauses, it.screenMs)
            }
            HomeSummary(
                daily.totals,
                aggregateUsage(attempts, 7, zone, today).totals.savedMs,
                aggregateUsage(attempts, 30, zone, today).totals.savedMs,
                paused
            )
        }
    }

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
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
                if (active) OpalLiveLabel("保护已开启")
            }
            Spacer(Modifier.height(18.dp))

            when (status) {
                ProtectionStatus.NEED_PERMISSION -> SetupCard(
                    title = if (managed.isEmpty()) "保护还未开启" else "已选 ${managed.size} 个应用，保护还未开启",
                    detail = "开启无障碍服务后，breathe 才能在你打开所选应用时显示暂停页。",
                    action = "开启无障碍服务",
                    onClick = onOpenPermissions
                )
                ProtectionStatus.DISCONNECTED -> SetupCard(
                    title = "无障碍服务未连接",
                    detail = "已获得授权，但暂时无法显示暂停页。若服务一直未连接，请检查系统设置。",
                    action = "检查无障碍服务",
                    onClick = onOpenPermissions
                )
                ProtectionStatus.NO_APPS -> OpalLiveLabel("无障碍服务已连接")
                ProtectionStatus.ACTIVE -> summary?.let { SavingsOverview(it) }
            }

            Spacer(Modifier.height(16.dp))
            if (managed.isEmpty()) {
                OpalRuleCard(onClick = onAddApps) {
                    Text("选择想少打开的应用", color = OpalColors.Text, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "先选一个你常常不自觉点开的应用。之后可以随时添加或移除。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpalColors.Muted
                    )
                    Spacer(Modifier.height(18.dp))
                    Text("添加应用  ›", color = OpalColors.Ice, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            } else {
                OpalSectionHeader(title = "暂停方式", action = "管理应用", onAction = onAddApps)
                Spacer(Modifier.height(4.dp))
                OpalRuleCard(onClick = onOpenFriction) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            frictionHeadline(managed.first().friction),
                            color = OpalColors.Text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Text("更改 ›", color = OpalColors.Ice, fontSize = 13.sp)
                    }
                    val scheduleCount = state.schedules.count { it.enabled }
                    if (scheduleCount > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text("$scheduleCount 条保护时段", color = OpalColors.Muted, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(15.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        managed.take(4).forEachIndexed { index, app ->
                            AppIcon(app.packageName, app.label, 29.dp, index)
                            Spacer(Modifier.width(5.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (managed.size == 1) managed.first().label else "共 ${managed.size} 个应用",
                            color = OpalColors.Muted,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            val paused = summary?.paused.orEmpty()
            if ((active && summary != null) || paused.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                OpalSectionHeader(title = "今天的暂停", action = "查看统计", onAction = onOpenStats)
                Spacer(Modifier.height(2.dp))
                PausedApps(paused)
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SetupCard(title: String, detail: String, action: String, onClick: () -> Unit) {
    OpalCard {
        Text(
            title,
            color = OpalColors.Text,
            fontSize = 19.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(8.dp))
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = OpalColors.Muted)
        Spacer(Modifier.height(18.dp))
        OpalPrimaryButton(text = action, onClick = onClick)
    }
}

@Composable
private fun SavingsOverview(summary: HomeSummary) {
    val daily = summary.daily
    val duration = formatDuration(daily.savedMs)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        OpalRing(progress = (daily.savedMs / 7_200_000f).coerceIn(0f, 1f), size = 211.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                OpalMicro("今日预计节省", color = OpalColors.Muted)
                Spacer(Modifier.height(8.dp))
                Text(
                    duration,
                    color = OpalColors.Text,
                    fontSize = if (duration.length <= 4) 36.sp else 23.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(8.dp))
                OpalMicro("满环为 2 小时", color = OpalColors.Quiet)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("根据主动放弃打开的次数估算", color = OpalColors.Muted, fontSize = 12.sp)
    }
    Spacer(Modifier.height(8.dp))
    OpalDivider()
    OpalStatLine(
        first = "今日暂停" to "${daily.pauses}次",
        second = "今日打开" to "${daily.opens}次",
        third = "受管应用时长" to formatDuration(daily.screenMs)
    )
    OpalDivider()
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth()) {
        Text(
            "近 7 天预计节省 ${formatDuration(summary.weekSavedMs)}",
            modifier = Modifier.weight(1f),
            color = OpalColors.Muted,
            fontSize = 12.sp
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "近 30 天预计节省 ${formatDuration(summary.monthSavedMs)}",
            modifier = Modifier.weight(1f),
            color = OpalColors.Muted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun PausedApps(paused: List<PausedApp>) {
    var showAll by remember { mutableStateOf(false) }
    if (paused.isEmpty()) {
        OpalCard {
            Text("今天还没有暂停记录", color = OpalColors.Text, fontSize = 14.sp)
            Spacer(Modifier.height(4.dp))
            Text("打开一个已选应用，试试暂停页。", color = OpalColors.Muted, fontSize = 12.sp)
        }
        return
    }

    val visible = if (showAll) paused else paused.take(3)
    OpalCard(contentPadding = 0.dp) {
        visible.forEachIndexed { index, item ->
            OpalActivityRow(
                packageName = item.pkg,
                label = item.label,
                subtitle = "已暂停 ${item.pauses} 次",
                trailing = if (item.screenMs > 0) formatDuration(item.screenMs) else "—",
                tintIndex = index,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            if (index != visible.lastIndex) {
                OpalDivider(Modifier.padding(horizontal = 16.dp))
            }
        }
        if (paused.size > 3) {
            OpalDivider(Modifier.padding(horizontal = 16.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clickableNoRipple(true) { showAll = !showAll }
                    .height(OpalDimens.TouchMin),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (showAll) "收起" else "展开全部 ${paused.size} 个应用",
                    color = OpalColors.Accent,
                    fontSize = 13.sp
                )
            }
        }
    }
}

private data class HomeSummary(
    val daily: AnalyticsTotals,
    val weekSavedMs: Long,
    val monthSavedMs: Long,
    val paused: List<PausedApp>
)

private fun frictionHeadline(mode: FrictionMode): String = when (mode) {
    FrictionMode.WAIT_10S -> "打开前等待 10 秒"
    FrictionMode.BREATHING -> "打开前先呼吸"
    FrictionMode.WRITE_REASON -> "打开前写下理由"
}

internal fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0秒"
    if (ms < 1_000) return "<1秒"
    if (ms < 60_000) return "${ms / 1000}秒"
    val minutes = ms / 60_000
    val hours = minutes / 60
    return if (hours > 0) "${hours}小时${minutes % 60}分" else "${minutes}分钟"
}

private data class PausedApp(
    val pkg: String,
    val label: String,
    val pauses: Int,
    val screenMs: Long
)
