package app.opal.feature.intervention

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.AppIcon
import app.opal.core.design.OpalBreathClock
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalEaseOut
import app.opal.core.design.OpalGhostButton
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalRing
import app.opal.core.model.BlockKind
import app.opal.core.model.FrictionMode
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * The pause flow. Friction is chosen per app in 拦截 → 干预方式:
 *
 *  呼吸引导 (default) — 6s inhale + 6s exhale, choices appear when the breath ends.
 *  等待 10 秒        — a 10s countdown, same gate.
 *  写下理由          — choices are visible immediately, “继续进入” unlocks after a reason.
 */
private const val BREATH_INHALE_MS = 6_000f
private const val BREATH_TOTAL_MS = 12_000f
private const val WAIT_TOTAL_MS = 10_000f
private const val MIN_REASON_LENGTH = 2

@Composable
fun InterventionScreen(
    packageName: String,
    kind: BlockKind,
    durationMs: Int,
    initialStage: Int = 0,
    onEnter: (reInterventionSeconds: Int) -> Unit,
    onLeave: () -> Unit
) {
    val label = remember(packageName) { AppGraph.catalog.labelOf(packageName) ?: packageName }
    val state by AppGraph.repository.state.collectAsState()
    val friction = state.apps.firstOrNull { it.packageName == packageName }?.friction
        ?: state.settings.defaultFriction
    val pausesToday = remember(packageName, state.attempts) { AppGraph.repository.pausesToday(packageName) }

    var stage by remember(packageName, initialStage) { mutableIntStateOf(initialStage) }
    var minutes by remember(packageName) { mutableFloatStateOf(3f) }
    var elapsed by remember(packageName) { mutableFloatStateOf(0f) }
    var gateDone by remember(packageName, friction) {
        mutableStateOf(friction == FrictionMode.WRITE_REASON)
    }
    var reason by remember(packageName) { mutableStateOf("") }

    val blockMessage = when (kind) {
        BlockKind.DAILY_BUDGET -> "今日次数已用完"
        BlockKind.RECURRING_BLOCK, BlockKind.PARTNER_SCHEDULE -> "当前处于拦截时段"
        BlockKind.INSTANT_BLOCK, BlockKind.WEBSITE_BLOCKED, BlockKind.APP_CONTENT -> "当前规则禁止进入"
        BlockKind.INTERVENTION, BlockKind.RE_INTERVENTION_SHIELD -> null
    }
    val totalMs = when {
        blockMessage != null -> 0f
        friction == FrictionMode.BREATHING -> BREATH_TOTAL_MS
        friction == FrictionMode.WAIT_10S -> durationMs.takeIf { it > 0 }?.toFloat() ?: WAIT_TOTAL_MS
        else -> 0f
    }
    LaunchedEffect(stage, totalMs, packageName) {
        if (stage != 0 || totalMs <= 0f) {
            gateDone = true
            return@LaunchedEffect
        }
        gateDone = false
        elapsed = 0f
        val start = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val e = ((now - start) / 1_000_000f).coerceAtMost(totalMs)
            elapsed = e
            if (e >= totalMs) {
                gateDone = true
                break
            }
        }
    }

    BackHandler { onLeave() }

    Box(Modifier.fillMaxSize().background(OpalColors.Base)) {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = OpalDimens.PageH),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(36.dp))
            AppIcon(packageName = packageName, label = label, size = 64.dp)
            Spacer(Modifier.height(15.dp))
            Text(label, color = OpalColors.Text, fontSize = 21.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(5.dp))
            Text(
                blockMessage ?: if (stage != 0 || kind == BlockKind.RE_INTERVENTION_SHIELD) "再干预" else "打开前暂停",
                color = OpalColors.Muted,
                fontSize = 12.sp
            )

            Spacer(Modifier.weight(0.35f))

            if (blockMessage != null) {
                Text(blockMessage, color = OpalColors.Text, fontSize = 20.sp)
            } else if (stage == 0) {
                when (friction) {
                    FrictionMode.BREATHING -> AnimatedBreathStage({ elapsed }, gateDone, pausesToday)
                    FrictionMode.WAIT_10S -> AnimatedWaitStage({ elapsed }, totalMs, gateDone, pausesToday)
                    FrictionMode.WRITE_REASON -> ReasonStage(
                        label = label,
                        pausesToday = pausesToday,
                        reason = reason,
                        onReason = { reason = it }
                    )
                }
            } else {
                TimerStage(minutes = minutes, onMinutes = { minutes = it })
            }

            Spacer(Modifier.weight(0.30f))

            val continueEnabled = friction != FrictionMode.WRITE_REASON ||
                reason.trim().length >= MIN_REASON_LENGTH || stage != 0

            AnimatedVisibility(
                visible = blockMessage != null || stage != 0 || gateDone,
                enter = fadeIn(tween(320, easing = OpalEaseOut)) +
                    slideInVertically(tween(320, easing = OpalEaseOut)) { it / 4 },
                exit = fadeOut(tween(120))
            ) {
                Column {
                    OpalPrimaryButton(text = "我不想进入 $label", onClick = onLeave)
                    if (blockMessage == null) {
                        Spacer(Modifier.height(4.dp))
                        OpalGhostButton(
                            text = if (continueEnabled) "继续进入 $label" else "先写下用途",
                            onClick = {
                                if (continueEnabled) {
                                    if (stage == 0) {
                                        stage = 1
                                    } else {
                                        onEnter((minutes * 60).toInt().coerceIn(60, 300))
                                    }
                                }
                            }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = blockMessage == null && stage == 0 && !gateDone && friction != FrictionMode.WRITE_REASON,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(160))
            ) {
                Text(
                    if (friction == FrictionMode.BREATHING) "跟着光环呼吸，结束后可以选择"
                    else "等待结束后可以选择",
                    color = OpalColors.Quiet,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(20.dp))
        }

    }
}

