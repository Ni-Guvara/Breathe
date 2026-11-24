package app.opal.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * The one hero of the product: a 4dp glass ring with a dashed tick halo and a
 * blue gradient arc. Source: `.opal .ring` in opal-refined.css.
 */
@Composable
fun OpalRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = OpalDimens.RingSize,
    strokeWidth: Dp = OpalDimens.RingStroke,
    trackColor: Color = OpalColors.Track,
    tickColor: Color = OpalColors.Tick,
    ticks: Int = 72,
    showTicks: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val sweep = Brush.sweepGradient(
        colors = listOf(OpalColors.Ice, OpalColors.Accent, OpalColors.Ice)
    )
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = strokeWidth.toPx()
            val radius = (this.size.minDimension - stroke) / 2f - 7.dp.toPx()
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val p = progress.coerceIn(0f, 1f)
            val topLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2, radius * 2)

            if (showTicks) {
                // dashed halo: 72 short ticks, same idea as stroke-dasharray .7 6.28
                val outer = radius + 8.dp.toPx()
                val inner = radius + 6.6.dp.toPx()
                for (i in 0 until ticks) {
                    val angle = (360f / ticks) * i
                    rotate(angle, pivot = center) {
                        drawLine(
                            color = tickColor,
                            start = Offset(center.x, center.y - outer),
                            end = Offset(center.x, center.y - inner),
                            strokeWidth = 1.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            drawCircle(
                color = trackColor,
                radius = radius,
                center = center,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )

            if (p > 0f) {
                // thick rings need a capped glow, otherwise the passes turn into blobs
                val wideGlow = minOf(stroke * 4.5f, 26.dp.toPx())
                val midGlow = minOf(stroke * 2.2f, 17.dp.toPx())
                rotate(-90f, pivot = center) {
                    // glow passes
                    drawArc(
                        brush = sweep,
                        startAngle = 0f,
                        sweepAngle = 360f * p,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        alpha = 0.10f,
                        style = Stroke(width = wideGlow, cap = StrokeCap.Round)
                    )
                    drawArc(
                        brush = sweep,
                        startAngle = 0f,
                        sweepAngle = 360f * p,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        alpha = 0.20f,
                        style = Stroke(width = midGlow, cap = StrokeCap.Round)
                    )
                    drawArc(
                        brush = sweep,
                        startAngle = 0f,
                        sweepAngle = 360f * p,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
                val rad = Math.toRadians((-90f + 360f * p).toDouble())
                val dot = Offset(
                    center.x + (radius * cos(rad)).toFloat(),
                    center.y + (radius * sin(rad)).toFloat()
                )
                drawCircle(color = OpalColors.Ice, radius = stroke * 0.55f, center = dot)
            }
        }
        content()
    }
}

/**
 * Breathing clock for the pause screen: hairline circle + thin progress stroke,
 * one monotonic timeline shared with the breath field.
 */
@Composable
fun OpalBreathClock(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = OpalDimens.BreathSize,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = this.size.minDimension / 2f - 1.dp.toPx()
            drawCircle(
                color = Color(0x10B9CCFF),
                radius = radius,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
            rotate(-90f, pivot = center) {
                drawArc(
                    color = OpalColors.Ice,
                    startAngle = 0f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2, radius * 2),
                    alpha = 0.6f,
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
        content()
    }
}
