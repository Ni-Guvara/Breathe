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
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import app.opal.core.design.OpalEaseOut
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
import app.opal.core.design.opalEnter
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalChip
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalMicro
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSectionHeader
import app.opal.core.model.BehaviorMetrics
import app.opal.feature.home.formatDuration
import kotlin.math.roundToInt

@Composable
fun StatsScreen(onShare: () -> Unit = {}) {
    val state by AppGraph.repository.state.collectAsState()
    val stats = remember(state.attempts.size) { AppGraph.repository.dailyStats(7) }
    val zone = java.time.ZoneId.systemDefault()
    val today = java.time.LocalDate.now(zone)
    val days = (6 downTo 0).map { today.minusDays(it.toLong()) }

    // per-day totals so the chart keeps its 7 columns even on quiet days
    val daily = days.map { date -> stats.filter { it.date == date }.sumOf { it.minutes } }
    val weekTotal = daily.sum()
    val average = weekTotal / 7
    val peak = daily.maxOrNull() ?: 0L

    val impulseRate = BehaviorMetrics.impulseRate(stats)
    val avgDwell = BehaviorMetrics.avgDwellMs(stats)
    val concentration = BehaviorMetrics.concentration(stats)
    val hours = BehaviorMetrics.sumHours(stats)
    val peakWindow = BehaviorMetrics.peakWindow(stats)
    val peakHour = BehaviorMetrics.peakHour(stats)
    val hasData = stats.isNotEmpty()

    val grow = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        grow.animateTo(1f, tween(durationMillis = 620, easing = OpalEaseOut))
    }

    val offenders = stats
        .groupBy { it.pkg }
        .mapValues { (_, rows) -> rows.sumOf { it.minutes } }
        .entries
        .sortedByDescending { it.value }
        .take(3)
        .filter { it.value > 0 }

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
                OpalChip("近 7 天", accent = OpalColors.Muted)
            }

            Spacer(Modifier.height(20.dp))
            OpalMicro("每日平均屏幕时间", color = OpalColors.Muted)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatDuration(average),
                    color = OpalColors.Text,
                    fontSize = 40.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.055).sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.width(10.dp))
                OpalChip("本周共 ${formatDuration(weekTotal)}")
            }

            Spacer(Modifier.height(18.dp))
            OpalCard {
                if (weekTotal > 0) {
                    WeeklyBars(values = daily, peak = peak, progress = grow.value)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { i, label ->
                            Text(
                                label,
                                color = if (i == 6) OpalColors.Accent else OpalColors.Quiet,
                                fontSize = 11.sp
                            )
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth().padding(vertical = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("本周还没有有效的使用记录", color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(6.dp))
                        Text("在应用里停留超过 5 秒后返回桌面，才会被记为一次有效使用。", color = OpalColors.Muted, fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OpalSectionHeader(title = "行为指标")
            Spacer(Modifier.height(4.dp))
            OpalCard {
                Row(Modifier.fillMaxWidth()) {
                    MetricCell("冲动率", if (hasData) "${(impulseRate * 100).roundToInt()}%" else "—", Modifier.weight(1f))
                    MetricCell("平均停留", if (hasData) formatDwell(avgDwell) else "—", Modifier.weight(1f))
                    MetricCell("时段集中度", if (hasData) "${(concentration * 100).roundToInt()}%" else "—", Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                OpalDivider()
                Spacer(Modifier.height(12.dp))
                Text(
                    describe(impulseRate, concentration, peakWindow),
                    color = OpalColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 19.sp
                )
            }

            Spacer(Modifier.height(16.dp))
            OpalSectionHeader(title = "一天中的分布", trailing = if (peakHour >= 0) "高峰 $peakWindow" else null)
            Spacer(Modifier.height(4.dp))
            OpalCard {
                HourHistogram(hours = hours, peakHour = peakHour, progress = grow.value)
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("0", "6", "12", "18", "23").forEach {
                        Text(it, color = OpalColors.Quiet, fontSize = 10.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            OpalSectionHeader(title = "时间流向哪里", trailing = "Top 3")
            Spacer(Modifier.height(4.dp))

            if (offenders.isEmpty()) {
                OpalCard {
                    Text("这周还没有被拦截", color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text("去设置规则，下周这里会有数据。", color = OpalColors.Muted, fontSize = 12.sp)
                }
            } else {
                OpalCard {
                    val max = offenders.maxOf { it.value }.coerceAtLeast(1)
                    offenders.forEachIndexed { index, entry ->
                        val label = AppGraph.catalog.labelOf(entry.key) ?: entry.key
                        val rowStats = stats.filter { it.pkg == entry.key }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(entry.key, label, 29.dp, index)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(label, color = OpalColors.Text, fontSize = 13.sp)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "打开 ${rowStats.sumOf { it.opens }} 次 · 冲动率 ${(BehaviorMetrics.impulseRate(rowStats) * 100).roundToInt()}%",
                                    color = OpalColors.Muted,
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                formatDuration(entry.value),
                                color = OpalColors.Text,
                                fontSize = 13.sp,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Spacer(Modifier.height(9.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(OpalColors.Track)
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth((entry.value / max.toFloat()).coerceIn(0.04f, 1f))
                                    .height(3.dp)
                                    .background(OpalColors.Accent)
                            )
                        }
                        if (index != offenders.lastIndex) Spacer(Modifier.height(16.dp))
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            OpalPrimaryButton(text = "分享我的本周报告", onClick = onShare)
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = OpalColors.Text, fontSize = 22.sp, fontWeight = FontWeight.Medium, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(5.dp))
        Text(label, color = OpalColors.Muted, fontSize = 11.sp)
    }
}

@Composable
private fun WeeklyBars(values: List<Long>, peak: Long, progress: Float) {
    Canvas(Modifier.fillMaxWidth().height(168.dp)) {
        val barWidth = 23.dp.toPx()
        val gap = 13.dp.toPx()
        val totalWidth = barWidth * 7 + gap * 6
        val left0 = (size.width - totalWidth) / 2f
        val baseline = size.height - 4.dp.toPx()
        val maxValue = peak.coerceAtLeast(1L).toFloat()
        val usable = size.height - 12.dp.toPx()

        values.forEachIndexed { index, value ->
            val full = (value / maxValue * usable).coerceAtLeast(3.dp.toPx())
            // staggered grow, transform-origin at the bottom (opal-bar)
            val local = ((progress * 1.9f) - index * 0.12f).coerceIn(0f, 1f)
            val h = full * (0.15f + 0.85f * local)
            val isToday = index == values.lastIndex
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(OpalColors.BarTop, OpalColors.BarBottom)),
                topLeft = Offset(left0 + index * (barWidth + gap), baseline - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2.6f, barWidth / 2.6f),
                alpha = if (isToday) 1f else 0.35f
            )
        }
    }
}

@Composable
private fun HourHistogram(hours: List<Int>, peakHour: Int, progress: Float) {
    Canvas(Modifier.fillMaxWidth().height(84.dp)) {
        val count = 24
        val gap = 3.dp.toPx()
        val barWidth = (size.width - gap * (count - 1)) / count
        val baseline = size.height
        val maxValue = (hours.maxOrNull() ?: 0).coerceAtLeast(1).toFloat()
        hours.forEachIndexed { hour, value ->
            val full = (value / maxValue * size.height).coerceAtLeast(2.dp.toPx())
            val local = ((progress * 2.4f) - hour * 0.03f).coerceIn(0f, 1f)
            val h = full * (0.1f + 0.9f * local)
            val highlighted = hour == peakHour || (value > 0 && value >= maxValue * 0.7f)
            drawRoundRect(
                color = if (highlighted) OpalColors.Accent else OpalColors.BarBottom,
                topLeft = Offset(hour * (barWidth + gap), baseline - h),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2.4f, barWidth / 2.4f),
                alpha = if (highlighted) 1f else 0.32f
            )
        }
    }
}

private fun formatDwell(ms: Long): String {
    if (ms <= 0) return "—"
    val minutes = ms / 60_000.0
    return if (minutes < 1) "${(minutes * 60).roundToInt()}秒" else String.format(java.util.Locale.US, "%.1f分", minutes)
}

private fun describe(impulseRate: Float, concentration: Float, peakWindow: String): String = buildString {
    when {
        impulseRate >= 0.5f -> append("一半以上的打开在 5 秒内关掉——多数是无意识的点开。")
        impulseRate >= 0.3f -> append("有一定比例的打开没有停留，说明习惯正在形成。")
        else -> append("打开后大多会停留，说明是有目的的进入。")
    }
    if (concentration >= 0.5f) append("使用高度集中在 $peakWindow。")
    else append("使用比较分散，没有明显的固定时段。")
}