// Read frame state in these smaller scopes, leaving buttons and text outside the frame loop.
@Composable
private fun AnimatedBreathStage(elapsed: () -> Float, done: Boolean, pausesToday: Int) {
    val ms = elapsed()
    val inhale = ms < BREATH_INHALE_MS
    val phase = when {
        done -> 0f
        inhale -> ease(ms / BREATH_INHALE_MS)
        else -> 1f - ease((ms - BREATH_INHALE_MS) / (BREATH_TOTAL_MS - BREATH_INHALE_MS))
    }
    BreathStage(0.76f + phase * 0.36f, phase, inhale, done, pausesToday)
}

@Composable
private fun AnimatedWaitStage(elapsed: () -> Float, totalMs: Float, done: Boolean, pausesToday: Int) {
    val ms = elapsed()
    val seconds = kotlin.math.ceil(((totalMs - ms) / 1000f).coerceAtLeast(0f)).toInt()
    WaitStage(seconds, done, pausesToday, (ms / totalMs).coerceIn(0f, 1f))
}

@Composable
private fun StageField(scale: Float, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    Box(Modifier.size(OpalDimens.BreathSize), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(250.dp)
                .graphicsLayer { alpha = 0.4f + scale - 0.76f }
                .background(
                    Brush.radialGradient(
                        listOf(OpalColors.Accent.copy(alpha = 0.20f), Color.Transparent)
                    ),
                    CircleShape
                )
        )
        Box(
            Modifier
                .size(210.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .background(
                    Brush.radialGradient(listOf(Color(0x22C1D3FF), Color.Transparent)),
                    CircleShape
                )
                .border(1.dp, Color(0x559CBAFF), CircleShape)
        )
        Box(
            Modifier
                .size(186.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .background(
                    Brush.radialGradient(listOf(Color(0x2A6C96FF), Color.Transparent)),
                    CircleShape
                )
                .border(1.dp, Color(0x70B7CEFF), CircleShape)
        )
        Box(
            Modifier
                .size(154.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .background(
                    Brush.radialGradient(
                        listOf(Color(0x3D6C94F2), Color(0x14628AFF), Color.Transparent)
                    ),
                    CircleShape
                )
        )
        content()
    }
}

@Composable
private fun BreathStage(
    scale: Float,
    breathe: Float,
    inhale: Boolean,
    done: Boolean,
    pausesToday: Int
) {
    Box(Modifier.size(OpalDimens.BreathSize), contentAlignment = Alignment.Center) {
        // soft field behind the ring, scales with the breath
        Box(
            Modifier
                .size(260.dp)
                .graphicsLayer { alpha = 0.35f + breathe * 0.5f }
                .background(
                    Brush.radialGradient(
                        listOf(OpalColors.Accent.copy(alpha = 0.22f), Color.Transparent)
                    ),
                    CircleShape
                )
        )
        Box(
            Modifier
                .size(214.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .background(
                    Brush.radialGradient(listOf(Color(0x22C1D3FF), Color.Transparent)),
                    CircleShape
                )
                .border(1.dp, Color(0x44A9C4FF), CircleShape)
        )

        // the ring itself: same glass ring as the rest of the app, driven by the breath
        OpalRing(
            progress = breathe,
            size = 240.dp,
            strokeWidth = 14.dp,
            ticks = 72,
            showTicks = true
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("今天已暂停", color = OpalColors.Muted, fontSize = 11.sp, letterSpacing = 1.sp)
                Spacer(Modifier.height(10.dp))
                Text(
                    "$pausesToday",
                    color = OpalColors.Text,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.04).sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(4.dp))
                Text("次", color = OpalColors.Muted, fontSize = 12.sp)
                Spacer(Modifier.height(14.dp))
                Text(
                    when {
                        done -> "准备好了"
                        inhale -> "吸气"
                        else -> "呼气"
                    },
                    color = OpalColors.Accent.copy(alpha = if (done) 1f else 0.7f),
                    fontSize = 11.sp,
                    letterSpacing = 3.sp
                )
            }
        }
    }
}

@Composable
private fun WaitStage(seconds: Int, done: Boolean, pausesToday: Int, progress: Float) {
    StageField(scale = 0.94f) {
        OpalRing(progress = progress, size = 211.dp, strokeWidth = 10.dp) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    if (done) "可以了" else "$seconds",
                    color = OpalColors.Text,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = (-0.04).sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    if (done) "准备好" else "秒后可以选择",
                    color = OpalColors.Muted,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "今天第 $pausesToday 次",
                    color = OpalColors.Quiet,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun ReasonStage(
    label: String,
    pausesToday: Int,
    reason: String,
    onReason: (String) -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text("今天已暂停 $pausesToday 次", color = OpalColors.Muted, fontSize = 12.sp)
        Spacer(Modifier.height(18.dp))
        Text(
            "写下这次打开 $label 的用途",
            color = OpalColors.Text,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(OpalColors.SearchField)
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            if (reason.isEmpty()) {
                Text("例如：回复一条消息", color = OpalColors.Quiet, fontSize = 14.sp)
            }
            BasicTextField(
                value = reason,
                onValueChange = onReason,
                textStyle = TextStyle(color = OpalColors.Text, fontSize = 14.sp),
                cursorBrush = SolidColor(OpalColors.Accent),
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (reason.trim().length >= MIN_REASON_LENGTH) "写完了，可以继续"
            else "至少写 ${MIN_REASON_LENGTH} 个字",
            color = OpalColors.Quiet,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun TimerStage(minutes: Float, onMinutes: (Float) -> Unit) {
    val haptic = LocalHapticFeedback.current
    val ringSize = 240.dp
    val current = rememberUpdatedState(minutes)

    fun update(pos: androidx.compose.ui.geometry.Offset, size: androidx.compose.ui.unit.IntSize) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val dx = pos.x - cx
        val dy = pos.y - cy
        if (kotlin.math.hypot(dx, dy) < size.width * 0.22f) return
        val deg = Math.toDegrees(kotlin.math.atan2(dy.toDouble(), dx.toDouble()))
        val fromTop = ((deg + 90.0) % 360.0 + 360.0) % 360.0
        var raw = (1f + (fromTop / 360.0).toFloat() * 4f).coerceIn(1f, 5f)
        // 0° and 360° are the same point: dragging to the end must stay at the max
        if (raw < 1.6f && current.value > 4.4f) raw = 5f
        if ((raw * 2).roundToInt() != (current.value * 2).roundToInt()) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onMinutes(raw)
    }

    fun settle() {
        val snapped = (current.value * 2).roundToInt() / 2f
        if (snapped != current.value) onMinutes(snapped)
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(ringSize)
                .pointerInput(Unit) {
                    detectTapGestures { pos ->
                        update(pos, size)
                        settle()
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { pos -> update(pos, size) },
                        onDrag = { change, _ ->
                            update(change.position, size)
                            change.consume()
                        },
                        onDragEnd = { settle() },
                        onDragCancel = { settle() }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            OpalRing(
                progress = (minutes - 1f) / 4f,
                size = ringSize,
                strokeWidth = 16.dp,
                showTicks = false
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatMinutes(minutes),
                        color = OpalColors.Text,
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.04).sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text("分钟后再次提醒", color = OpalColors.Muted, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("在圆环上滑动选择 1–5 分钟", color = OpalColors.Quiet, fontSize = 11.sp)
    }
}

private fun formatMinutes(value: Float): String =
    if (kotlin.math.abs(value - value.roundToInt()) < 0.01f) value.roundToInt().toString()
    else String.format(Locale.US, "%.1f", value)

private fun ease(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return ((1 - cos(Math.PI * t)) / 2).toFloat()
}
