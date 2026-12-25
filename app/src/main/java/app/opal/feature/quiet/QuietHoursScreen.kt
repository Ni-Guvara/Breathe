package app.opal.feature.quiet

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.*
import app.opal.core.model.ChinaCalendar
import app.opal.core.model.QuietPeriod
import app.opal.core.model.QuietRepeat
import app.opal.core.model.quietUntil
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal fun clockText(minute: Int) = String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60)

internal val QuietRepeat.label get() = when (this) {
    QuietRepeat.ONCE -> "仅一次"
    QuietRepeat.DAILY -> "每天"
    QuietRepeat.WORKDAYS -> "法定工作日"
    QuietRepeat.HOLIDAYS -> "法定节假日"
    QuietRepeat.WEEKDAYS -> "周一至周五"
}

private const val NEW = "new"

@Composable
internal fun QuietHoursScreen(onBack: () -> Unit) {
    val repo = AppGraph.repository
    val state by repo.state.collectAsState()
    val periods = state.quietPeriods
    val scope = rememberCoroutineScope()
    val now = rememberQuietClock()
    var editing by rememberSaveable { mutableStateOf(if (periods.isEmpty()) NEW else "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val original = periods.firstOrNull { it.id == editing }
    fun leave() {
        if (busy) return
        if (editing.isEmpty() || periods.isEmpty()) onBack() else {
            editing = ""
            error = false
        }
    }
    BackHandler { leave() }

    fun commit(change: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = false
        scope.launch {
            try {
                change()
                editing = ""
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = true
            } finally {
                busy = false
            }
        }
    }

    OpalBackground {
        key(editing) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = OpalDimens.PageH, vertical = OpalDimens.PageTop).opalEnter()
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    NightTitle(if (editing.isEmpty() || periods.isEmpty()) "免打扰时段"
                        else if (editing == NEW) "添加时段" else "编辑时段",
                        Modifier.weight(1f), fontSize = 31.sp)
                    TextButton(onClick = ::leave, enabled = !busy) {
                        Text(if (editing.isEmpty()) "完成" else "取消", fontSize = 16.sp)
                    }
                }
                Text("时段内，所有已选应用都能直接打开。", color = OpalColors.Muted, fontSize = 14.sp)
                Spacer(Modifier.height(18.dp))
                if (error) Text("保存失败，请重试", color = OpalColors.Coral)
                if (editing.isNotEmpty()) {
                    QuietEditor(original, now, busy,
                        onSave = { period -> commit { repo.setQuietPeriod(period) } },
                        onDelete = { original?.let { commit { repo.removeQuietPeriod(it.id) } } })
                } else {
                    if (periods.isEmpty()) {
                        OpalRuleCard {
                            WaveMark()
                            Text("还没有时段", color = OpalColors.Text)
                        }
                    }
                    for (period in periods) {
                        PeriodCard(period, now, busy,
                            edit = { editing = period.id; error = false },
                            toggle = { commit { repo.setQuietPeriod(period.copy(enabled = it)) } })
                        Spacer(Modifier.height(OpalDimens.CardGap))
                    }
                    Spacer(Modifier.height(10.dp))
                    OpalPrimaryButton("添加时段", { editing = NEW; error = false }, enabled = !busy)
                    if (periods.any { it.repeat.usesCalendar }) CalendarNote()
                }
            }
        }
    }
}

@Composable
private fun PeriodCard(
    period: QuietPeriod, now: Long, busy: Boolean, edit: () -> Unit, toggle: (Boolean) -> Unit
) {
    val expired = period.expired(now)
    val active = listOf(period).quietUntil(now) != null
    val range = if (period.allDay) "全天" else
        clockText(period.startMinute) + " – " + (if (period.overnight) "次日 " else "") + clockText(period.endMinute)
    val label = period.repeat.label + (period.onceDate?.let { " · $it" } ?: "")
    OpalRuleCard(onClick = if (busy) null else edit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(range, fontSize = 25.sp, lineHeight = 32.sp, fontWeight = FontWeight.Black,
                    color = if (active) OpalColors.Lime else OpalColors.Text)
                Spacer(Modifier.height(5.dp))
                Text(label, color = OpalColors.Muted, fontSize = 14.sp)
            }
            Spacer(Modifier.width(8.dp))
            if (expired) OpalChip("已结束", accent = OpalColors.Quiet)
            else Switch(checked = period.enabled, onCheckedChange = toggle, enabled = !busy,
                modifier = Modifier.semantics { contentDescription = "$label $range" })
        }
        if (active) {
            Spacer(Modifier.height(8.dp))
            OpalLiveLabel("生效中")
        }
    }
}

@Composable
internal fun CalendarNote() {
    val covered = ChinaCalendar.isCovered(LocalDate.now().year)
    Text(if (covered) "中国大陆放假调休日历 · 已更新至 ${ChinaCalendar.lastYear} 年"
        else "本年度放假调休数据缺失，法定时段暂不生效，请更新应用。",
        color = if (covered) OpalColors.Quiet else OpalColors.Amber, fontSize = 13.sp,
        lineHeight = 19.sp, modifier = Modifier.padding(top = 12.dp))
}
