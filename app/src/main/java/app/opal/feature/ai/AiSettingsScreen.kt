package app.opal.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.OpalBackground
import app.opal.core.design.opalEnter
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalGhostButton
import app.opal.core.design.OpalMicro
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSectionHeader
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.clickableNoRipple
import kotlinx.coroutines.launch

/**
 * BYOK entry point: the user pastes their own DeepSeek key. Nothing is uploaded until a
 * report is generated, and the key never leaves this device.
 */
@Composable
fun AiSettingsScreen(onBack: () -> Unit) {
    val state by AppGraph.repository.state.collectAsState()
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf(state.settings.aiApiKey) }
    var model by remember { mutableStateOf(state.settings.aiModel) }

    fun save() {
        scope.launch {
            AppGraph.repository.updateSettings {
                it.copy(aiApiKey = key.trim(), aiModel = model)
            }
            onBack()
        }
    }

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OpalDimens.PageH)
                .opalEnter()
        ) {
            Spacer(Modifier.height(26.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("AI 分析", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
                Spacer(Modifier.weight(1f))
                OpalSmallButton(text = "返回", onClick = onBack)
            }

            Spacer(Modifier.height(14.dp))
            Text(
                "填入 DeepSeek API Key 后，统计页可以生成行为分析与建议。",
                color = OpalColors.Muted,
                fontSize = 13.sp,
                lineHeight = 21.sp
            )

            Spacer(Modifier.height(20.dp))
            OpalSectionHeader(title = "API Key")
            Spacer(Modifier.height(4.dp))
            OpalCard {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(OpalColors.SearchField)
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    if (key.isEmpty()) {
                        Text("sk-...", color = OpalColors.Quiet, fontSize = 13.sp)
                    }
                    BasicTextField(
                        value = key,
                        onValueChange = { key = it },
                        singleLine = true,
                        textStyle = TextStyle(color = OpalColors.Text, fontSize = 13.sp),
                        cursorBrush = SolidColor(OpalColors.Accent),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(12.dp))
                OpalMicro("模型", color = OpalColors.Muted)
                Spacer(Modifier.height(8.dp))
                Row {
                    ModelChip("deepseek-chat", model == "deepseek-chat") { model = "deepseek-chat" }
                    Spacer(Modifier.width(8.dp))
                    ModelChip("deepseek-reasoner", model == "deepseek-reasoner") { model = "deepseek-reasoner" }
                }
            }

            Spacer(Modifier.height(16.dp))
            OpalSectionHeader(title = "数据说明")
            Spacer(Modifier.height(4.dp))
            OpalCard {
                Note("只发送聚合后的统计：每天每个应用的打开次数、停留分钟、时段分布。")
                Spacer(Modifier.height(8.dp))
                Note("不会发送具体时间点、通知内容、聊天内容或截图。")
                Spacer(Modifier.height(8.dp))
                Note("Key 只保存在本机 DataStore，删除后立即失效。")
            }

            Spacer(Modifier.height(20.dp))
            OpalPrimaryButton(
                text = if (key.isBlank()) "保存" else "保存并启用",
                enabled = key.isNotBlank(),
                onClick = { save() }
            )

            if (state.settings.aiApiKey.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OpalGhostButton(
                    text = "清除 Key",
                    onClick = {
                        scope.launch {
                            AppGraph.repository.updateSettings { it.copy(aiApiKey = "") }
                            key = ""
                            onBack()
                        }
                    }
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
private fun ModelChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) OpalColors.Accent.copy(alpha = 0.12f) else OpalColors.PanelRaised)
            .clickableNoRipple(true, onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text,
            color = if (selected) OpalColors.Accent else OpalColors.Muted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun Note(text: String) {
    Text(text, color = OpalColors.Muted, fontSize = 12.sp, lineHeight = 19.sp)
}
