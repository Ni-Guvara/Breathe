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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.BuildConfig
import app.opal.core.design.OpalBackground
import app.opal.core.design.opalEnter
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalListRow
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.clickableNoRipple
import app.opal.core.model.ProtectionStatus
import app.opal.feature.permissions.rememberProtectionStatus
import app.opal.feature.intervention.PreviewActivity

@Composable
fun SettingsScreen(
    onAddApps: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAi: () -> Unit
) {
    val context = LocalContext.current
    val state by AppGraph.repository.state.collectAsState()
    val selectedCount = state.apps.count { it.enabled }
    val status = rememberProtectionStatus(selectedCount)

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
                        Text("我的 breathe", color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        Text("本地数据 · 不上传内容", color = OpalColors.Muted, fontSize = 12.sp)
                    }
                }
            }

            SettingsGroupTitle("保护")
            OpalCard(contentPadding = 0.dp) {
                SettingsRow(
                    title = "保护权限",
                    subtitle = when (status) {
                        ProtectionStatus.NEED_PERMISSION -> "无障碍未开启 · 保护未生效"
                        ProtectionStatus.DISCONNECTED -> "已授权 · 服务未连接"
                        ProtectionStatus.NO_APPS -> "服务已连接 · 尚未选择应用"
                        ProtectionStatus.ACTIVE -> "正在保护 $selectedCount 个应用"
                    },
                    action = if (status == ProtectionStatus.NEED_PERMISSION) "去开启" else "检查",
                    onAction = onOpenPermissions
                )
                OpalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow(
                    title = "预览暂停页",
                    subtitle = "用时钟体验当前方式，不打开应用、不计入记录",
                    action = "预览",
                    onAction = { PreviewActivity.start(context) }
                )
            }

            SettingsGroupTitle("规则")
            OpalCard(contentPadding = 0.dp) {
                SettingsRow(
                    title = "已选应用",
                    subtitle = "$selectedCount 个应用",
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
                SettingsRow("关于", "breathe · ${BuildConfig.VERSION_NAME}", null, null)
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
