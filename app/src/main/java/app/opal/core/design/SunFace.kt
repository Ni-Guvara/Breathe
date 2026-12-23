package app.opal.core.design

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.model.ManagedApp

@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    Text("breathe", modifier, color = OpalColors.Text, fontWeight = FontWeight.Black,
        fontStyle = FontStyle.Italic, fontSize = 29.sp, letterSpacing = (-1.6).sp)
}

/** The same silhouette scales from a tiny stamp to the paced breathing exercise. */
@Composable
fun SunFace(modifier: Modifier = Modifier.size(90.dp), breath: Float = 0f, wink: Boolean = false) {
    Canvas(modifier) {
        val b = breath.coerceIn(0f, 1f)
        val unit = size.minDimension / 218f
        withTransform({
            translate(center.x, center.y)
            scale(unit, unit, Offset.Zero)
            rotate(-12f + 15f * b, Offset.Zero)
        }) {
            val reach = 61f + 9f * b
            repeat(12) { i ->
                rotate(30f * i, Offset.Zero) {
                    drawOval(OpalColors.Sun, Offset(-24f, -reach - 37f), Size(48f, 74f))
                }
            }
            drawCircle(OpalColors.Sun, 72f + 5f * b, Offset.Zero)
            val pen = Stroke(width = 7f, cap = StrokeCap.Round)
            for (x in listOf(-21f, 21f)) {
                if (b > .68f || (wink && x > 0)) {
                    drawPath(Path().apply {
                        moveTo(x - 10f, -12f)
                        quadraticBezierTo(x, if (wink) -23f else -1f, x + 10f, -12f)
                    }, OpalColors.Text, style = pen)
                } else {
                    val h = 15f - 12f * b
                    drawOval(OpalColors.Text, Offset(x - 6.5f, -11f - h), Size(13f, h * 2f))
                }
            }
            drawPath(Path().apply {
                moveTo(-27f, 19f)
                quadraticBezierTo(0f, 51f + b * 5f, 27f, 19f)
            }, OpalColors.Text, style = pen)
        }
    }
}

private fun DrawScope.spark(x: Float, y: Float, r: Float) {
    drawPath(Path().apply {
        moveTo(x, y - r)
        quadraticBezierTo(x + r * .1f, y - .1f * r, x + r * .8f, y)
        quadraticBezierTo(x + r * .1f, y + .1f * r, x, y + r)
        quadraticBezierTo(x - r * .1f, y + .1f * r, x - r * .8f, y)
        quadraticBezierTo(x - r * .1f, y - .1f * r, x, y - r)
        close()
    }, OpalColors.Gold)
}

@Composable
fun SunHero(modifier: Modifier, breath: Float? = null, wink: Boolean = false) {
    val motion = if (breath == null) {
        val idle by rememberInfiniteTransition(label = "Sun").animateFloat(
            initialValue = 0f, targetValue = .32f,
            animationSpec = infiniteRepeatable(tween(2300), RepeatMode.Reverse), label = "Petals"
        )
        idle
    } else breath
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val r = size.minDimension * (.085f + motion * .025f)
            val dx = minOf(size.width * .415f, size.height * .576f)
            spark(center.x - dx, size.height * .31f, r)
            spark(center.x + dx, size.height * .68f, r * .72f)
        }
        SunFace(Modifier.fillMaxSize(if (breath == null) 1f else .77f + .23f * motion), motion, wink)
    }
}

/** One-way curve. A fixed tip preserves direction when system animations are off. */
@Composable
fun RouteRibbon(source: ManagedApp, modifier: Modifier = Modifier) {
    val targetPkg = source.prelude.target
    val name = remember(targetPkg) { AppGraph.catalog.labelOf(targetPkg) } ?: "应用不可用"
    val phase by rememberInfiniteTransition(label = "Flow").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1850, easing = LinearEasing)), label = "Route"
    )
    val measure = remember { PathMeasure() }
    Row(modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "从${source.label}换到$name"
    }.padding(vertical = 9.dp)) {
        RouteEnd(source.packageName, source.label, Modifier.weight(1f))
        Canvas(Modifier.weight(1.45f).height(44.dp)) {
            val w = size.width - 6.dp.toPx()
            val h = size.height
            val path = Path().apply {
                moveTo(0f, h * .55f)
                cubicTo(w * .37f, -h * .72f, w * .62f, h * 1.72f, w, h * .42f)
            }
            val line = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawPath(path, OpalColors.Accent, style = line)
            measure.setPath(path, false)
            val tip = measure.getPosition(measure.length)
            val back = measure.getPosition((measure.length - 3.dp.toPx()).coerceAtLeast(0f)) - tip
            val unit = back / back.getDistance().coerceAtLeast(.1f)
            val normal = Offset(-unit.y, unit.x)
            val end = tip + unit * 11.dp.toPx()
            val left = end + normal * 7.dp.toPx()
            val right = end - normal * 7.dp.toPx()
            drawPath(Path().apply {
                moveTo(left.x, left.y)
                lineTo(tip.x, tip.y)
                lineTo(right.x, right.y)
            }, OpalColors.Accent, style = line)
            val dot = measure.getPosition(phase * measure.length * .87f)
            drawCircle(OpalColors.Panel, 6.5.dp.toPx(), dot)
            drawCircle(OpalColors.Sun, 5.dp.toPx(), dot)
        }
        RouteEnd(targetPkg, name, Modifier.weight(1f))
    }
}

@Composable
private fun RouteEnd(pkg: String, name: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AppIcon(pkg, name, 44.dp)
        Spacer(Modifier.height(6.dp))
        Text(name, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            color = OpalColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
