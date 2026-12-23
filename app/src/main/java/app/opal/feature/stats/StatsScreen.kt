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
import app.opal.core.design.SunFace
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
                Text("统计", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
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
    val shape = RoundedCornerShape(30.dp)
    Row(
        Modifier.fillMaxWidth().selectableGroup().background(OpalColors.Panel, shape).padding(3.dp)
    ) {
        listOf(7, 30, 365).forEach { value ->
            val active = days == value
            Box(
                Modifier.weight(1f).heightIn(min = OpalDimens.TouchMin)
                    .clip(RoundedCornerShape(28.dp))
                    .background(if (active) OpalColors.Text else Color.Transparent)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(value) }),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "近 $value 天",
                    color = if (active) OpalColors.Base else OpalColors.Muted,
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}

@Composable
private fun EmptyReport(onCheckProtection: () -> Unit) {
    OpalCard {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(18.dp))
            SunFace(modifier = Modifier.size(116.dp))
            Spacer(Modifier.height(18.dp))
            Text("这段时间还没有记录", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = OpalColors.Text)
            Spacer(Modifier.height(8.dp))
            Text(
                "开启保护后，打开已选应用就能看到记录。",
                color = OpalColors.Muted,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            OpalPrimaryButton(text = "检查保护状态", onClick = onCheckProtection)
        }
    }
}

@Composable
private fun PauseSummary(report: AnalyticsSnapshot) {
    val totals = report.totals
    OpalRuleCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text("暂停次数", color = OpalColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    totals.pauses.toString(), color = OpalColors.Text, fontWeight = FontWeight.Black,
                    fontSize = if (totals.pauses >= 10_000) 36.sp else 48.sp
                )
            }
            SunFace(modifier = Modifier.size(78.dp))
        }
        Spacer(Modifier.height(14.dp))
        if (totals.pauses > 0) {
            Row(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp))) {
                if (totals.declined > 0) {
                    Spacer(Modifier.weight(totals.declined.toFloat()).height(10.dp).background(OpalColors.Sun))
                }
                if (totals.continued > 0) {
                    Spacer(Modifier.weight(totals.continued.toFloat()).height(10.dp).background(OpalColors.Text))
                }
                if (totals.unresolved > 0) {
                    Spacer(Modifier.weight(totals.unresolved.toFloat()).height(10.dp).background(OpalColors.Track))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(Modifier.fillMaxWidth()) {
            Outcome(Modifier.weight(1f), OpalColors.Sun, "主动放弃", totals.declined)
            Outcome(Modifier.weight(1f), OpalColors.Text, "继续进入", totals.continued)
        }
        if (totals.unresolved > 0) {
            Spacer(Modifier.height(8.dp))
            Outcome(Modifier, OpalColors.Track, "未选择或结果未知", totals.unresolved)
        }
    }
    OpalCard {
        SummaryLine("受保护应用使用时长", formatDuration(totals.screenMs))
        Spacer(Modifier.height(10.dp))
        SummaryLine("平均每次", report.averageDuration)
        Spacer(Modifier.height(14.dp))
        OpalDivider()
        Spacer(Modifier.height(14.dp))
        SummaryLine("预计节省", formatDuration(totals.savedMs))
        Spacer(Modifier.height(6.dp))
        Text(
            "按应用汇总「主动放弃次数 × 这段时间的平均使用时长」。无记录或平均不足 30 秒，按 30 秒计。",
            color = OpalColors.Muted,
            fontSize = 12.sp, lineHeight = 18.sp
        )
    }
}

@Composable
private fun Outcome(modifier: Modifier, color: Color, label: String, count: Int) {
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.size(9.dp).background(color, RoundedCornerShape(50)))
        Spacer(Modifier.size(6.dp))
        Text("$label $count", color = OpalColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, modifier = Modifier.weight(1f), color = OpalColors.Muted, fontSize = 14.sp)
        Text(value, color = OpalColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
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
        Text("使用排行", style = MaterialTheme.typography.titleMedium, color = OpalColors.Text)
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
            title = { Text("分享预览") },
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
