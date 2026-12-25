package app.opal.feature.settings

import app.opal.feature.ai.LocalKeyRemoval
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Bedtime
import app.opal.feature.quiet.rememberQuietClock
import app.opal.core.model.quietUntil
import androidx.compose.material3.Icon
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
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
import app.opal.core.design.OpalRuleCard
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.NightTitle
import app.opal.core.design.WaveMark
import app.opal.core.design.clickableNoRipple
import app.opal.core.model.ProtectionStatus
import app.opal.feature.permissions.rememberProtectionStatus
import app.opal.feature.intervention.PreviewActivity

@Composable
fun SettingsScreen(
    onAddApps: () -> Unit,
    onQuietHours: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val context = LocalContext.current
    val state by AppGraph.repository.state.collectAsState()
    val selectedCount = state.apps.count { it.enabled }
    val status = rememberProtectionStatus(selectedCount)
    val periods = state.quietPeriods
    val now = if (periods.isEmpty()) 0L else rememberQuietClock()
    val enabled = periods.count { it.enabled && !it.expired(now) }
    val quiet = status == ProtectionStatus.ACTIVE && periods.quietUntil(now) != null

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OpalDimens.PageH)
                .opalEnter()
        ) {
            Spacer(Modifier.height(OpalDimens.PageTop))
            NightTitle("设置")
            Spacer(Modifier.height(18.dp))

            OpalRuleCard {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            when (status) {
                                ProtectionStatus.NEED_PERMISSION -> "保护未开启"
                                ProtectionStatus.DISCONNECTED -> "服务未连接"
                                ProtectionStatus.NO_APPS -> "还没选应用"
                                ProtectionStatus.ACTIVE -> if (quiet) "免打扰中" else "正在保护"
                            },
                            color = if (status == ProtectionStatus.ACTIVE) OpalColors.Lime else OpalColors.Text,
                            fontWeight = FontWeight.Black, fontSize = 21.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            when (status) {
                                ProtectionStatus.NEED_PERMISSION -> "需开启无障碍服务"
                                ProtectionStatus.DISCONNECTED -> "已授权，请检查服务"
                                ProtectionStatus.NO_APPS, ProtectionStatus.ACTIVE -> "无障碍服务已连接"
                            },
                            color = OpalColors.Muted, fontSize = 13.sp
                        )
                    }
                    if (LocalDensity.current.fontScale < 1.4f) {
                        Spacer(Modifier.size(12.dp))
                        WaveMark(Modifier.size(width = 98.dp, height = 70.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                OpalSmallButton(
                    modifier = Modifier.fillMaxWidth(),
                    text = when (status) {
                        ProtectionStatus.NEED_PERMISSION -> "去开启"
                        ProtectionStatus.DISCONNECTED -> "去检查"
                        else -> "保护权限"
                    },
                    onClick = onOpenPermissions,
                    accent = status == ProtectionStatus.NEED_PERMISSION || status == ProtectionStatus.DISCONNECTED
                )
            }
            Spacer(Modifier.height(16.dp))
            OpalCard(contentPadding = 0.dp) {
                SettingsLink(
                    icon = Icons.Rounded.Apps,
                    tone = OpalColors.Lime,
                    title = "应用管理",
                    subtitle = if (selectedCount == 0) "添加要暂停的应用" else "已选 $selectedCount 个应用",
                    onClick = onAddApps
                )
                OpalDivider(Modifier.padding(horizontal = 18.dp))
                SettingsLink(
                    icon = Icons.Rounded.Bedtime,
                    tone = OpalColors.IconPurpleFg,
                    title = "免打扰时段",
                    subtitle = when {
                        quiet -> "生效中 · 所有已选应用直接打开"
                        enabled > 0 -> "已启用 $enabled 个时段"
                        periods.isNotEmpty() -> "暂无生效时段"
                        else -> "指定时间内直接打开应用"
                    },
                    onClick = onQuietHours
                )
                OpalDivider(Modifier.padding(horizontal = 18.dp))
                SettingsLink(
                    icon = Icons.Rounded.PlayArrow,
                    tone = OpalColors.Pink,
                    title = "预览暂停页",
                    subtitle = "不打开应用，不计入统计",
                    onClick = { PreviewActivity.start(context, fromSettings = true) }
                )
            }

            if (state.settings.aiApiKey.isNotEmpty()) {
                Spacer(Modifier.height(OpalDimens.SectionGap))
                Text("本机数据", color = OpalColors.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                LocalKeyRemoval()
            }

            Spacer(Modifier.height(32.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "breathe  ${BuildConfig.VERSION_NAME}",
                    color = OpalColors.Lime, fontSize = 16.sp, fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Black
                )
                Spacer(Modifier.height(6.dp))
                Text("简体中文  ·  记录仅存本机", color = OpalColors.Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(OpalDimens.PageBottom))
        }
    }
}

@Composable
private fun SettingsLink(
    icon: ImageVector,
    tone: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickableNoRipple(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon, contentDescription = null, tint = tone,
            modifier = Modifier.size(42.dp).background(tone.copy(alpha = .1f), RoundedCornerShape(11.dp)).padding(9.dp)
        )
        Spacer(Modifier.size(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = OpalColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = OpalColors.Muted, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = OpalColors.Muted)
    }
}
