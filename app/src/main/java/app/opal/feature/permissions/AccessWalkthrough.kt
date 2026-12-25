package app.opal.feature.permissions

import android.animation.ValueAnimator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.core.design.*

/** A visual example inside Breathe, with the whole path readable even without motion. */
@Composable
internal fun AccessWalkthrough(guide: AccessGuide, service: String, direct: Boolean, running: Boolean) {
    val steps = if (direct) listOf(service, "打开主开关") else listOf(guide.list, service, "打开主开关")
    val phase = if (running && ValueAnimator.areAnimatorsEnabled()) {
        rememberInfiniteTransition(label = "Setup guide").animateFloat(
            initialValue = 0f, targetValue = steps.size.toFloat(),
            animationSpec = infiniteRepeatable(tween(steps.size * 2300, easing = LinearEasing)),
            label = "Step"
        )
    } else null
    val active by remember(phase, steps.size) {
        derivedStateOf { phase?.value?.toInt()?.coerceAtMost(steps.lastIndex) ?: steps.lastIndex }
    }
    val largeText = LocalDensity.current.fontScale > 1.15f
    val caption = if (direct) "服务详情" else guide.device
    OpalRuleCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$caption  /  开启示意", modifier = Modifier.weight(1f),
                color = OpalColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            WaveMark(Modifier.size(57.dp, 37.dp))
        }
        Spacer(Modifier.height(8.dp))
        steps.forEachIndexed { index, label ->
            val selected = active == index
            val ink by animateColorAsState(
                if (selected) OpalColors.Lime else OpalColors.Text,
                tween(220), label = "Guide text"
            )
            val fill by animateColorAsState(
                if (selected) OpalColors.Lime.copy(alpha = .09f) else Color.Transparent,
                tween(220), label = "Guide row"
            )
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .background(fill, RoundedCornerShape(13.dp))
                .clearAndSetSemantics { contentDescription = "第 ${index + 1} 步，$label" }
                .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("0${index + 1}", color = if (selected) ink else OpalColors.Quiet,
                    fontSize = 13.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(12.dp))
                Text(label, modifier = Modifier.weight(1f), color = ink, fontWeight = FontWeight.Bold,
                    fontSize = 17.sp, lineHeight = 23.sp)
                Spacer(Modifier.width(8.dp))
                val showIndicator = !largeText || index == steps.lastIndex
                if (showIndicator) Canvas(Modifier.size(45.dp, 30.dp)) {
                    val p = ((phase?.value ?: steps.size.toFloat()) - index).coerceIn(0f, 1f)
                    if (index == steps.lastIndex) {
                        val on = ((p - .24f) * 4f).coerceIn(0f, 1f)
                        val radius = 11.dp.toPx()
                        val dx = (size.width / 2 - radius) * (2 * on - 1)
                        val brush = Brush.horizontalGradient(listOf(OpalColors.Violet, OpalColors.Pink))
                        drawLine(brush, Offset(radius, center.y), Offset(size.width - radius, center.y),
                            radius * 2, cap = androidx.compose.ui.graphics.StrokeCap.Round, alpha = .5f + on * .5f)
                        drawCircle(OpalColors.Text, 8.dp.toPx(), Offset(center.x + dx, center.y))
                    } else if (selected) {
                        drawCircle(ink, 4.dp.toPx())
                        drawCircle(ink, (6 + p * 9).dp.toPx(), alpha = 1f - p, style = Stroke(2.dp.toPx()))
                    }
                }
            }
        }
    }
}
