package app.opal.feature.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.formatDuration
import app.opal.core.model.DayPoint
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
internal fun UsageTrend(daily: List<DayPoint>) {
    val points = remember(daily) { daily.trendPoints() }
    val max = points.maxOfOrNull { it.durationMs } ?: return
    if (max <= 0L) return
    val monthly = daily.size > 30
    fun axisLabel(date: LocalDate) =
        if (monthly) "${date.year} 年 ${date.monthValue} 月" else "${date.monthValue}/${date.dayOfMonth}"

    var index by remember(points.first().first, points.last().last) {
        mutableIntStateOf(points.indexOfLast { it.durationMs > 0 })
    }
    val point = points[index]
    val caption = "${dateRange(point.first, point.last)} · ${formatDuration(point.durationMs)}"
    OpalCard {
        Text("使用时长趋势", style = MaterialTheme.typography.titleMedium, color = OpalColors.Text)
        Spacer(Modifier.height(6.dp))
        Text(caption, color = OpalColors.Ice, fontSize = 13.sp)
        Spacer(Modifier.height(16.dp))
        Canvas(
            Modifier.fillMaxWidth().height(108.dp)
                .semantics {
                    contentDescription = if (monthly) "逐月查看使用时长" else "逐日查看使用时长"
                    stateDescription = caption
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        index.toFloat(), 0f..points.lastIndex.toFloat(), points.size - 2
                    )
                    setProgress { position ->
                        index = position.roundToInt().coerceIn(points.indices)
                        true
                    }
                }
                .pointerInput(points.size) {
                    detectTapGestures { tap ->
                        if (size.width > 0) index = (tap.x / size.width * points.size).toInt().coerceIn(points.indices)
                    }
                }
        ) {
            val slot = size.width / points.size
            val width = (slot * .68f).coerceAtMost(26.dp.toPx())
            drawLine(OpalColors.Track, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            points.forEachIndexed { i, item ->
                val x = slot * (i + .5f)
                if (item.durationMs == 0L) {
                    if (i == index) drawCircle(OpalColors.Accent, 2.dp.toPx(), Offset(x, size.height))
                } else {
                    val height = (size.height * item.durationMs / max).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(
                        color = if (i == index) OpalColors.Accent else OpalColors.BarBottom,
                        topLeft = Offset(x - width / 2, size.height - height),
                        size = Size(width, height),
                        cornerRadius = CornerRadius(width / 3f, width / 3f)
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(axisLabel(points.first().first), color = OpalColors.Muted, fontSize = 12.sp)
            Text(axisLabel(points.last().last), color = OpalColors.Muted, fontSize = 12.sp)
        }
    }
}
