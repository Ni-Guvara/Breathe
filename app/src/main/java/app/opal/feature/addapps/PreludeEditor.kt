package app.opal.feature.addapps

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.outlined.PauseCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.core.data.InstalledApp
import app.opal.core.design.AppIcon
import app.opal.core.design.OpalBackground
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.RouteRibbon
import app.opal.core.design.NightTitle
import app.opal.core.design.WaveMark
import app.opal.core.design.opalEnter
import app.opal.core.model.DEFAULT_PRELUDE_MESSAGE
import app.opal.core.model.FrictionMode
import app.opal.core.model.MAX_PRELUDE_MESSAGE_LENGTH
import app.opal.core.model.ManagedApp
import app.opal.core.model.Prelude
import app.opal.core.model.PreludeMode
import app.opal.core.model.WECHAT_PACKAGE
import app.opal.feature.intervention.PreviewActivity

@Composable
internal fun PreludeEditor(
    source: ManagedApp,
    pending: Boolean,
    graph: List<ManagedApp>,
    installed: List<InstalledApp>?,
    loadFailed: Boolean,
    retry: () -> Unit,
    saving: Boolean,
    onBack: () -> Unit,
    onSave: (Prelude, Boolean) -> Unit
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val pkg = source.packageName
    var channelsOnly by rememberSaveable(pkg) { mutableStateOf(source.channelsOnly) }
    var mode by rememberSaveable(pkg) { mutableStateOf(source.prelude.mode) }
    var target by rememberSaveable(pkg) { mutableStateOf(source.prelude.target) }
    var message by rememberSaveable(pkg) { mutableStateOf(source.prelude.message) }
    var choosing by rememberSaveable(pkg) { mutableStateOf(false) }
    val candidates = remember(pkg, graph, installed) {
        redirectChoices(pkg, installed.orEmpty(), graph)
    }
    val available = !loadFailed && candidates.any { it.packageName == target }
    val draft = Prelude(mode, target = target, message = message).normalized()
    val sample = source.copy(prelude = draft, channelsOnly = channelsOnly)
    val canApply = !saving && (mode != PreludeMode.REDIRECT || available)

    fun leave() {
        if (saving) return
        focus.clearFocus()
        if (choosing) choosing = false else onBack()
    }
    BackHandler { leave() }

    OpalBackground {
        if (choosing) {
            DestinationPicker(source, installed, candidates, loadFailed, retry,
                onBack = { leave() },
                onPick = {
                    focus.clearFocus()
                    target = it
                    mode = PreludeMode.REDIRECT
                    choosing = false
                })
        } else {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val scroll = rememberScrollState()
                // In landscape an IME can leave less space than the field and sticky footer.
                val compact = maxHeight < 220.dp
                Column(Modifier.fillMaxSize().padding(horizontal = OpalDimens.PageH).opalEnter()
                    .then(if (compact) Modifier.verticalScroll(scroll) else Modifier)) {
                    Column(
                        Modifier.fillMaxWidth()
                            .then(if (compact) Modifier else Modifier.weight(1f).verticalScroll(scroll))
                            .padding(vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            NightTitle(if (pkg == WECHAT_PACKAGE) "保护设置" else "打开前", Modifier.weight(1f))
                            OpalSmallButton("返回", onClick = { leave() })
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(pkg, source.label, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(source.label, color = OpalColors.Text, fontSize = 20.sp,
                                fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        if (pkg == WECHAT_PACKAGE) {
                            WeChatScope(channelsOnly, !saving) {
                                focus.clearFocus()
                                channelsOnly = it
                            }
                        }
                        PreludeChoices(mode) { next ->
                            focus.clearFocus()
                            if (next == PreludeMode.REDIRECT && !available) choosing = true
                            else mode = next
                        }
                        when (mode) {
                            PreludeMode.NONE -> OpalCard {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    WaveMark(Modifier.size(72.dp, 56.dp))
                                    Spacer(Modifier.width(14.dp))
                                    Text(when (source.friction) {
                                        FrictionMode.BREATHING -> "深呼吸，再决定。"
                                        FrictionMode.WAIT_10S -> "稍等片刻，再决定。"
                                        FrictionMode.WRITE_REASON -> "写下理由，再决定。"
                                    }, color = OpalColors.Text,
                                        fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            PreludeMode.MESSAGE -> NoteEditor(message) { message = it }
                            PreludeMode.REDIRECT -> OpalCard {
                                when {
                                    available -> RouteRibbon(sample)
                                    loadFailed -> OpalSmallButton("读取应用失败，点此重试", retry)
                                    installed == null -> Text("正在读取应用…", color = OpalColors.Muted)
                                    installed.any { it.packageName == target } ->
                                        Text("原跳转会形成循环，请重选", color = OpalColors.Coral)
                                    else -> Text("目标已不可用，请重选", color = OpalColors.Coral)
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (available) Text("不换就照常暂停", color = OpalColors.Muted,
                                        fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    OpalSmallButton("更换目标", onClick = { choosing = true }, accent = true)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TextButton(enabled = canApply, onClick = {
                            focus.clearFocus()
                            PreviewActivity.start(context, sample = sample)
                        }) {
                            Text("预览", color = if (canApply) OpalColors.Ice else OpalColors.Quiet,
                                fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        OpalPrimaryButton(
                            text = if (pending) "完成" else "保存",
                            modifier = Modifier.weight(1f),
                            enabled = canApply,
                            onClick = { focus.clearFocus(); onSave(draft, channelsOnly) }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
internal fun WeChatScope(
    channelsOnly: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    select: (Boolean) -> Unit
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().selectableGroup().clip(RoundedCornerShape(15.dp))
            .background(OpalColors.PanelRaised).padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (channels in listOf(true, false)) {
                val selected = channels == channelsOnly
                Box(Modifier.weight(1f).heightIn(min = OpalDimens.TouchMin)
                    .clip(RoundedCornerShape(12.dp))
                    .then(if (selected) Modifier.background(OpalColors.Lime) else Modifier)
                    .selectable(selected, enabled = enabled, role = Role.RadioButton) { select(channels) }
                    .padding(horizontal = 6.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text(if (channels) "仅视频号" else "整个微信",
                        color = if (selected) OpalColors.PrimaryInk else OpalColors.Text,
                        fontWeight = FontWeight.Bold, fontSize = 15.sp, textAlign = TextAlign.Center)
                }
            }
        }
        Text(if (channelsOnly) "进入视频号时暂停，聊天照常。" else "打开微信时暂停。",
            color = OpalColors.Muted, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun PreludeChoices(mode: PreludeMode, select: (PreludeMode) -> Unit) {
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for (item in PreludeMode.entries) {
            val active = mode == item
            val ink = if (active) OpalColors.PrimaryInk else OpalColors.Muted
            val (icon, label) = when (item) {
                PreludeMode.NONE -> Icons.Outlined.PauseCircleOutline to "照常暂停"
                PreludeMode.REDIRECT -> Icons.AutoMirrored.Outlined.AltRoute to "换个应用"
                PreludeMode.MESSAGE -> Icons.AutoMirrored.Outlined.StickyNote2 to "给自己留言"
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(OpalDimens.OptionRadius))
                    .background(if (active) OpalColors.Lime else OpalColors.Panel)
                    .selectable(active, role = Role.RadioButton, onClick = { select(item) })
                    .padding(horizontal = 4.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(25.dp), tint = ink)
                Spacer(Modifier.height(8.dp))
                Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun NoteEditor(message: String, update: (String) -> Unit) {
    OpalCard {
        Row(Modifier.fillMaxWidth().heightIn(min = OpalDimens.TouchMin),
            verticalAlignment = Alignment.CenterVertically) {
            Text("打开时显示", modifier = Modifier.weight(1f), color = OpalColors.Muted, fontSize = 14.sp)
            if (message.isNotEmpty()) {
                TextButton(onClick = { update("") }) {
                    Text("恢复默认", fontSize = 13.sp, color = OpalColors.Ice)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        BasicTextField(
            value = message,
            onValueChange = {
                val clipped = it.take(MAX_PRELUDE_MESSAGE_LENGTH)
                update(if (clipped.lastOrNull()?.isHighSurrogate() == true) clipped.dropLast(1) else clipped)
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "输入留言" },
            maxLines = 5,
            textStyle = TextStyle(fontSize = 23.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold,
                color = OpalColors.Text),
            cursorBrush = SolidColor(OpalColors.Accent),
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = 98.dp)) {
                    if (message.isBlank()) Text(DEFAULT_PRELUDE_MESSAGE, fontSize = 23.sp,
                        lineHeight = 31.sp, fontWeight = FontWeight.Black, color = OpalColors.Pink)
                    inner()
                }
            }
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("留空用默认留言", color = OpalColors.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text("${message.length} / $MAX_PRELUDE_MESSAGE_LENGTH", fontSize = 12.sp, color = OpalColors.Muted)
        }
    }
}

@Composable
private fun DestinationPicker(
    source: ManagedApp,
    installed: List<InstalledApp>?,
    candidates: List<InstalledApp>,
    loadFailed: Boolean,
    retry: () -> Unit,
    onBack: () -> Unit,
    onPick: (String) -> Unit
) {
    var query by rememberSaveable(source.packageName) { mutableStateOf("") }
    val filtered = remember(query, candidates) {
        candidates.filter { matchesApp(query, it.label, it.packageName) }
    }
    val scroll = rememberLazyListState()
    LaunchedEffect(query) { scroll.scrollToItem(0) }
    BoxWithConstraints(Modifier.fillMaxSize().opalEnter()) {
        val compact = maxHeight < 330.dp
        Column(Modifier.fillMaxSize().padding(horizontal = OpalDimens.PageH)) {
            if (!compact) {
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NightTitle("换到哪里？", Modifier.weight(1f), fontSize = 32.sp)
                    OpalSmallButton("返回", onClick = onBack)
                }
                Spacer(Modifier.height(16.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SearchField(query, { query = it }, Modifier.weight(1f), hint = "搜索目标应用")
                if (compact) {
                    Spacer(Modifier.width(8.dp))
                    OpalSmallButton("返回", onClick = onBack)
                }
            }
            LazyColumn(Modifier.weight(1f), state = scroll, contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    loadFailed -> item { OpalSmallButton("无法读取，重试", onClick = retry) }
                    installed == null -> item { Text("正在读取应用…", color = OpalColors.Muted) }
                    filtered.isEmpty() -> item {
                        val hint = when {
                            query.isBlank() -> "没有可用的目标"
                            matchesApp(query, source.label, source.packageName) -> "不能跳到自己"
                            installed.any { matchesApp(query, it.label, it.packageName) } -> "此选择会形成循环"
                            else -> "未找到相关应用"
                        }
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(hint, modifier = Modifier.padding(vertical = 12.dp),
                                color = OpalColors.Muted, fontSize = 15.sp)
                            if (query.isNotEmpty()) OpalSmallButton("清空搜索", onClick = { query = "" })
                        }
                    }
                    else -> items(filtered, key = { it.packageName }) { app ->
                        OpalCard(contentPadding = 0.dp) {
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(role = Role.Button, onClickLabel = "设为目标") { onPick(app.packageName) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIcon(app.packageName, app.label, 35.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(app.label, color = OpalColors.Text, fontWeight = FontWeight.SemiBold,
                                    fontSize = 16.sp, modifier = Modifier.weight(1f), maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                                Text("›", color = OpalColors.Ice, fontSize = 22.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
