package app.opal.feature.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.*
import app.opal.feature.intervention.PreviewActivity
import app.opal.core.model.AnalyticsTotals
import app.opal.core.model.FrictionMode
import app.opal.core.model.PreludeMode
import app.opal.core.model.ProtectionStatus
import app.opal.core.model.aggregateUsage
import app.opal.feature.permissions.rememberProtectionStatus
import app.opal.feature.quiet.rememberQuietActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onAddApps: () -> Unit,
    onQuietHours: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenFriction: () -> Unit
) {
    val state by AppGraph.repository.state.collectAsState()
    val managed = state.apps.filter { it.enabled }
    val status = rememberProtectionStatus(managed.size)
    val active = status == ProtectionStatus.ACTIVE
    val quiet = active && rememberQuietActive(state.quietPeriods)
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

    val context = LocalContext.current
    val empty = managed.isEmpty()
    val daily = summary?.daily
    val hasData = daily != null && (daily.pauses > 0 || daily.opens > 0 || daily.screenMs > 0)
    val disconnected = status == ProtectionStatus.DISCONNECTED
    val sample = managed.firstOrNull { it.prelude.mode != PreludeMode.NONE }
        ?: managed.firstOrNull()

    OpalBackground {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val height = maxHeight
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = height).padding(horizontal = OpalDimens.PageH).opalEnter(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Wordmark()
                    when {
                        empty -> OpalChip("概览")
                        quiet -> OpalChip("免打扰中", Modifier.clickableNoRipple(onClick = onQuietHours))
                        active -> OpalLiveLabel("保护中")
                        else -> OpalChip(if (disconnected) "服务未连接" else "保护未开启")
                    }
                }
                Spacer(Modifier.height(if (empty) 32.dp else 24.dp))
                val waveHeight = when {
                    empty -> (height * .42f).coerceIn(182.dp, 300.dp)
                    active && hasData -> (height * .29f).coerceIn(152.dp, 220.dp)
                    else -> (height * .32f).coerceIn(156.dp, 252.dp)
                }
                val headline = when {
                    empty -> "先呼吸，再决定。"
                    !active -> "就差一步了。"
                    daily != null && daily.pauses > 0 -> "今天停了 ${daily.pauses} 次"
                    else -> "慢一点，也很好。"
                }
                NightTitle(headline, Modifier.fillMaxWidth(), fontSize = 36.sp)
                if (!active || !hasData) {
                    Spacer(Modifier.height(10.dp))
                    Text(when {
                        empty -> "选个总忍不住点开的应用，试试暂停。"
                        disconnected -> "服务已断开，暂时无法暂停。"
                        !active -> "开启无障碍服务，保护已选的 ${managed.size} 个应用。"
                        quiet -> "时段内直接打开应用，结束后恢复保护。"
                        else -> "打开已选应用时，我会提醒你。"
                    }, Modifier.fillMaxWidth(), color = OpalColors.Muted, fontSize = 15.sp, lineHeight = 22.sp)
                }
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.height(14.dp))
                WaveHero(Modifier.fillMaxWidth().height(waveHeight))
                Spacer(Modifier.height(20.dp))
                Spacer(Modifier.weight(1f))
                if (!active) {
                    OpalPrimaryButton(
                        text = when {
                            empty -> "选择应用"
                            disconnected -> "检查无障碍服务"
                            else -> "开启无障碍服务"
                        },
                        onClick = if (empty) onAddApps else onOpenPermissions
                    )
                }
                if (active && hasData) summary?.let { SavingsOverview(it, onOpenStats) }
                if (!empty) {
                    Spacer(Modifier.height(14.dp))
                    OpalRuleCard {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy((-5).dp)) {
                                managed.take(3).forEachIndexed { index, app ->
                                    AppIcon(app.packageName, app.label, 36.dp, index)
                                }
                            }
                            OpalSmallButton("管理应用 · ${managed.size}", onAddApps)
                        }
                        Spacer(Modifier.height(10.dp))
                        OpalDivider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .clickableNoRipple(onClick = onOpenFriction).padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(frictionHeadline(managed.first().friction), color = OpalColors.Text,
                                fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            Text("更改  ›", color = OpalColors.Ice, fontSize = 14.sp)
                        }
                    }
                }
                OpalGhostButton("预览暂停页", onClick = { PreviewActivity.start(context, sample = sample) })
                summary?.paused?.takeIf { it.isNotEmpty() }?.let {
                    OpalSectionHeader("今日暂停", action = "统计", onAction = onOpenStats)
                    PausedApps(it)
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun SavingsOverview(summary: HomeSummary, onOpenStats: () -> Unit) {
    val daily = summary.daily
    OpalCard(onClick = onOpenStats, contentPadding = 14.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf(
                "主动放弃" to "${daily.declined} 次",
                "预计节省" to formatDuration(daily.savedMs),
                "使用时长" to formatDuration(daily.screenMs)
            ).forEach { (label, value) ->
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(label, color = OpalColors.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(5.dp))
                    Text(value, fontSize = 19.sp, fontWeight = FontWeight.Black, color = OpalColors.Lime)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        OpalDivider()
        Spacer(Modifier.height(10.dp))
        Text("预计节省   7 天 ${formatDuration(summary.weekSavedMs)}  ·  30 天 ${formatDuration(summary.monthSavedMs)}",
            modifier = Modifier.fillMaxWidth(), color = OpalColors.Muted, textAlign = TextAlign.Center,
            fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun PausedApps(paused: List<PausedApp>) {
    var showAll by remember { mutableStateOf(false) }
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

private data class PausedApp(
    val pkg: String,
    val label: String,
    val pauses: Int,
    val screenMs: Long
)
