package app.opal.core.design

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.model.ManagedApp
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    Text("breathe", modifier, color = OpalColors.Lime, fontWeight = FontWeight.Black,
        fontStyle = FontStyle.Italic, fontSize = 27.sp, letterSpacing = (-1.6).sp)
}

@Composable
fun NightTitle(text: String, modifier: Modifier = Modifier, fontSize: TextUnit = 36.sp) {
    Text(text, modifier.semantics { heading() }.padding(end = 6.dp),
        color = OpalColors.Text, style = MaterialTheme.typography.headlineMedium,
        fontSize = fontSize, lineHeight = fontSize * 1.22f)
}

// Keep compact marks open at launcher and list-row sizes instead of simply shrinking 32 lines.
private val coils = List(32) { Color.hsl(270f + it * 2.4f, .98f, .67f) }
private val markCoils = List(10) { coils[it * coils.lastIndex / 9] }
private val hairline = Stroke(width = 3.5f)
private val smallLine = Stroke(width = 10f)

private fun DrawScope.drawWave(
    compact: Boolean,
    phase: Float = 0f,
    breath: Float? = null,
    arrow: Boolean = false
) {
    val colors = if (compact) markCoils else coils
    val unit = minOf(size.width / 304f, size.height / 224f)
    val expansion = if (breath == null) 1f else .70f + .30f * breath
    val turn = if (breath == null) 3f * sin(phase) else 12f * (breath - .5f)
    val spread = if (breath == null) 1f else .68f + .32f * breath
    withTransform({
        translate(center.x, center.y)
        scale(unit * expansion, unit * expansion, Offset.Zero)
        rotate(-26f + turn, Offset.Zero)
    }) {
        colors.forEachIndexed { i, color ->
            val t = i.toFloat() / colors.lastIndex
            val ripple = if (compact || breath != null) 0f else sin(phase - t * 5.5f)
            val x = (124f * t - 2f - 62f) * spread
            val y = 3.3f * ripple
            rotate(t * 124f + 4.5f * ripple, Offset(x, y)) {
                drawOval(color, Offset(x - 64f, y - 87f), Size(128f, 174f),
                    style = if (compact) smallLine else hairline)
            }
        }
    }
    if (arrow) {
        withTransform({
            translate(center.x, center.y)
            scale(unit, unit, Offset.Zero)
        }) {
            val tip = Offset(29f, 0f)
            drawLine(OpalColors.Lime, Offset(-38f, 0f), tip, 9f)
            drawLine(OpalColors.Lime, Offset(8f, -18f), tip, 9f, StrokeCap.Square)
            drawLine(OpalColors.Lime, tip, Offset(8f, 18f), 9f, StrokeCap.Square)
        }
    }
}

@Composable
fun WaveMark(modifier: Modifier = Modifier.size(88.dp)) {
    Canvas(modifier) { drawWave(compact = true) }
}

/** Read idle movement only during drawing. Timed breathing uses the pause's own clock. */
@Composable
fun WaveHero(modifier: Modifier, breath: Float? = null, arrow: Boolean = false) {
    val animate = ValueAnimator.areAnimatorsEnabled()
    val phase = if (animate && breath == null) {
        rememberInfiniteTransition(label = "Wave").animateFloat(
            initialValue = 0f, targetValue = (PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(tween(8500, easing = LinearEasing)), label = "Phase")
    } else null
    Canvas(modifier) {
        drawWave(compact = false, phase = phase?.value ?: 0f,
            breath = if (animate) breath?.coerceIn(0f, 1f) else null, arrow = arrow)
    }
}

private val routeIcon = 49.dp
private val routeLabelGap = 7.dp
private val routeInset = 9.dp
internal val RouteIconBlockHeight = routeIcon + routeLabelGap + routeInset * 2

/** A fixed arrow remains legible with motion disabled. The bright segment travels toward it. */
@Composable
fun RouteRibbon(
    source: ManagedApp, modifier: Modifier = Modifier, compact: Boolean = false,
    targetLabel: String? = null
) {
    val targetPkg = source.prelude.target
    val name = targetLabel ?: remember(targetPkg) { AppGraph.catalog.labelOf(targetPkg) } ?: "应用不可用"
    val phase = if (ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Flow").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2100, easing = LinearEasing)), label = "Route")
    } else null
    Row(modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "从${source.label}换到$name"
    }.padding(vertical = routeInset)) {
        RouteEnd(source.packageName, source.label, Modifier.weight(1f))
        Spacer(Modifier.weight(if (compact) 1f else 1.9f).height(routeIcon).drawWithCache {
            val w = (size.width - 6.dp.toPx()).coerceAtLeast(1f)
            val h = size.height
            val path = Path().apply {
                moveTo(1f, h * .58f)
                cubicTo(w * .37f, -h * .68f, w * .62f, h * 1.73f, w, h * .34f)
            }
            val line = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val measure = PathMeasure().apply { setPath(path, false) }
            val tip = measure.getPosition(measure.length)
            val back = measure.getPosition((measure.length - 3.dp.toPx()).coerceAtLeast(0f)) - tip
            val unit = back / back.getDistance().coerceAtLeast(.1f)
            val normal = Offset(-unit.y, unit.x)
            val end = tip + unit * 12.dp.toPx()
            val left = end + normal * 7.dp.toPx()
            val right = end - normal * 7.dp.toPx()
            val arrow = Path().apply {
                moveTo(left.x, left.y)
                lineTo(tip.x, tip.y)
                lineTo(right.x, right.y)
            }
            val segment = Path()
            onDrawBehind {
                drawPath(path, OpalColors.Lime.copy(alpha = if (phase == null) .78f else .45f), style = line)
                drawPath(arrow, OpalColors.Lime, style = line)
                if (phase != null) {
                    val head = phase.value * 1.21f
                    segment.reset()
                    measure.getSegment((head - .21f).coerceAtLeast(0f) * measure.length,
                        head.coerceAtMost(1f) * measure.length, segment)
                    drawPath(segment, OpalColors.Lime, style = line)
                }
            }
        })
        RouteEnd(targetPkg, name, Modifier.weight(1f))
    }
}

@Composable
private fun RouteEnd(pkg: String, name: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(pkg, name, routeIcon)
        Spacer(Modifier.height(routeLabelGap))
        Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            color = OpalColors.Lime, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
