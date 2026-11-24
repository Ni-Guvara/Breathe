package app.opal.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.opal.AppGraph
import app.opal.core.design.OpalBackground
import app.opal.core.design.opalEnter
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalListRow
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.clickableNoRipple
import app.opal.core.service.OpalPermissions
import app.opal.feature.intervention.InterventionActivity
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onAddApps: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAi: () -> Unit
) {
    val context = LocalContext.current
    val state by AppGraph.repository.state.collectAsState()
    val scope = rememberCoroutineScope()
    var score by remember { mutableIntStateOf(OpalPermissions.protectionScore(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        score = OpalPermissions.protectionScore(context)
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
            Text("设置", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)

            Spacer(Modifier.height(18.dp))

            // ---- account ----
            OpalCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(OpalColors.Accent.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("O", color = OpalColors.Accent, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("我的 one sec", color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        Text("本地数据 · 不上传内容", color = OpalColors.Muted, fontSize = 12.sp)
                    }
                }
            }

            SettingsGroupTitle("保护")
            OpalCard(contentPadding = 0.dp) {
                SettingsRow(
                    title = "系统权限",
                    subtitle = "${score}/3 项已开启",
                    action = "检查",
                    onAction = onOpenPermissions
                )
                OpalDivider(Modifier.padding(horizontal = 16.dp))
                OpalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(
                    title = "无障碍服务",
                    subtitle = "重装后需要重新开启一次",
                    action = "检查",
                    onAction = {
                        context.startActivity(OpalPermissions.accessibilitySettings(context))
                    }
                )
                OpalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(
                    title = "测试暂停页",
                    subtitle = "不动系统，直接看暂停页长什么样",
                    action = "测试",
                    onAction = {
                        val pkg = state.apps.firstOrNull()?.packageName ?: context.packageName
                        InterventionActivity.startTest(context, pkg)
                    }
                )
            }

            SettingsGroupTitle("规则")
            OpalCard(contentPadding = 0.dp) {
                SettingsRow(
                    title = "已保护应用",
                    subtitle = "${state.apps.size} 个应用",
                    action = "管理",
                    onAction = onAddApps
                )
                OpalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(
                    title = "保护时间",
                    subtitle = if (state.schedules.isEmpty()) "尚未设置" else "${state.schedules.size} 条时段",
                    action = null,
                    onAction = null
                )
            }

            SettingsGroupTitle("AI 分析")
            OpalCard(contentPadding = 0.dp) {
                SettingsRow(
                    title = "DeepSeek 分析",
                    subtitle = if (state.settings.aiApiKey.isBlank()) "未配置 · 填入 API Key 后启用" else "已配置 · 生成行为分析",
                    action = "设置",
                    onAction = onOpenAi
                )
            }

            SettingsGroupTitle("通用")
            OpalCard(contentPadding = 0.dp) {
                SettingsRow("通知与提醒", "仅推送重要信息", null, null)
                OpalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow("语言", "简体中文", null, null)
                OpalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow("关于", "one sec · Opal 0.1.0", null, null)
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

private val ColorTrackOn = androidx.compose.ui.graphics.Color(0xFF4969AD)
private val ColorTrackOff = androidx.compose.ui.graphics.Color(0xFF43565E)

@Composable
private fun SettingsGroupTitle(title: String) {
    Spacer(Modifier.height(OpalDimens.SectionGap))
    Text(
        title,
        color = OpalColors.Muted,
        fontSize = 12.sp,
        modifier = Modifier.padding(start = 2.dp, bottom = 10.dp)
    )
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    action: String?,
    onAction: (() -> Unit)?
) {
    OpalListRow(
        title = title,
        subtitle = subtitle,
        modifier = Modifier.padding(horizontal = 16.dp),
        onClick = onAction,
        trailing = {
            if (action != null) {
                OpalSmallButton(text = action, onClick = { onAction?.invoke() }, accent = false)
            } else {
                Text("›", color = OpalColors.Quiet, fontSize = 18.sp)
            }
        }
    )
}
