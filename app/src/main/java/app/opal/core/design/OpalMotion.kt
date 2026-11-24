package app.opal.core.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background

/**
 * Motion lifted from `opal-refined.css`:
 *   @keyframes opal-enter { from { opacity:0; translateY:7px } to { … } }  .32s cubic-bezier(.2,.8,.2,1)
 *   @keyframes opal-bar   { from { scaleY(.15) } to { scaleY(1) } }        .6s
 *   @keyframes opal-breathe { 0,100% side .84 / .4  ·  40% side 1.12 / 1 } 10s infinite
 */
val OpalEaseOut: Easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)
val OpalEaseInOut: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)
val OpalLinear: Easing = LinearEasing

/** The `.opal .page` entrance: 320ms, 7dp rise, fade in. */
@Composable
fun Modifier.opalEnter(delayMs: Int = 0): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs.toLong())
        progress.animateTo(1f, tween(durationMillis = OpalMotion.EnterMs, easing = OpalEaseOut))
    }
    return this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 7.dp.toPx()
    }
}

/** `.card:before` — a 1px light leak along the top edge of every card. */
@Composable
fun CardTopHighlight(modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth(0.72f)
            .height(1.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(Color.Transparent, Color(0x26FFFFFF), Color.Transparent)
                )
            )
    )
}

/** Mutable alpha/scale helper for the breathing dot on live labels. */
@Composable
fun rememberBreathAlpha(): Float {
    val anim = remember { Animatable(0.4f) }
    LaunchedEffect(Unit) {
        while (true) {
            anim.animateTo(1f, tween(2000, easing = OpalEaseInOut))
            anim.animateTo(0.4f, tween(2000, easing = OpalEaseInOut))
        }
    }
    return anim.value
}
