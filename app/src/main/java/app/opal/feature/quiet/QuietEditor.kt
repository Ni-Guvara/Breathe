package app.opal.feature.quiet

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.core.design.*
import app.opal.core.model.QuietPeriod
import app.opal.core.model.QuietRepeat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.abs
import kotlin.math.sin

@Composable
internal fun QuietEditor(
    original: QuietPeriod?, now: Long, busy: Boolean,
    onSave: (QuietPeriod) -> Unit, onDelete: () -> Unit
) {
    val initial = remember { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()) }
    val minute = initial.hour * 60 + initial.minute
    var start by rememberSaveable { mutableIntStateOf(original?.takeUnless { it.allDay }?.startMinute ?: minute) }
    var end by rememberSaveable { mutableIntStateOf(original?.takeUnless { it.allDay }?.endMinute ?: (minute + 60) % 1440) }
    var allDay by rememberSaveable { mutableStateOf(original?.allDay == true) }
    var cadence by rememberSaveable { mutableStateOf(original?.repeat ?: QuietRepeat.ONCE) }
    var date by rememberSaveable { mutableLongStateOf((original?.onceDate ?: initial.toLocalDate()).toEpochDay()) }
    val day = LocalDate.ofEpochDay(date)
    val id = rememberSaveable { original?.id ?: UUID.randomUUID().toString() }
    var dialog by rememberSaveable { mutableStateOf("") }
    val draft = if (allDay || start != end) QuietPeriod(
        id, if (allDay) 0 else start, if (allDay) 1440 else end, cadence,
        day.takeIf { cadence == QuietRepeat.ONCE }
    ) else null
    val warning = when {
        draft == null -> "开始和结束时间相同。需要一整天可选「全天」。"
        draft.expired(now) -> "时段已经结束，请调整日期或时间。"
        else -> null
    }
    OpalRuleCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("全天", color = OpalColors.Text, modifier = Modifier.weight(1f),
                fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Switch(allDay, { allDay = it }, Modifier.semantics { contentDescription = "全天" })
        }
        if (!allDay) {
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TimeField("开始", start, Modifier.weight(1f)) { dialog = "开始时间" }
                TimeField(if (end < start) "次日结束" else "结束", end, Modifier.weight(1f)) { dialog = "结束时间" }
            }
        }
        Spacer(Modifier.height(12.dp))
        QuietWave(start, end, allDay)
    }
    Spacer(Modifier.height(18.dp))
    Text("重复", color = OpalColors.Muted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    Spacer(Modifier.height(8.dp))
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        RepeatRow(listOf(QuietRepeat.ONCE, QuietRepeat.DAILY, QuietRepeat.WEEKDAYS), cadence) { cadence = it }
        RepeatRow(listOf(QuietRepeat.WORKDAYS, QuietRepeat.HOLIDAYS), cadence) { cadence = it }
    }
    if (cadence == QuietRepeat.ONCE) {
        Spacer(Modifier.height(10.dp))
        OpalCard(contentPadding = 0.dp, onClick = { dialog = "开始日期" }) {
            Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("开始日期", Modifier.weight(1f), color = OpalColors.Muted, fontSize = 15.sp)
                Text(day.toString(), color = OpalColors.Lime, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        }
    }
    val hint = when (cadence) {
        QuietRepeat.WORKDAYS -> "含周末补班，放假日除外。"
        QuietRepeat.HOLIDAYS -> "含官方调休连假，普通周末除外。"
        QuietRepeat.WEEKDAYS -> "只看星期，不随放假调休改变。"
        else -> ""
    } + if (draft?.overnight == true) "跨夜按开始日计算。" else ""
    if (warning != null || hint.isNotEmpty()) {
        Text(warning ?: hint, color = if (warning != null) OpalColors.Amber else OpalColors.Muted,
            fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 12.dp))
    }
    Spacer(Modifier.height(18.dp))
    OpalPrimaryButton(if (original?.enabled == false) "保存并启用" else "保存时段",
        onClick = { draft?.let(onSave) }, enabled = !busy && warning == null)
    if (original != null) {
        Spacer(Modifier.height(6.dp))
        TextButton(onClick = { dialog = "删除" }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
            Text("删除时段", color = OpalColors.Coral, fontSize = 15.sp)
        }
    }
    if (cadence.usesCalendar) CalendarNote()

    when (dialog) {
        "开始时间", "结束时间" -> {
            val first = dialog == "开始时间"
            QuietTimePicker(dialog, if (first) start else end, {
                if (first) start = it else end = it
                dialog = ""
            }, { dialog = "" })
        }
        "开始日期" -> QuietDatePicker(day, { date = it.toEpochDay(); dialog = "" }, { dialog = "" })
        "删除" -> AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("删除这个时段？") },
            confirmButton = { TextButton(onClick = { dialog = ""; onDelete() }) { Text("删除", color = OpalColors.Coral) } },
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } })
    }
}

@Composable
private fun RepeatRow(options: List<QuietRepeat>, current: QuietRepeat, choose: (QuietRepeat) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in options) {
            val selected = current == option
            Box(Modifier.weight(if (option == QuietRepeat.WEEKDAYS) 1.45f else 1f)
                .fillMaxHeight().heightIn(min = 48.dp).clip(RoundedCornerShape(13.dp))
                .background(if (selected) OpalColors.Lime else OpalColors.Panel)
                .selectable(selected, role = Role.RadioButton) { choose(option) }
                .padding(horizontal = 4.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                Text(option.label, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
                    fontSize = 15.sp, lineHeight = 21.sp,
                    color = if (selected) OpalColors.PrimaryInk else OpalColors.Text)
            }
        }
    }
}

@Composable
private fun TimeField(title: String, minute: Int, modifier: Modifier, open: () -> Unit) {
    val compact = LocalDensity.current.fontScale > 1.15f
    OpalCard(modifier, 12.dp, onClick = open) {
        Text(title, color = OpalColors.Muted, fontSize = 13.sp)
        Text(clockText(minute), color = OpalColors.Lime, fontWeight = FontWeight.Black,
            fontSize = if (compact) 23.sp else 30.sp, lineHeight = 37.sp)
    }
}

/** A 24-hour waveform. Wrapped periods light both edges of the same day. */
@Composable
private fun QuietWave(start: Int, end: Int, allDay: Boolean) {
    Canvas(Modifier.fillMaxWidth().height(32.dp)) {
        val step = size.width / 72f
        repeat(72) { i ->
            val a = i * 20
            val lit = allDay || if (start <= end) a < end && a + 20 > start else a + 20 > start || a < end
            val x = (i + .5f) * step
            val height = if (lit) size.height * (.14f + .29f * abs(sin(i * .29f))) else 2.dp.toPx()
            val ink = if (lit) lerp(OpalColors.Violet, OpalColors.Pink, i / 71f) else OpalColors.Tick
            drawLine(ink, Offset(x, center.y - height), Offset(x, center.y + height), step * .55f, StrokeCap.Round)
        }
    }
}
