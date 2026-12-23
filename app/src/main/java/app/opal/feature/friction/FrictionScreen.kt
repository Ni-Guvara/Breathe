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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.NightTitle
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.opalEnter
import app.opal.core.model.FrictionMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class FrictionOption(
    val mode: FrictionMode,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

private val options = listOf(
    FrictionOption(FrictionMode.BREATHING, "呼吸引导", "吸气 6 秒，呼气 6 秒", Icons.Rounded.Air),
    FrictionOption(FrictionMode.WAIT_10S, "等待 10 秒", "倒计时后再决定", Icons.Rounded.Timer),
    FrictionOption(FrictionMode.WRITE_REASON, "写下理由", "这次想做什么？", Icons.Rounded.Edit)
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
            Spacer(Modifier.height(OpalDimens.PageTop))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                NightTitle("暂停方式", Modifier.weight(1f))
                OpalSmallButton(text = "返回", onClick = { if (!saving) onBack() })
            }

            Spacer(Modifier.height(10.dp))
            Text(
                if (appCount == 0) "新添加的应用将默认使用此方式。"
                else "保存后，对已选的 $appCount 个应用和新应用生效。",
                color = OpalColors.Muted,
                fontSize = 14.sp, lineHeight = 21.sp
            )
            Spacer(Modifier.height(22.dp))

            Column(Modifier.selectableGroup()) {
                options.forEach { option ->
                    val active = draft == option.mode
                    val shape = RoundedCornerShape(OpalDimens.OptionRadius)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = OpalDimens.OptionHeight)
                            .clip(shape)
                            .background(if (active) OpalColors.RuleStart else OpalColors.Panel)
                            .border(
                                if (active) 2.dp else 1.dp,
                                if (active) OpalColors.Lime else OpalColors.Stroke, shape
                            )
                            .selectable(
                                selected = active,
                                enabled = !saving,
                                role = Role.RadioButton,
                                onClick = { draft = option.mode }
                            )
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            option.icon, contentDescription = null,
                            tint = if (active) OpalColors.PrimaryInk else OpalColors.Text,
                            modifier = Modifier.size(44.dp)
                                .background(if (active) OpalColors.Lime else OpalColors.PanelRaised,
                                    RoundedCornerShape(12.dp))
                                .padding(10.dp)
                        )
                        Spacer(Modifier.size(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (draft != current && current == option.mode) "${option.title} · 当前"
                                else option.title,
                                color = OpalColors.Text, fontSize = 17.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(option.subtitle, color = OpalColors.Muted, fontSize = 13.sp)
                        }
                        if (active) {
                            Icon(
                                Icons.Rounded.Check, contentDescription = null, tint = OpalColors.PrimaryInk,
                                modifier = Modifier.size(24.dp)
                                    .background(OpalColors.Lime, CircleShape).padding(3.dp)
                            )
                        } else {
                            Spacer(Modifier.size(24.dp).border(1.5.dp, OpalColors.Quiet, CircleShape))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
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
                    appCount == 0 -> "设为默认"
                    else -> "保存到 $appCount 个应用"
                },
                enabled = !saving,
                onClick = ::save
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}
