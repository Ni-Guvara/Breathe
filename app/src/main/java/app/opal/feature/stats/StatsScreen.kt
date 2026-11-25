package app.opal.feature.stats

import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.AppIcon
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalMicro
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSectionHeader
import app.opal.core.design.clickableNoRipple
import app.opal.core.design.opalEnter
import app.opal.core.model.AnalyticsSnapshot
import app.opal.feature.home.formatDuration
import kotlin.math.roundToInt

private val periods = listOf(7 to "周", 30 to "月", 365 to "年")

@Composable
fun StatsScreen(onShare: () -> Unit = {}) {
    val state by AppGraph.repository.state.collectAsState()
    var days by remember { mutableIntStateOf(7) }
    val snapshot = remember(days, state.attempts.size) {
        AppGraph.repository.analytics(days)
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
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("统计", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
                Spacer(Modifier.weight(1f))
                Row {
                    periods.forEach { (value, label) ->
                        PeriodChip(
                            label = label,
                            selected = days == value,
                            onClick = { days = value }
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            OpalMicro(periodLabel(days) + "节省时间", color = OpalColors.Muted)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatDuration(snapshot.totals.savedMs),
                    color = OpalColors.Text,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.055).sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "估算：放弃的暂停 × 平均停留",
                    color = OpalColors.Quiet,
                    fontSize = 11.sp
                )
            }

            Spacer(Modifier.height(16.dp))
            OpalCard {
                Row(Modifier.fillMaxWidth()) {
                    MetricCell("屏幕时间", formatDuration(snapshot.totals.screenMs), Modifier.weight(1f))
                    MetricCell("拦截次数", "${snapshot.totals.pauses}", Modifier.weight(1f))
                    MetricCell("打开次数", "${snapshot.totals.opens}", Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                OpalDivider()
                Spacer(Modifier.height(12.dp))
                Text(
                    "平均每天 ${formatDuration(snapshot.totals.screenMs / days.coerceAtLeast(1))}，" +
                        "其中 ${(snapshot.impulseRate * 100).roundToInt()}% 是无目的点开。",
                    color = OpalColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp
                )
            }

            Spacer(Modifier.height(16.dp))
            OpalSectionHeader(title = "趋势", trailing = periodLabel(days))
            Spacer(Modifier.height(4.dp))
            OpalCard {
                TrendBars(snapshot = snapshot, days = days)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    trendLabels(days).forEach {
                        Text(it, color = OpalColors.Quiet, fontSize = 10.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OpalSectionHeader(title = "行为指标")
            Spacer(Modifier.height(4.dp))
            OpalCard {
                Row(Modifier.fillMaxWidth()) {
                    MetricCell("冲动率", "${(snapshot.impulseRate * 100).roundToInt()}%", Modifier.weight(1f))
                    MetricCell("平均停留", formatDwell(snapshot.avgDwellMs), Modifier.weight(1f))
                    MetricCell("时段集中度", "${(snapshot.concentration * 100).roundToInt()}%", Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                OpalDivider()
                Spacer(Modifier.height(12.dp))
                Text(
                    describe(snapshot),
                    color = OpalColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp
                )
            }

            Spacer(Modifier.height(16.dp))
            OpalSectionHeader(
                title = "一天中的分布",
                trailing = if (peakLabel(snapshot) != null) "高峰 ${peakLabel(snapshot)}" else null
            )
            Spacer(Modifier.height(4.dp))
            OpalCard {
                HourHistogram(hours = snapshot.hours, peakHour = snapshot.hours.indices
                    .maxByOrNull { snapshot.hours[it] } ?: -1)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("0", "6", "12", "18", "23").forEach {
                        Text(it, color = OpalColors.Quiet, fontSize = 10.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OpalSectionHeader(
                title = "时间流向哪里",
                trailing = if (snapshot.apps.isEmpty()) null else "Top ${minOf(5, snapshot.apps.size)}"
            )
            Spacer(Modifier.height(4.dp))

            if (snapshot.apps.isEmpty()) {
                OpalCard {
                    Text("这段时间还没有记录", color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text("被保护的应用打开过之后，这里会出现数据。", color = OpalColors.Muted, fontSize = 12.sp)
                }
            } else {
                OpalCard(contentPadding = 0.dp) {
                    val top = snapshot.apps.take(5)
                    val max = top.maxOf { it.screenMs }.coerceAtLeast(1)
                    top.forEachIndexed { index, app ->
                        val label = AppGraph.catalog.labelOf(app.pkg) ?: app.pkg
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AppIcon(app.pkg, label, 29.dp, index)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(label, color = OpalColors.Text, fontSize = 13.sp)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "打开 ${app.opens} 次 · 拦截 ${app.pauses} 次 · 冲动率 ${(app.impulseRate * 100).roundToInt()}%",
                                    color = OpalColors.Muted,
                                    fontSize = 11.sp
                                )
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(OpalColors.Track)
                                ) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth((app.screenMs / max.toFloat()).coerceIn(0.04f, 1f))
                                            .height(3.dp)
                                            .background(OpalColors.Accent)
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                formatDuration(app.screenMs),
                                color = OpalColors.Text,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (index != top.lastIndex) OpalDivider(Modifier.padding(horizontal = 16.dp))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            OpalPrimaryButton(text = "分享我的${periodLabel(days)}报告", onClick = onShare)
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun PeriodChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) OpalColors.Accent.copy(alpha = 0.14f) else OpalColors.Panel)
            .clickableNoRipple(true, onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            label,
            color = if (selected) OpalColors.Accent else OpalColors.Muted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            value,
            color = OpalColors.Text,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace
        )
        Spacer(Modifier.height(5.dp))
        Text(label, color = OpalColors.Muted, fontSize = 11.sp)
    }
}

@Composable
private fun TrendBars(snapshot: AnalyticsSnapshot, days: Int) {
    val values: List<Long>
    if (days <= 30) {
        values = snapshot.daily.map { it.screenMs }
    } else {
        // 12 monthly buckets
        val monthly = LongArray(12)
        snapshot.daily.forEach { monthly[it.date.monthValue - 1] += it.screenMs }
        values = monthly.toList()
    }
    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
        val count = values.size.coerceAtLeast(1)
        val gap = if (count > 20) 2.dp.toPx() else 8.dp.toPx()
        val barWidth = ((size.width - gap * (count - 1)) / count).coerceAtLeast(1f)
        val maxValue = (values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        values.forEachIndexed { index, value ->
            val h = (value / maxValue * size.height).coerceAtLeast(if (value > 0) 4.dp.toPx() else 2.dp.toPx())
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(OpalColors.BarTop, OpalColors.BarBottom)),
                topLeft = Offset(index * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 3f, barWidth / 3f),
                alpha = if (value > 0) 1f else 0.25f
            )
        }
    }
}

@Composable
private fun HourHistogram(hours: List<Int>, peakHour: Int) {
    Canvas(Modifier.fillMaxWidth().height(84.dp)) {
        val count = 24
        val gap = 3.dp.toPx()
        val barWidth = (size.width - gap * (count - 1)) / count
        val maxValue = (hours.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
        hours.forEachIndexed { hour, value ->
            val h = (value / maxValue * size.height).coerceAtLeast(2.dp.toPx())
            val highlighted = hour == peakHour || (value > 0 && value >= maxValue * 0.7f)
            drawRoundRect(
                color = if (highlighted) OpalColors.Accent else OpalColors.BarBottom,
                topLeft = Offset(hour * (barWidth + gap), size.height - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2.4f, barWidth / 2.4f),
                alpha = if (highlighted) 1f else 0.32f
            )
        }
    }
}

private fun periodLabel(days: Int): String = when (days) {
    7 -> "本周"
    30 -> "本月"
    else -> "今年"
}

private fun trendLabels(days: Int): List<String> = when {
    days == 7 -> listOf("一", "二", "三", "四", "五", "六", "日")
    days == 30 -> listOf("1", "8", "15", "22", "29")
    else -> listOf("1月", "4月", "7月", "10月", "12月")
}

private fun peakLabel(snapshot: AnalyticsSnapshot): String? {
    if (snapshot.hours.sum() == 0) return null
    val top = snapshot.hours.indices.sortedByDescending { snapshot.hours[it] }.take(3).sorted()
    return top.joinToString("、") { "${it}点" }
}

private fun formatDwell(ms: Long): String {
    if (ms <= 0) return "—"
    val minutes = ms / 60_000.0
    return if (minutes < 1) "${(minutes * 60).roundToInt()}秒"
    else String.format(java.util.Locale.US, "%.1f分", minutes)
}

private fun describe(snapshot: AnalyticsSnapshot): String = buildString {
    when {
        snapshot.impulseRate >= 0.5f -> append("一半以上的打开在 5 秒内关掉——多数是无意识的点开。")
        snapshot.impulseRate >= 0.3f -> append("有一定比例的打开没有停留，说明习惯正在形成。")
        else -> append("打开后大多会停留，说明是有目的的进入。")
    }
    val peak = peakLabel(snapshot)
    if (peak != null) {
        if (snapshot.concentration >= 0.5f) append("使用高度集中在 $peak。")
        else append("使用比较分散，没有明显的固定时段。")
    }
}
