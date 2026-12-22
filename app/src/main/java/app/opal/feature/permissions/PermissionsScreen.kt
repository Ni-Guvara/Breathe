package app.opal.feature.permissions

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.opal.AppGraph
import app.opal.R
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalGhostButton
import app.opal.core.design.OpalListRow
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.opalEnter
import app.opal.core.model.ProtectionStatus
import app.opal.core.model.protectionStatus
import app.opal.core.service.MiuiCompat
import app.opal.core.service.OpalAccessibilityService
import app.opal.core.service.OpalPermissions
import kotlinx.coroutines.launch

@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    hasBack: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by AppGraph.repository.state.collectAsState()
    val connected by OpalAccessibilityService.connected.collectAsState()
    var authorized by remember(context, connected) {
        mutableStateOf(OpalPermissions.accessibilityEnabled(context))
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        authorized = OpalPermissions.accessibilityEnabled(context)
    }
    val appCount = state.apps.count { it.enabled }
    val status = protectionStatus(authorized, connected, appCount)
    val ready = status == ProtectionStatus.ACTIVE || status == ProtectionStatus.NO_APPS
    val serviceName = stringResource(R.string.accessibility_label)
    val leave = if (hasBack) onBack else onFinished
    val checkService = { context.openSettings(OpalPermissions.accessibilitySettings(context)) }

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = OpalDimens.PageH)
                .opalEnter()
        ) {
            Spacer(Modifier.height(26.dp))
            Text("保护权限", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
            Spacer(Modifier.height(18.dp))

            OpalCard {
                Text("无障碍服务", style = MaterialTheme.typography.titleMedium, color = OpalColors.Text)
                Spacer(Modifier.height(6.dp))
                Text(
                    "breathe 通过无障碍服务识别当前应用，在你打开所选应用时显示暂停页。不会采集输入内容或聊天内容。你可以随时在系统设置中关闭。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpalColors.Muted
                )
                Spacer(Modifier.height(16.dp))
                OpalDivider()
                Spacer(Modifier.height(16.dp))
                Text(
                    when (status) {
                        ProtectionStatus.NEED_PERMISSION -> "未授权 · 保护未生效"
                        ProtectionStatus.DISCONNECTED -> "已授权 · 服务未连接"
                        ProtectionStatus.NO_APPS -> "服务已连接 · 尚未添加应用"
                        ProtectionStatus.ACTIVE -> "服务已连接 · 已选择 ${appCount} 个应用"
                    },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = if (ready) OpalColors.Ice else OpalColors.Coral,
                    fontSize = 15.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    when (status) {
                        ProtectionStatus.NEED_PERMISSION -> "在系统无障碍设置中找到「$serviceName」，开启后回到这里。"
                        ProtectionStatus.DISCONNECTED -> "刚开启时请稍等。如果仍未连接，请在系统设置中关闭「$serviceName」再重新开启。"
                        ProtectionStatus.NO_APPS -> "还需在「概览」添加想要暂停的应用。"
                        ProtectionStatus.ACTIVE -> "打开一个已选应用，检查暂停页是否出现。"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpalColors.Muted
                )
            }

            Spacer(Modifier.height(18.dp))
            OpalPrimaryButton(
                text = when (status) {
                    ProtectionStatus.NEED_PERMISSION -> "去开启无障碍服务"
                    ProtectionStatus.DISCONNECTED -> "检查无障碍服务"
                    ProtectionStatus.NO_APPS -> if (hasBack) "返回上一页" else "去概览添加应用"
                    ProtectionStatus.ACTIVE -> if (hasBack) "返回上一页" else "进入概览"
                },
                onClick = {
                    if (!ready) {
                        checkService()
                    } else {
                        scope.launch {
                            // Recheck the grant and binding before recording setup.
                            authorized = OpalPermissions.accessibilityEnabled(context)
                            if (!authorized || !OpalAccessibilityService.connected.value) return@launch
                            if (state.settings.setupCompletedAt == 0L) {
                                AppGraph.repository.updateSettings {
                                    it.copy(setupCompletedAt = System.currentTimeMillis())
                                }
                            }
                            leave()
                        }
                    }
                }
            )
            if (ready) {
                OpalGhostButton(text = "管理无障碍服务", onClick = checkService)
            } else {
                OpalGhostButton(text = "稍后设置", onClick = leave)
            }

            Spacer(Modifier.height(16.dp))
            BackgroundHelp()
            Spacer(Modifier.height(OpalDimens.CardGap))
            OptionalPermissions()
            Spacer(Modifier.height(OpalDimens.PageBottom))
        }
    }
}

