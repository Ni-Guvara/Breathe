package app.opal.feature.friction

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.OpalBackground
import app.opal.core.design.opalEnter
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalListRow
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSectionHeader
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.clickableNoRipple
import app.opal.core.model.FrictionMode
import kotlinx.coroutines.launch

private data class FrictionOption(
    val mode: FrictionMode,
    val title: String,
    val subtitle: String
)

private val options = listOf(
    FrictionOption(FrictionMode.BREATHING, "呼吸引导", "6 秒吸气 / 6 秒呼气，默认"),
    FrictionOption(FrictionMode.WAIT_10S, "等待 10 秒", "一个短暂停顿，做清醒的决定"),
    FrictionOption(FrictionMode.WRITE_REASON, "写下理由", "先说清楚为什么要进入")
)

@Composable
fun FrictionScreen(onBack: () -> Unit) {
    val state by AppGraph.repository.state.collectAsState()
    val scope = rememberCoroutineScope()
    var selected by remember(state.settings.defaultFriction) {
        mutableStateOf(state.settings.defaultFriction)
    }

    fun apply(mode: FrictionMode) {
        scope.launch {
            AppGraph.repository.updateSettings { it.copy(defaultFriction = mode) }
            AppGraph.repository.state.value.apps.forEach { app ->
                AppGraph.repository.updateApp(app.packageName) {
                    it.copy(friction = mode, interventionMs = mode.waitSeconds * 1000)
                }
            }
        }
        onBack()
    }

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = OpalDimens.PageH)
                .opalEnter()
        ) {
            Spacer(Modifier.height(26.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("干预方式", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
                Spacer(Modifier.weight(1f))
                OpalSmallButton(text = "返回", onClick = onBack)
            }

            Spacer(Modifier.height(14.dp))
            Spacer(Modifier.height(10.dp))
            OpalSectionHeader(title = "选择你的暂停方式")
            Spacer(Modifier.height(6.dp))

            options.forEach { option ->
                val active = selected == option.mode
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = OpalDimens.OptionHeight)
                        .clip(RoundedCornerShape(OpalDimens.OptionRadius))
                        .background(if (active) OpalColors.PanelRaised else OpalColors.Panel)
                        .border(
                            1.dp,
                            if (active) OpalColors.Accent.copy(alpha = 0.44f) else androidx.compose.ui.graphics.Color.Transparent,
                            RoundedCornerShape(OpalDimens.OptionRadius)
                        )
                        .clickableNoRipple(true) {
                            selected = option.mode
                            apply(option.mode)
                        }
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
                        color = if (active) OpalColors.Accent else OpalColors.Quiet,
                        fontSize = 15.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(20.dp))
            OpalPrimaryButton(text = "保存干预方式", onClick = { apply(selected) })
            Spacer(Modifier.height(32.dp))
        }
    }
}
