package app.opal.feature.stats

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.OpalActivityRow
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalRuleCard
import app.opal.core.design.NightTitle
import app.opal.core.design.WaveHero
import app.opal.core.design.WaveMark
import app.opal.core.design.formatDuration
import app.opal.core.design.opalEnter
import app.opal.core.design.rememberUsageDate
import app.opal.core.model.AnalyticsSnapshot
import app.opal.core.model.AppSummary
import app.opal.core.model.aggregateUsage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun StatsScreen(onCheckProtection: () -> Unit) {
    val state by AppGraph.repository.state.collectAsState()
    val ready by AppGraph.repository.ready.collectAsState()
    val failed by AppGraph.repository.loadFailed.collectAsState()
    var days by rememberSaveable { mutableIntStateOf(7) }
    val (today, zone) = rememberUsageDate()
    val attempts = state.attempts
    val snapshot by key(days, today, zone, ready) {
        produceState<AnalyticsSnapshot?>(null, attempts) {
            if (ready) {
                value = withContext(Dispatchers.Default) { aggregateUsage(attempts, days, zone, today) }
            }
        }
    }

    OpalBackground {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = OpalDimens.PageH, vertical = OpalDimens.PageTop)
                .opalEnter(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NightTitle("统计")
                Text(
                    dateRange(today.minusDays(days - 1L), today),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.End,
                    color = OpalColors.Muted,
                    fontSize = 13.sp
                )
            }
            PeriodSelector(days) { days = it }
            val report = snapshot
            when {
                failed -> Text("暂时无法读取记录，请重新打开 breathe。", color = OpalColors.Coral)
                report == null -> Text("正在读取记录…", color = OpalColors.Muted, fontSize = 13.sp)
                !report.totals.hasRecords -> EmptyReport(onCheckProtection)
                else -> {
                    PauseSummary(report)
                    if (report.totals.screenMs > 0) {
                        UsageTrend(report.daily)
                        AppBreakdown(report.apps)
                    }
                    ShareReport(requireNotNull(report.totals.shareSummary()))
                }
            }
        }
    }
}

@Composable
private fun PeriodSelector(days: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        Modifier.fillMaxWidth().selectableGroup().background(OpalColors.Panel, shape).padding(4.dp)
    ) {
        listOf(7, 30, 365).forEach { value ->
            val active = days == value
            Box(
                Modifier.weight(1f).heightIn(min = OpalDimens.TouchMin)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (active) OpalColors.Lime else Color.Transparent)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(value) }),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "近 $value 天",
                    color = if (active) OpalColors.PrimaryInk else OpalColors.Muted,
                    modifier = Modifier.padding(horizontal = 4.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun EmptyReport(onCheckProtection: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(14.dp))
        WaveHero(Modifier.fillMaxWidth().height(168.dp))
        Spacer(Modifier.height(20.dp))
        NightTitle("这段时间还没有记录", fontSize = 24.sp)
        Spacer(Modifier.height(8.dp))
        Text("开启保护后，打开已选应用即可记录。", color = OpalColors.Muted,
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        OpalPrimaryButton(text = "检查保护状态", onClick = onCheckProtection)
    }
}

@Composable
private fun PauseSummary(report: AnalyticsSnapshot) {
    val totals = report.totals
    OpalRuleCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text("暂停次数", color = OpalColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    totals.pauses.toString(), color = OpalColors.Lime, fontWeight = FontWeight.Black,
                    fontStyle = FontStyle.Italic, letterSpacing = (-1.5).sp,
                    fontSize = if (totals.pauses >= 10_000) 40.sp else 58.sp
                )
            }
            WaveMark(Modifier.fillMaxWidth(.39f).height(80.dp))
        }
        Spacer(Modifier.height(14.dp))
        if (totals.pauses > 0) {
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(3.dp))) {
                if (totals.declined > 0) {
                    Spacer(Modifier.weight(totals.declined.toFloat()).height(10.dp).background(OpalColors.Lime))
                }
                if (totals.continued > 0) {
                    Spacer(Modifier.weight(totals.continued.toFloat()).height(10.dp).background(OpalColors.Pink))
                }
                if (totals.unresolved > 0) {
                    Spacer(Modifier.weight(totals.unresolved.toFloat()).height(10.dp).background(OpalColors.Muted))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth()) {
            Outcome(Modifier.weight(1f), OpalColors.Lime, "主动放弃", totals.declined)
            Outcome(Modifier.weight(1f), OpalColors.Pink, "继续进入", totals.continued)
        }
        if (totals.unresolved > 0) {
            Spacer(Modifier.height(8.dp))
            Outcome(Modifier, OpalColors.Muted, "未选择或结果未知", totals.unresolved)
        }
    }
    OpalCard {
        SummaryLine("受保护应用使用时长", formatDuration(totals.screenMs))
        Spacer(Modifier.height(10.dp))
        SummaryLine("平均每次", report.averageDuration)
        Spacer(Modifier.height(14.dp))
        OpalDivider()
        Spacer(Modifier.height(14.dp))
        SummaryLine("预计节省", formatDuration(totals.savedMs), OpalColors.Lime)
        Spacer(Modifier.height(6.dp))
        Text(
            "各应用按放弃次数 × 平均时长估算，每次至少计 30 秒。",
            color = OpalColors.Muted,
            fontSize = 12.sp, lineHeight = 18.sp
        )
    }
}

@Composable
private fun Outcome(modifier: Modifier, color: Color, label: String, count: Int) {
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(9.dp).background(color, RoundedCornerShape(2.dp)))
        Spacer(Modifier.size(6.dp))
        Text("$label $count", color = OpalColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SummaryLine(label: String, value: String, tone: Color = OpalColors.Text) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), color = OpalColors.Muted, fontSize = 14.sp)
        Text(value, color = tone, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun AppBreakdown(apps: List<AppSummary>) {
    val top = remember(apps) { apps.filter { it.screenMs > 0 }.take(5) }
    val labels by produceState<Map<String, String>>(emptyMap(), top) {
        value = withContext(Dispatchers.IO) {
            top.associate { it.pkg to (AppGraph.catalog.labelOf(it.pkg) ?: it.pkg) }
        }
    }
    OpalCard {
        NightTitle("使用排行", fontSize = 20.sp)
        top.forEachIndexed { index, app ->
            if (index > 0) OpalDivider()
            OpalActivityRow(
                packageName = app.pkg,
                label = labels[app.pkg] ?: "…",
                subtitle = "暂停 ${app.pauses} 次",
                trailing = formatDuration(app.screenMs),
                tintIndex = index
            )
        }
    }
}

@Composable
private fun ShareReport(summary: String) {
    val context = LocalContext.current
    var preview by remember { mutableStateOf<String?>(null) }
    OpalPrimaryButton(text = "预览分享报告", onClick = { preview = summary })
    preview?.let { text ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { NightTitle("分享预览", fontSize = 24.sp) },
            shape = RoundedCornerShape(OpalDimens.CardRadius),
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(text, lineHeight = 24.sp, color = OpalColors.Text)
                    Spacer(Modifier.height(16.dp))
                    Text("仅分享以上汇总，不含应用名和理由。", color = OpalColors.Muted, fontSize = 13.sp)
                }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    try {
                        context.startActivity(Intent.createChooser(send, "分享报告"))
                        preview = null
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "未找到可用的分享应用", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("选择分享应用") }
            },
            containerColor = OpalColors.Panel
        )
    }
}