@Composable
private fun BackgroundHelp() {
    val context = LocalContext.current
    var exempt by remember { mutableStateOf(OpalPermissions.isIgnoringBatteryOptimizations(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        exempt = OpalPermissions.isIgnoringBatteryOptimizations(context)
    }
    OpalCard(contentPadding = 0.dp) {
        if (MiuiCompat.isMiui) {
            OpalListRow(
                title = "小米后台弹出与自启动",
                subtitle = "若暂停页没有出现，请手动核对「后台弹出界面」和「自启动」。此处无法读取开关状态。",
                modifier = Modifier.padding(horizontal = 16.dp),
                trailing = {
                    OpalSmallButton(text = "去核对", onClick = {
                        if (!MiuiCompat.openPermissionEditor(context)) {
                            Toast.makeText(context, "请在系统设置中打开 breathe 的应用权限", Toast.LENGTH_LONG).show()
                        }
                    })
                }
            )
            OpalDivider(Modifier.padding(horizontal = 16.dp))
        }
        OpalListRow(
            title = "后台运行帮助",
            subtitle = if (exempt) "已允许忽略电池优化。若保护中断，请检查无障碍服务是否仍在运行。"
            else "若服务经常断开，可尝试允许 breathe 忽略电池优化。",
            modifier = Modifier.padding(horizontal = 16.dp),
            trailing = {
                if (!exempt) {
                    OpalSmallButton(text = "去设置", onClick = {
                        context.openSettings(OpalPermissions.batterySettings(context))
                    })
                }
            }
        )
    }
}

@Composable
private fun OptionalPermissions() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    OpalCard(contentPadding = 0.dp) {
        OpalListRow(
            title = "可选权限",
            subtitle = "基础暂停无需开启这两项权限",
            modifier = Modifier.padding(horizontal = 16.dp),
            onClick = { expanded = !expanded },
            trailing = {
                Text(if (expanded) "收起" else "展开", color = OpalColors.Accent, fontSize = 13.sp)
            }
        )
        if (expanded) {
            val context = LocalContext.current
            var usage by remember { mutableStateOf(OpalPermissions.usageAccessEnabled(context)) }
            var overlay by remember { mutableStateOf(OpalPermissions.overlayEnabled(context)) }
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                usage = OpalPermissions.usageAccessEnabled(context)
                overlay = OpalPermissions.overlayEnabled(context)
            }
            OptionalRow("使用情况访问", usage, "允许查询应用使用情况") {
                context.openSettings(OpalPermissions.usageSettings(context))
            }
            OptionalRow("在其他应用上层显示", overlay, "旧版遮罩使用的悬浮窗权限") {
                context.openSettings(OpalPermissions.overlaySettings(context))
            }
        }
    }
}

@Composable
private fun OptionalRow(title: String, granted: Boolean, purpose: String, onManage: () -> Unit) {
    OpalDivider(Modifier.padding(horizontal = 16.dp))
    OpalListRow(
        title = title,
        subtitle = (if (granted) "已开启" else "未开启") + " · " + purpose,
        modifier = Modifier.padding(horizontal = 16.dp),
        trailing = { OpalSmallButton(text = "管理", onClick = onManage) }
    )
}

private fun Context.openSettings(intent: Intent) {
    runCatching { startActivity(intent) }.onFailure {
        Toast.makeText(this, "无法打开此页面，请在系统设置中手动检查权限", Toast.LENGTH_LONG).show()
    }
}
