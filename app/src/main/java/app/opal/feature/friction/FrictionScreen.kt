package app.opal.feature.friction

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import app.opal.feature.intervention.PreviewActivity
import app.opal.core.design.OpalGhostButton
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSectionHeader
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.clickableNoRipple
import app.opal.core.design.opalEnter
import app.opal.core.model.FrictionMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class FrictionOption(
    val mode: FrictionMode,
    val title: String,
    val subtitle: String
)

private val options = listOf(
    FrictionOption(FrictionMode.BREATHING, "呼吸引导", "吸气 6 秒，呼气 6 秒"),
    FrictionOption(FrictionMode.WAIT_10S, "等待 10 秒", "一个短暂停顿，做清醒的决定"),
    FrictionOption(FrictionMode.WRITE_REASON, "写下理由", "先说清楚为什么要进入")
)

@Composable
fun FrictionScreen(onBack: () -> Unit) {
    val state by AppGraph.repository.state.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val appCount = state.apps.size
    val current = state.settings.defaultFriction
    // Keep edits local to this visit, including preview and rotation.
    var draft by rememberSaveable(current) { mutableStateOf(current) }
    var saving by remember { mutableStateOf(false) }

    fun save() {
        if (saving) return
        val mode = draft
        saving = true
        scope.launch {
            try {
                AppGraph.repository.applyFrictionToAll(mode)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                saving = false
                Toast.makeText(context, "未能应用暂停方式，请重试", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val title = options.first { it.mode == mode }.title
            val message = if (appCount == 0) {
                "已将「$title」设为默认方式"
            } else {
                "「$title」已应用到全部 $appCount 个应用"
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            onBack()
        }
    }

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OpalDimens.PageH)
                .opalEnter()
        ) {
            Spacer(Modifier.height(26.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("暂停方式", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
                Spacer(Modifier.weight(1f))
                OpalSmallButton(text = "返回", onClick = { if (!saving) onBack() })
            }

            Spacer(Modifier.height(20.dp))
            OpalSectionHeader(
                title = "选择暂停方式",
                trailing = "当前默认 · ${options.first { it.mode == current }.title}"
            )
            Spacer(Modifier.height(6.dp))
            Text(
                if (appCount == 0) "保存后，新添加的应用将默认使用此方式。"
                else "保存后，当前已选的 $appCount 个应用和以后新增的应用都会使用此方式。",
                color = OpalColors.Muted,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
            Spacer(Modifier.height(16.dp))

            Column(Modifier.selectableGroup()) {
                options.forEach { option ->
                    val active = draft == option.mode
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = OpalDimens.OptionHeight)
                            .clip(RoundedCornerShape(OpalDimens.OptionRadius))
                            .background(if (active) OpalColors.PanelRaised else OpalColors.Panel)
                            .border(
                                1.dp,
                                if (active) OpalColors.Accent.copy(alpha = 0.44f) else Color.Transparent,
                                RoundedCornerShape(OpalDimens.OptionRadius)
                            )
                            .semantics {
                                role = Role.RadioButton
                                selected = active
                            }
                            .clickableNoRipple(!saving) { draft = option.mode }
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                option.title,
                                color = OpalColors.Text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(option.subtitle, color = OpalColors.Muted, fontSize = 12.sp)
                        }
                        Text(
                            if (active) "✓" else "○",
                            modifier = Modifier.clearAndSetSemantics {},
                            color = if (active) OpalColors.Accent else OpalColors.Quiet,
                            fontSize = 15.sp
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            OpalGhostButton(
                text = "预览此方式",
                enabled = !saving,
                onClick = { PreviewActivity.start(context, draft) }
            )
            Spacer(Modifier.height(12.dp))
            OpalPrimaryButton(
                text = when {
                    saving -> "正在应用…"
                    appCount == 0 -> "保存为默认方式"
                    else -> "应用到全部 $appCount 个应用"
                },
                enabled = !saving,
                onClick = ::save
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}
