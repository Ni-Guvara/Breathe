package app.opal.feature.intervention

import app.opal.core.design.Wordmark
import app.opal.core.design.NightTitle
import app.opal.core.design.WaveHero
import androidx.compose.runtime.saveable.rememberSaveable
import app.opal.core.design.clickableNoRipple
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.AppIcon
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalGhostButton
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalRing
import app.opal.core.model.BlockKind
import app.opal.core.model.FrictionMode
import kotlin.math.PI
import kotlin.math.cos

private enum class Step { PAUSE, DURATION, PREVIEW_END }

@Composable
fun InterventionScreen(
    packageName: String,
    kind: BlockKind,
    durationMs: Int,
    initialStage: Int = 0,
    preview: Boolean = false,
    previewMode: FrictionMode? = null,
    fromSettings: Boolean = false,
    sampleLabel: String? = null,
    afterChoice: Boolean = false,
    onEnter: (reInterventionSeconds: Int) -> Unit,
    onLeave: () -> Unit
) {
    val state by AppGraph.repository.state.collectAsState()
    val label = remember(packageName, preview) {
        if (preview) sampleLabel ?: "时钟"
        else AppGraph.repository.appFor(packageName)?.protectionLabel
            ?: AppGraph.catalog.labelOf(packageName) ?: packageName
    }
    val friction = if (preview) previewMode ?: state.settings.defaultFriction
        else state.apps.firstOrNull { it.packageName == packageName }?.friction ?: state.settings.defaultFriction
    val status = remember(packageName, preview, state.attempts) {
        if (preview) "预览 · 不计入记录"
        else "今天已暂停 ${AppGraph.repository.pausesToday(packageName)} 次"
    }
    val block = when (kind) {
        BlockKind.DAILY_BUDGET -> "今日次数已用完"
        BlockKind.RECURRING_BLOCK, BlockKind.PARTNER_SCHEDULE -> "当前处于拦截时段"
        BlockKind.INSTANT_BLOCK, BlockKind.WEBSITE_BLOCKED, BlockKind.APP_CONTENT -> "当前规则禁止进入"
        BlockKind.INTERVENTION, BlockKind.RE_INTERVENTION_SHIELD -> null
    }
    val breathing = friction == FrictionMode.BREATHING
    val totalMs = when (friction) {
        FrictionMode.BREATHING -> BREATH_MS
        FrictionMode.WAIT_10S -> durationMs.takeIf { it > 0 } ?: 10_000
        FrictionMode.WRITE_REASON -> 0
    }
    var step by rememberSaveable(packageName, initialStage, friction) {
        mutableStateOf(if (initialStage == 0) Step.PAUSE else Step.DURATION)
    }
    var seconds by rememberSaveable(packageName) { mutableIntStateOf(180) }
    var reason by remember(packageName) { mutableStateOf("") }
    var replay by remember { mutableIntStateOf(0) }
    var elapsed by remember(packageName, totalMs, replay) { mutableFloatStateOf(0f) }
    val ready by remember(packageName, totalMs, replay) { derivedStateOf { elapsed >= totalMs } }
    val missing = remember(reason) { missingReasonCharacters(reason) }
    val canContinue = ready && (friction != FrictionMode.WRITE_REASON || missing == 0)
    val focus = LocalFocusManager.current
    // Consecutive screens can put a different action under the user's second tap.
    var actionsReady by remember(step) {
        mutableStateOf(step != Step.DURATION && !afterChoice)
    }
    LaunchedEffect(step) {
        if (!actionsReady) {
            kotlinx.coroutines.delay(420L)
            actionsReady = true
        }
    }

    LaunchedEffect(step, totalMs, replay, packageName, block) {
        if (step != Step.PAUSE || totalMs == 0 || block != null) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (elapsed < totalMs) {
            val now = withFrameNanos { it }
            elapsed = ((now - start) / 1_000_000f).coerceAtMost(totalMs.toFloat())
        }
    }
    BackHandler { onLeave() }

    // Keep the safe exit outside the scroll area and above the keyboard, including during the gate.
    Column(
        Modifier.fillMaxSize().background(OpalColors.Base)
            .systemBarsPadding().imePadding().padding(horizontal = OpalDimens.PageH),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Wordmark()
            Text(status, fontSize = 12.sp, color = if (preview) OpalColors.Ice else OpalColors.Muted)
        }

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (preview && sampleLabel == null) Icon(Icons.Outlined.Schedule, null, Modifier.size(28.dp), tint = OpalColors.Ice)
                else AppIcon(packageName, label, size = 36.dp)
                Spacer(Modifier.width(10.dp))
                Text(label, fontSize = 20.sp, fontWeight = FontWeight.Medium, color = OpalColors.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(18.dp))
            when {
                block != null -> {
                    WaveHero(Modifier.fillMaxWidth().height(192.dp))
                    Spacer(Modifier.height(16.dp))
                    Text(block, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = OpalColors.Text)
                }
                step == Step.PREVIEW_END -> {
                    PauseDial(1f, "预览结束", "已确认时长", "${durationLabel(seconds)} · 未打开应用")
                    Spacer(Modifier.height(14.dp))
                    OpalGhostButton("再次体验", onClick = {
                        replay++
                        reason = ""
                        seconds = 180
                        step = Step.PAUSE
                    })
                }
                step == Step.DURATION -> DurationPicker(seconds) { seconds = it }
                friction == FrictionMode.WRITE_REASON -> ReasonField(label, reason, missing) { reason = it }
                else -> {
                    TimedPause({ elapsed }, totalMs, breathing, kind == BlockKind.RE_INTERVENTION_SHIELD)
                    if (ready && breathing) {
                        OpalGhostButton("再呼吸一次", onClick = { replay++ })
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        Spacer(Modifier.height(8.dp))
        OpalPrimaryButton(when {
            !preview -> "返回桌面"
            fromSettings -> "返回设置"
            else -> "返回上一页"
        }, onClick = { if (actionsReady || step == Step.DURATION) onLeave() })
        Spacer(Modifier.height(4.dp))
        if (block == null && step != Step.PREVIEW_END) {
            // Capture the step represented by this button so an old click cannot confirm a new step.
            val choosing = step == Step.DURATION
            val text = when {
                choosing -> "打开 ${durationLabel(seconds)}"
                canContinue -> "选择使用时长"
                breathing -> "呼吸后继续"
                friction == FrictionMode.WAIT_10S -> "等待后继续"
                else -> "先写下用途"
            }
            OpalGhostButton(text, enabled = actionsReady && (choosing || canContinue), onClick = {
                if (!choosing && canContinue) {
                    focus.clearFocus()
                    reason = ""
                    step = Step.DURATION
                } else if (choosing) {
                    if (preview) step = Step.PREVIEW_END else onEnter(seconds)
                }
            })
        }
        Spacer(Modifier.height(12.dp))
    }
}

// Only this subtree needs a new frame while the timer is running.
@Composable
private fun TimedPause(elapsed: () -> Float, totalMs: Int, breathing: Boolean, reminder: Boolean) {
    val ms = elapsed()
    val done = ms >= totalMs
    val remaining = remainingSeconds(ms, totalMs, breathing)
    val title = when {
        done -> "准备好了"
        !breathing -> "$remaining 秒"
        ms < INHALE_MS -> "吸气"
        else -> "呼气"
    }
    val progress = (ms / totalMs).coerceIn(0f, 1f)
    val inhale = if (breathing) ((1 - cos(2 * PI * progress)) / 2).toFloat() else 0f
    if (reminder) Text("使用时间到了", fontSize = 15.sp, color = OpalColors.Accent)
    NightTitle(title, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, fontSize = 43.sp)
    Spacer(Modifier.height(12.dp))
    WaveHero(Modifier.fillMaxWidth().height(232.dp), breath = if (breathing && !done) inhale else null)
    Spacer(Modifier.height(24.dp))
    Box(Modifier.width(178.dp).height(5.dp).clip(CircleShape).background(OpalColors.Track)) {
        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(OpalColors.Lime, CircleShape))
    }
    if (breathing && !done) {
        Spacer(Modifier.height(10.dp))
        Text("还剩 $remaining 秒", fontSize = 14.sp, color = OpalColors.Muted)
    }
}

@Composable
private fun PauseDial(
    progress: Float, caption: String, title: String, note: String,
    modifier: Modifier = Modifier
) {
    Box(modifier.size(238.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(198.dp).background(OpalColors.Panel, CircleShape))
        OpalRing(progress, size = 232.dp, strokeWidth = 11.dp, ticks = 60) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(caption, color = OpalColors.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text(title, fontSize = if (title.length > 5) 22.sp else 28.sp,
                    fontWeight = FontWeight.Black, color = OpalColors.Lime,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                Spacer(Modifier.height(6.dp))
                Text(note, fontSize = 13.sp, color = OpalColors.Muted)
            }
        }
    }
}

@Composable
private fun ReasonField(label: String, reason: String, missing: Int, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    WaveHero(Modifier.fillMaxWidth().height(128.dp))
    Spacer(Modifier.height(12.dp))
    Text("想用 $label 做什么？", fontSize = 17.sp, textAlign = TextAlign.Center,
        color = OpalColors.Text)
    Spacer(Modifier.height(16.dp))
    BasicTextField(
        value = reason, onValueChange = onChange, singleLine = true,
        textStyle = TextStyle(color = OpalColors.Text, fontSize = 16.sp),
        cursorBrush = SolidColor(OpalColors.Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
        modifier = Modifier.fillMaxWidth().background(OpalColors.SearchField, RoundedCornerShape(16.dp))
            .semantics { contentDescription = "打开应用的用途" }.padding(16.dp),
        decorationBox = { input ->
            Box {
                if (reason.isEmpty()) Text("例如，回复一条消息", fontSize = 15.sp, color = OpalColors.Quiet)
                input()
            }
        }
    )
    Spacer(Modifier.height(10.dp))
    Text(if (missing == 0) "可以继续了" else "还差 $missing 个字",
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = OpalColors.Muted, fontSize = 13.sp)
}

@Composable
private fun DurationPicker(seconds: Int, onChange: (Int) -> Unit) {
    val current = rememberUpdatedState(seconds)
    val haptic = LocalHapticFeedback.current
    fun update(pos: Offset, size: IntSize) {
        val value = secondsAt(pos.x - size.width / 2f, pos.y - size.height / 2f,
            minOf(size.width, size.height) / 2f, current.value)
        if (value != current.value) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onChange(value)
        }
    }
    PauseDial(
        progress = seconds.toFloat() / MAX_SECONDS,
        caption = "这次用多久？",
        title = durationLabel(seconds),
        note = "到时再次提醒",
        modifier = Modifier.semantics(mergeDescendants = true) {
            stateDescription = durationLabel(seconds)
            progressBarRangeInfo = ProgressBarRangeInfo(seconds.toFloat(), 60f..300f, 7)
            setProgress { target ->
                val next = snapSeconds(target)
                if (next != seconds) onChange(next)
                next != seconds
            }
        }.pointerInput(Unit) {
            detectTapGestures { update(it, size) }
        }.pointerInput(Unit) {
            detectDragGestures(onDragStart = { update(it, size) }) { change, _ ->
                update(change.position, size)
                change.consume()
            }
        }
    )
    Spacer(Modifier.height(20.dp))
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(1, 3, 5).forEach { minutes ->
            val active = seconds == minutes * 60
            val shape = RoundedCornerShape(13.dp)
            Box(Modifier.weight(1f).height(50.dp).clip(shape)
                .background(if (active) OpalColors.Lime else OpalColors.Panel)
                .border(1.dp, if (active) OpalColors.Ice else Color.Transparent, shape)
                .selectable(active, role = Role.RadioButton, onClick = { onChange(minutes * 60) }),
                contentAlignment = Alignment.Center) {
                Text("$minutes 分钟", fontSize = 15.sp, fontWeight = FontWeight.Bold,
                    color = if (active) OpalColors.PrimaryInk else OpalColors.Text)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(-STEP_SECONDS, STEP_SECONDS).forEach { delta ->
            val target = seconds + delta
            val enabled = target in MIN_SECONDS..MAX_SECONDS
            val label = if (delta < 0) "减少 30 秒" else "增加 30 秒"
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp)).background(OpalColors.Panel)
                    .semantics { role = Role.Button }
                    .clickableNoRipple(enabled) { onChange(target) },
                contentAlignment = Alignment.Center
            ) {
                Text(label, color = if (enabled) OpalColors.Ice else OpalColors.Quiet, fontSize = 14.sp)
            }
        }
    }
}
