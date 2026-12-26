package app.opal.feature.permissions

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.opal.AppGraph
import app.opal.R
import app.opal.core.design.NightTitle
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalChip
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalDivider
import app.opal.core.design.OpalGhostButton
import app.opal.core.design.OpalListRow
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.WaveHero
import app.opal.core.design.Wordmark
import app.opal.core.design.opalEnter
import app.opal.core.model.ProtectionStatus
import app.opal.feature.quiet.rememberQuietActive
import app.opal.core.model.protectionStatus
import app.opal.core.service.AccessRoute
import app.opal.core.service.AccessibilityNavigator
import app.opal.core.service.BackgroundProfile
import app.opal.core.service.OpalAccessibilityService
import app.opal.core.service.OpalPermissions
import app.opal.core.service.SettingsPage
import kotlinx.coroutines.delay

@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
    onFinished: () -> Unit,
    onChooseApps: () -> Unit,
    hasBack: Boolean = false
) {
    val context = LocalContext.current
    val state by AppGraph.repository.state.collectAsState()
    val connected by OpalAccessibilityService.connected.collectAsState()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val resumed = lifecycle == Lifecycle.State.RESUMED
    val navigator = remember(context) { AccessibilityNavigator(context) }
    val guide = remember { AccessGuide.current() }
    val serviceName = stringResource(R.string.accessibility_label)
    val leave = if (hasBack) onBack else onFinished
    val haptics = LocalHapticFeedback.current

    // The OS switch and the running service can change independently or in either order.
    var authorized by remember(context, connected, resumed) {
        mutableStateOf(OpalPermissions.accessibilityEnabled(context))
    }
    val appCount = state.apps.count { it.enabled }
    val status = protectionStatus(authorized, connected, appCount)
    val quiet = status == ProtectionStatus.ACTIVE && rememberQuietActive(state.quietPeriods)
    val ready = status == ProtectionStatus.ACTIVE || status == ProtectionStatus.NO_APPS
    var pending by rememberSaveable { mutableStateOf(false) }
    var useList by rememberSaveable { mutableStateOf(false) }
    var help by rememberSaveable { mutableStateOf(false) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var launched by remember { mutableStateOf(false) }
    var checking by remember(authorized, connected, resumed) { mutableStateOf(authorized && !connected) }
    var success by remember(ready) { mutableStateOf(false) }
    val direct = navigator.canOpenDetail && !useList
    val repair = status == ProtectionStatus.DISCONNECTED && !checking

    LaunchedEffect(resumed, launched) {
        if (!resumed) launched = false
        else if (launched) {
            delay(900)
            launched = false
        }
    }
    LaunchedEffect(resumed, authorized, connected, pending, status) {
        if (!resumed) return@LaunchedEffect
        if (!ready) {
            if (pending || authorized) {
                // A short bounded refresh handles slow ROMs. A late bind still arrives via StateFlow.
                delay(600)
                authorized = OpalPermissions.accessibilityEnabled(context)
                delay(2800)
                authorized = OpalPermissions.accessibilityEnabled(context)
            }
            // Some settings activities accept the intent but do not show the requested service.
            // Keep the standard route available on the next attempt.
            if (pending && !authorized && !launched) useList = true
            checking = false
            return@LaunchedEffect
        }
        if (!pending) return@LaunchedEffect
        delay(400)
        authorized = OpalPermissions.accessibilityEnabled(context)
        if (!authorized || !OpalAccessibilityService.connected.value) return@LaunchedEffect
        if (state.settings.setupCompletedAt == 0L) {
            AppGraph.repository.updateSettings { it.copy(setupCompletedAt = System.currentTimeMillis()) }
        }
        success = true
        help = false
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        // Never dismiss a manual visit to settings or navigate behind system UI.
        if (status == ProtectionStatus.ACTIVE) {
            delay(1100)
            authorized = OpalPermissions.accessibilityEnabled(context)
            if (authorized && OpalAccessibilityService.connected.value) {
                pending = false
                onFinished()
            }
        } else {
            pending = false
        }
    }

    fun openService(listOnly: Boolean = false) {
        if (launched || !resumed) return
        val route = navigator.open(listOnly || useList)
        launched = route != null
        if (!ready && launched) pending = true
        if (route != AccessRoute.DETAIL) useList = true
        val hint = when (route) {
            AccessRoute.DETAIL -> null
            AccessRoute.HIGHLIGHT, AccessRoute.LIST -> guide.scrollHint?.let {
                "$it，点「${guide.list.substringAfter(" · ")}」"
            } ?: "在「${guide.list}」中找「$serviceName」"
            AccessRoute.SETTINGS -> "搜索「无障碍」，找到「$serviceName」"
            null -> "请在系统设置中搜索「无障碍」"
        }
        if (hint != null) Toast.makeText(context, hint, Toast.LENGTH_LONG).show()
        if (route == null || route == AccessRoute.SETTINGS) help = true
    }

    val scroll = rememberScrollState()
    LaunchedEffect(ready, success) { if (ready && success) scroll.scrollTo(0) }
    OpalBackground {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll)
                .padding(horizontal = OpalDimens.PageH).opalEnter()
        ) {
            Spacer(Modifier.height(OpalDimens.PageTop))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Wordmark()
                OpalChip("保护权限")
            }
            Spacer(Modifier.height(22.dp))
            val title = when {
                quiet -> "免打扰中"
                status == ProtectionStatus.ACTIVE -> if (success) "保护已开启" else "正在保护"
                status == ProtectionStatus.NO_APPS -> "服务已连接"
                checking -> "正在连接…"
                repair -> "服务未连接"
                else -> "就差一步了。"
            }
            NightTitle(title, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    quiet -> "服务已连接，时段结束后恢复保护。"
                    status == ProtectionStatus.ACTIVE -> "已连接，正在保护 $appCount 个应用。"
                    status == ProtectionStatus.NO_APPS -> "选个应用，试试打开前停一下。"
                    checking -> "正在确认「$serviceName」是否生效。"
                    repair -> "开关已打开。试试关闭「$serviceName」后重新开启。"
                    !direct && guide.scrollHint != null -> guide.scrollHint
                    else -> "开启「$serviceName」"
                },
                color = OpalColors.Muted, fontSize = 16.sp, lineHeight = 23.sp
            )
            Spacer(Modifier.height(18.dp))
            if (ready || checking) {
                WaveHero(Modifier.fillMaxWidth().height(184.dp))
            } else {
                AccessWalkthrough(guide, serviceName, direct, resumed && !help)
            }
            Spacer(Modifier.height(14.dp))
            Text("通过无障碍服务识别已选应用和视频号页面，按规则暂停。不采集输入或聊天内容，可随时关闭。",
                style = MaterialTheme.typography.bodyMedium, color = OpalColors.Muted)
            Spacer(Modifier.height(18.dp))
            OpalPrimaryButton(
                text = when {
                    status == ProtectionStatus.NO_APPS -> "选择应用"
                    ready -> if (hasBack) "返回" else "进入概览"
                    checking -> "正在检测…"
                    repair -> "检查服务"
                    direct -> "去开启「$serviceName」"
                    else -> "去开启保护"
                },
                enabled = !checking && !launched,
                onClick = {
                    when {
                        status == ProtectionStatus.NO_APPS -> onChooseApps()
                        ready -> leave()
                        else -> openService()
                    }
                }
            )
            if (ready) {
                OpalGhostButton("管理无障碍服务", { openService() })
            } else {
                OpalGhostButton("稍后设置", leave)
            }
            OpalGhostButton(if (ready) "查看开启步骤" else "找不到入口？", { help = true })
            Spacer(Modifier.height(6.dp))
            OpalCard(contentPadding = 0.dp) {
                OpalListRow(
                    title = "后台运行与可选权限",
                    subtitle = "服务经常断开时再检查",
                    modifier = Modifier.padding(horizontal = 16.dp),
                    onClick = { advanced = !advanced },
                    trailing = {
                        Text(if (advanced) "收起" else "展开", color = OpalColors.Lime,
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                )
            }
            if (advanced) {
                Spacer(Modifier.height(10.dp))
                BackgroundHelp()
                Spacer(Modifier.height(OpalDimens.CardGap))
                OptionalPermissions()
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (help) {
        AccessHelp(guide, serviceName, onList = { help = false; openService(listOnly = true) },
            onInfo = { help = false; context.openSettings(SettingsPage.APP_INFO) },
            dismiss = { help = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccessHelp(
    guide: AccessGuide,
    service: String,
    onList: () -> Unit,
    onInfo: () -> Unit,
    dismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = dismiss, containerColor = OpalColors.Panel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = OpalDimens.PageH)) {
            NightTitle("找到「$service」", fontSize = 26.sp)
            Spacer(Modifier.height(10.dp))
            Text(guide.alternative, color = OpalColors.Muted)
            Spacer(Modifier.height(14.dp))
            AccessWalkthrough(guide, service, direct = false, running = true)
            Spacer(Modifier.height(16.dp))
            OpalPrimaryButton("打开无障碍列表", onList)
            if (Build.VERSION.SDK_INT >= 33) {
                Spacer(Modifier.height(16.dp))
                Text("提示「受限设置」？", color = OpalColors.Text, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(5.dp))
                Text("仅在信任安装来源时，才考虑在应用信息右上角菜单中允许受限设置。之后回到这里再开启。", color = OpalColors.Muted,
                    style = MaterialTheme.typography.bodyMedium)
                OpalGhostButton("查看应用信息", onInfo)
            }
            OpalGhostButton("关闭", dismiss)
            Spacer(Modifier.height(16.dp))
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
    val profile = BackgroundProfile.current
    OpalCard(contentPadding = 0.dp) {
        SettingItem(profile.title, profile.hint, "去核对") {
            context.openSettings(SettingsPage.APP_INFO)
        }
        OpalDivider(Modifier.padding(horizontal = 16.dp))
        SettingItem(
            title = "电池优化",
            explanation = when (exempt) {
                true -> "已忽略。若保护中断，请检查无障碍服务。"
                false -> "服务常断开时，可检查 breathe 的电池限制。"
                null -> "可在系统设置中查看电池限制。"
            },
            action = if (exempt == true) null else "去设置"
        ) { context.openSettings(SettingsPage.BATTERY) }
    }
}

/** Keep the action below the explanation when a trailing button would crowd the text. */
@Composable
private fun SettingItem(title: String, explanation: String, action: String?, onClick: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (action != null && maxWidth < with(LocalDensity.current) { 254.sp.toDp() }) {
            Column(Modifier.padding(vertical = 14.dp)) {
                Text(title, color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(explanation, color = OpalColors.Muted, fontSize = 13.sp, lineHeight = 19.sp)
                Spacer(Modifier.height(10.dp))
                OpalSmallButton(action, onClick, Modifier.fillMaxWidth())
            }
        } else {
            OpalListRow(title = title, subtitle = explanation, trailing = {
                if (action != null) {
                    Spacer(Modifier.size(10.dp))
                    OpalSmallButton(action, onClick)
                }
            })
        }
    }
}

@Composable
private fun OptionalPermissions() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    OpalCard(contentPadding = 0.dp) {
        OpalListRow(
            title = "可选权限",
            subtitle = "基础暂停无需开启",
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
                context.openSettings(SettingsPage.USAGE)
            }
            OptionalRow("悬浮窗", overlay, "旧版遮罩在其他应用上层显示") {
                context.openSettings(SettingsPage.APP_OVERLAY)
            }
        }
    }
}

@Composable
private fun OptionalRow(title: String, granted: Boolean?, purpose: String, onManage: () -> Unit) {
    OpalDivider(Modifier.padding(horizontal = 16.dp))
    val status = when (granted) {
        true -> "已开启"
        false -> "未开启"
        null -> "状态未知"
    }
    SettingItem(title, "$status · $purpose", "管理", onManage)
}

private fun Context.openSettings(target: SettingsPage) {
    val opened = OpalPermissions.open(this, target)
    if (opened == target) return
    val instruction = when {
        opened == null -> "请在系统设置中手动检查 breathe 权限"
        target == SettingsPage.ACCESSIBILITY -> "请搜索「无障碍」，找到「breathe 拦截」"
        target == SettingsPage.BATTERY -> "请查看 breathe 的电池设置"
        target == SettingsPage.APP_OVERLAY -> "请在悬浮窗设置中找到 breathe"
        target == SettingsPage.USAGE -> "请搜索「使用情况访问」"
        else -> "请在应用管理中找到 breathe"
    }
    Toast.makeText(this, instruction, Toast.LENGTH_LONG).show()
}
