package app.opal.feature.settings

import app.opal.feature.ai.LocalKeyRemoval
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import app.opal.core.model.ProtectionStatus
import app.opal.feature.permissions.rememberProtectionStatus
import app.opal.feature.intervention.PreviewActivity

@Composable
fun SettingsScreen(
    onAddApps: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val state by AppGraph.repository.state.collectAsState()
    val selectedCount = state.apps.count { it.enabled }
    val status = rememberProtectionStatus(selectedCount)

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OpalDimens.PageH)
                .opalEnter()
        ) {
            Spacer(Modifier.height(20.dp))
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
                        Text("b", color = OpalColors.Accent, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    }
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("我的 breathe", color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(3.dp))
                        Text("使用记录保存在本机", color = OpalColors.Muted, fontSize = 12.sp)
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
                    onAction = { PreviewActivity.start(context, fromSettings = true) }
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
            }

            if (state.settings.aiApiKey.isNotEmpty()) {
                SettingsGroupTitle("本机数据")
                LocalKeyRemoval()
            }
            SettingsGroupTitle("通用")
            OpalCard(contentPadding = 0.dp) {
                SettingsRow("语言", "简体中文", null, null)
                OpalDivider(Modifier.padding(horizontal = 16.dp))
                SettingsRow("关于", "breathe · ${BuildConfig.VERSION_NAME}", null, null)
            }

            Spacer(Modifier.height(32.dp))
        }
    }
}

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
            if (action != null && onAction != null) {
                Text(action + " ›", color = OpalColors.Ice, fontSize = 13.sp)
            }
        }
    )
}
