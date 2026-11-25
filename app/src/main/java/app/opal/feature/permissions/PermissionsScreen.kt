package app.opal.feature.permissions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import app.opal.core.design.OpalBackground
import app.opal.core.design.opalEnter
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalChip
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalListRow
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalMicro
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalRing
import app.opal.core.design.OpalSmallButton
import app.opal.AppGraph
import app.opal.core.service.MiuiCompat
import app.opal.core.service.OpalPermissions

private data class PermissionCard(
    val title: String,
    val why: String,
    val granted: Boolean,
    val open: () -> Unit
)

@Composable
fun PermissionsScreen(onBack: () -> Unit, onFinished: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var score by remember { mutableIntStateOf(OpalPermissions.protectionScore(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        score = OpalPermissions.protectionScore(context)
    }

    val cards = listOf(
        PermissionCard("使用情况访问（可选）", "用于辅助统计；基础干预无需此权限", OpalPermissions.usageAccessEnabled(context)) {
            context.startActivity(OpalPermissions.usageSettings(context))
        },
        PermissionCard("无障碍服务", "用于在应用打开时显示暂停", OpalPermissions.accessibilityEnabled(context)) {
            context.startActivity(OpalPermissions.accessibilitySettings(context))
        },
        PermissionCard("在其他应用上层显示（可选）", "旧版辅助遮罩权限；基础干预无需开启", OpalPermissions.overlayEnabled(context)) {
            context.startActivity(OpalPermissions.overlaySettings(context))
        }
    )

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
                Text("权限引导", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
                Spacer(Modifier.weight(1f))
                OpalChip("$score/3 已开启", accent = if (score == 3) OpalColors.Accent else OpalColors.Muted)
            }

            Spacer(Modifier.height(18.dp))

            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                OpalRing(progress = score / 3f, size = 211.dp, showTicks = true) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = OpalColors.Ice, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.height(8.dp))
                        OpalMicro("$score 项已完成", color = OpalColors.Muted)
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "基础干预只需开启无障碍服务：用于识别当前应用并显示暂停页，不采集输入内容。其余授权可选。你可以随时在系统设置中撤销。",
                color = OpalColors.Muted,
                fontSize = 13.sp,
                lineHeight = 21.sp
            )

            Spacer(Modifier.height(18.dp))

            cards.forEach { card ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp)
                        .clip(RoundedCornerShape(OpalDimens.PermissionRadius))
                        .background(OpalColors.Panel)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            card.title,
                            color = OpalColors.Text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(card.why, color = OpalColors.Muted, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    OpalSmallButton(
                        text = if (card.granted) "✓ 已开启" else "去开启 ›",
                        onClick = card.open,
                        accent = card.granted
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            if (MiuiCompat.isMiui) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp)
                        .clip(RoundedCornerShape(OpalDimens.PermissionRadius))
                        .background(OpalColors.Panel)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "后台弹出界面（MIUI）",
                            color = OpalColors.Text,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(
                            "MIUI 会额外拦截后台弹窗；不开启时暂停页不会出现",
                            color = OpalColors.Muted,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OpalSmallButton(
                        text = "去开启 ›",
                        onClick = { MiuiCompat.openPermissionEditor(context) }
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(16.dp))
            OpalMicro("后台运行", color = OpalColors.Muted)
            Spacer(Modifier.height(8.dp))
            OpalCard(contentPadding = 0.dp) {
                val ignoringBattery = OpalPermissions.isIgnoringBatteryOptimizations(context)
                OpalListRow(
                    title = "电池优化白名单",
                    subtitle = if (ignoringBattery) "已加入，系统仍可能清理后台"
                    else "未加入，系统可能清理后台导致失效",
                    modifier = Modifier.padding(horizontal = 16.dp),
                    trailing = {
                        if (ignoringBattery) {
                            Text("✓", color = OpalColors.Accent, fontSize = 14.sp)
                        } else {
                            OpalSmallButton(
                                text = "去开启",
                                onClick = {
                                    runCatching {
                                        context.startActivity(OpalPermissions.batterySettings(context))
                                    }
                                }
                            )
                        }
                    }
                )
                if (MiuiCompat.isMiui) {
                    OpalDivider(Modifier.padding(horizontal = 16.dp))
                    OpalListRow(
                        title = "自启动与后台弹出",
                        subtitle = "关闭主界面后仍能干预",
                        modifier = Modifier.padding(horizontal = 16.dp),
                        trailing = {
                            OpalSmallButton(
                                text = "去设置",
                                onClick = { MiuiCompat.openPermissionEditor(context) }
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "退出界面可直接回桌面。部分 HyperOS 手机划掉任务卡会关闭无障碍，届时需手动重新开启。",
                color = OpalColors.Quiet,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )

            Spacer(Modifier.height(8.dp))
            Text(
                "这些权限不会读取你的聊天内容，只在你打开已选应用时触发一次暂停。",
                color = OpalColors.Quiet,
                fontSize = 11.sp,
                lineHeight = 17.sp
            )

            Spacer(Modifier.height(24.dp))
            OpalPrimaryButton(
                text = "完成设置",
                onClick = {
                    scope.launch {
                        AppGraph.repository.updateSettings {
                            it.copy(setupCompletedAt = System.currentTimeMillis())
                        }
                        onFinished()
                    }
                }
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}
