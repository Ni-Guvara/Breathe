package app.opal.feature.addapps

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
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
import app.opal.core.design.opalEnter
import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import app.opal.core.model.Prelude
import app.opal.core.model.PreludeMode
import app.opal.core.model.WECHAT_PACKAGE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val draftsSaver = listSaver<Map<String, Prelude>, String>(
    save = { drafts -> drafts.flatMap { (pkg, p) -> listOf(pkg, p.mode.name, p.target, p.message) } },
    restore = { values ->
        values.chunked(4).associate { (pkg, mode, target, text) ->
            pkg to Prelude(PreludeMode.valueOf(mode), target = target, message = text)
        }
    }
)

@Composable
fun AddAppsScreen(onDone: () -> Unit, editPackage: String? = null) {
    val state by AppGraph.repository.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var drafts by rememberSaveable(stateSaver = draftsSaver) {
        mutableStateOf(emptyMap<String, Prelude>())
    }
    // Only newly selected WeChat defaults to Channels. Existing apps retain their saved scope.
    var weChatChannelsOnly by rememberSaveable { mutableStateOf(true) }
    var editing by rememberSaveable(editPackage) { mutableStateOf(editPackage) }
    var removeTarget by remember { mutableStateOf<ManagedApp?>(null) }
    var saving by remember { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var loadFailed by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf<List<InstalledApp>?>(null) }

    LaunchedEffect(retry) {
        loadFailed = false
        try {
            AppGraph.repository.awaitReady()
            installed = withContext(Dispatchers.IO) { AppGraph.catalog.launcherApps() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        }
    }

    val byPackage = remember(installed) { installed.orEmpty().associateBy { it.packageName } }
    val managed = remember(state.apps) { state.apps.map { it.packageName }.toSet() }
    // The review list and the saved payload must always use the same unfiltered snapshot.
    val pending = remember(selected, byPackage, managed, drafts, state.settings.defaultFriction, weChatChannelsOnly) {
        pendingApps(selected, byPackage, managed, drafts, state.settings.defaultFriction, weChatChannelsOnly)
    }
    val pendingByPackage = remember(pending) { pending.associateBy { it.packageName } }
    val graph = remember(state.apps, pending) { state.apps + pending }
    // A stable footer can outlive the first selection. Snapshot the current chips at click time.
    val latestPending by rememberUpdatedState(pending)
    val matches = remember(state.apps, query) {
        state.apps.filter { matchesProtection(query, it.label, it.packageName) }
    }
    val groups = remember(installed, managed, query) {
        installed.orEmpty().filter {
            it.packageName !in managed && matchesProtection(query, it.label, it.packageName)
        }.groupBy(::categoryOf).toList().sortedBy { it.first == "其他" }
    }

    fun edit(pkg: String) {
        if (saving) return
        focus.clearFocus()
        reviewing = false
        editing = pkg
    }

    fun toggle(pkg: String) {
        if (saving) return
        if (pkg !in selected && !canRestoreDraft(pkg, drafts[pkg], byPackage.keys, graph)) {
            // Keep the invalid draft out of the batch until a replacement is confirmed.
            edit(pkg)
            return
        }
        selected = toggleSelection(selected, pkg)
        if (selected.isEmpty()) reviewing = false
    }

    fun save() {
        val batch = latestPending
        if (saving || batch.isEmpty()) return
        batch.firstOrNull { !canRestoreDraft(it.packageName, it.prelude, byPackage.keys, graph) }?.let {
            edit(it.packageName)
            return
        }
        saving = true
        focus.clearFocus()
        scope.launch {
            try {
                AppGraph.repository.upsertApps(batch)
            } catch (_: IllegalArgumentException) {
                saving = false
                retry++
                Toast.makeText(context, "目标不可用或会循环，请重选", Toast.LENGTH_SHORT).show()
                return@launch
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                saving = false
                Toast.makeText(context, "添加失败，请重试", Toast.LENGTH_SHORT).show()
                return@launch
            }
            onDone()
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(query) { listState.scrollToItem(0) }

    fun openPending() {
        val only = latestPending.singleOrNull()
        if (only != null) edit(only.packageName) else {
            focus.clearFocus()
            reviewing = true
        }
    }

    val pkg = editing
    if (pkg != null) {
        val app = graph.firstOrNull { it.packageName == pkg }
            ?: if (pkg in drafts) pendingApps(
                listOf(pkg), byPackage, managed, drafts, state.settings.defaultFriction, weChatChannelsOnly
            ).singleOrNull() else null
        val isPending = pkg !in managed
        fun closeEditor() {
            focus.clearFocus()
            if (editPackage != null) onDone() else editing = null
        }
        if (app == null) {
            // Restoring an editor can precede both repository and launcher data.
            if (installed == null) {
                BackHandler { closeEditor() }
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
                    if (loadFailed) {
                        OpalSmallButton("读取应用失败，点此重试", { retry++ })
                        OpalSmallButton("返回", { closeEditor() })
                    } else {
                        Text("正在读取应用…", color = OpalColors.Muted)
                    }
                }
            } else {
                LaunchedEffect(pkg) {
                    Toast.makeText(context, "应用不可用", Toast.LENGTH_SHORT).show()
                    closeEditor()
                }
            }
        } else {
            PreludeEditor(
                source = app,
                pending = isPending,
                graph = graph,
                installed = installed,
                loadFailed = loadFailed,
                retry = { retry++ },
                saving = saving,
                onBack = { closeEditor() },
                onSave = { prelude, channelsOnly ->
                    if (!saving) {
                        if (isPending) {
                            if (pkg == WECHAT_PACKAGE) weChatChannelsOnly = channelsOnly
                            drafts = if (prelude.mode == PreludeMode.NONE) drafts - pkg
                                else drafts + (pkg to prelude)
                            if (pkg !in selected) selected = selected + pkg
                            closeEditor()
                        } else {
                            saving = true
                            scope.launch {
                                try {
                                    AppGraph.repository.setPrelude(pkg, prelude,
                                        channelsOnly.takeIf { pkg == WECHAT_PACKAGE })
                                    closeEditor()
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: IllegalArgumentException) {
                                    retry++
                                    Toast.makeText(context, "目标不可用或会循环，请重选", Toast.LENGTH_SHORT).show()
                                } catch (_: Exception) {
                                    Toast.makeText(context, "保存失败，请重试", Toast.LENGTH_SHORT).show()
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    }
                }
            )
        }
        return
    }
    BackHandler(enabled = saving) { /* Batch is being applied. */ }
    OpalBackground {
        BoxWithConstraints(Modifier.fillMaxSize().opalEnter()) {
            // The parent supplies the space remaining above the IME and system navigation.
            val compact = maxHeight < 400.dp
            val inlineFooter = (maxHeight < 260.dp && maxWidth > 470.dp) || maxWidth > 560.dp
            val landscape = maxWidth > 500.dp && maxHeight < 220.dp
            val inset = if (compact) 12.dp else OpalDimens.PageH
            Column(Modifier.fillMaxSize().padding(horizontal = inset)) {
                if (!compact) {
                    Spacer(Modifier.height(20.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        NightTitle("管理应用", Modifier.weight(1f))
                        OpalSmallButton(text = "返回", onClick = { if (!saving) onDone() })
                    }
                    Spacer(Modifier.height(14.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchField(query, { query = it }, Modifier.weight(1f))
                    if (landscape && pending.isNotEmpty()) {
                        ConfirmSelection(pending.size, saving, { save() }, Modifier.fillMaxWidth(.32f))
                    }
                    if (compact) OpalSmallButton(text = "返回", onClick = { if (!saving) onDone() })
                }

                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        contentPadding = PaddingValues(vertical = 6.dp)
                    ) {
                        if (matches.isNotEmpty()) {
                            item { CategoryHeader("已管理 · ${matches.size}") }
                            items(matches, key = { it.packageName }) { app ->
                                OpalCard(contentPadding = 0.dp) {
                                    ManagedRow(app, onEdit = { edit(app.packageName) }) {
                                        focus.clearFocus()
                                        removeTarget = app
                                    }
                                }
                            }
                        }
                        when {
                            loadFailed -> item {
                                OpalSmallButton("读取应用失败，点此重试", { retry++ })
                            }
                            installed == null -> item {
                                Text("正在读取应用…", Modifier.padding(16.dp), color = OpalColors.Muted)
                            }
                            matches.isEmpty() && groups.isEmpty() -> item {
                                Column(Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("未找到相关应用", color = OpalColors.Text, fontSize = 16.sp)
                                    if (query.isNotEmpty()) {
                                        OpalSmallButton("清空搜索", { query = "" }, accent = true)
                                    }
                                }
                            }
                        }
                        groups.forEach { (category, apps) ->
                            item { CategoryHeader(category) }
                            items(apps, key = { it.packageName }) { app ->
                                OpalCard(contentPadding = 0.dp) {
                                    val draft = pendingByPackage[app.packageName]
                                    AppRow(app, draft, onEdit = { edit(app.packageName) }, onToggle = {
                                        if (!saving && app.packageName == WECHAT_PACKAGE && draft == null) {
                                            focus.clearFocus()
                                            // Keep the two choices visible when the footer appears.
                                            listState.layoutInfo.visibleItemsInfo.firstOrNull {
                                                it.key == WECHAT_PACKAGE
                                            }?.let { row -> scope.launch { listState.scrollToItem(row.index) } }
                                        }
                                        toggle(app.packageName)
                                    })
                                    if (app.packageName == WECHAT_PACKAGE && draft != null) {
                                        WeChatScope(draft.channelsOnly, !saving,
                                            Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                                            weChatChannelsOnly = it
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (landscape && pending.isNotEmpty()) {
                        PendingChips(pending, ::edit, ::toggle, { openPending() }, Modifier.fillMaxWidth(.42f))
                    }
                }

                if (!landscape && pending.isNotEmpty()) {
                    if (inlineFooter) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PendingChips(pending, ::edit, ::toggle, { openPending() }, Modifier.weight(1f))
                            ConfirmSelection(pending.size, saving, { save() }, Modifier.weight(1f))
                        }
                    } else {
                        PendingChips(pending, ::edit, ::toggle, { openPending() }, Modifier.fillMaxWidth())
                        Spacer(Modifier.height(6.dp))
                        ConfirmSelection(pending.size, saving, { save() })
                    }
                }
                Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
            }
        }
    }

    if (reviewing && pending.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { reviewing = false },
            title = { Text("待添加 · ${pending.size}", color = OpalColors.Text) },
            text = {
                LazyColumn {
                    items(pending, key = { it.packageName }) { app ->
                        Column {
                            val route = app.prelude.mode == PreludeMode.REDIRECT
                            if (route) RouteRibbon(app)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    if (route) {
                                        Text("换个应用", color = OpalColors.Muted, fontSize = 13.sp)
                                    } else {
                                        Text(app.protectionLabel, color = OpalColors.Text,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        if (app.prelude.mode == PreludeMode.MESSAGE) {
                                            Text("先看留言", color = OpalColors.Muted, fontSize = 13.sp)
                                        }
                                    }
                                }
                                TextButton(onClick = { edit(app.packageName) },
                                    modifier = Modifier.semantics { contentDescription = app.protectionLabel + "打开前" }) {
                                    Text("打开前", color = OpalColors.Ice)
                                }
                                IconButton(onClick = { toggle(app.packageName) }) {
                                    Icon(Icons.Outlined.Close, "移除" + app.protectionLabel, tint = OpalColors.Muted)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { reviewing = false }) { Text("完成", color = OpalColors.Accent) }
            },
            containerColor = OpalColors.Panel
        )
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("解除管理？", color = OpalColors.Text) },
            text = {
                Text("解除 ${target.protectionLabel} 的保护，保留历史记录。",
                    color = OpalColors.Muted)
            },
            confirmButton = {
                TextButton(onClick = {
                    removeTarget = null
                    scope.launch {
                        try {
                            AppGraph.repository.removeApp(target.packageName)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            Toast.makeText(context, "解除失败，请重试", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) { Text("解除", color = OpalColors.Coral) }
            },
            dismissButton = {
                TextButton(onClick = { removeTarget = null }) { Text("取消", color = OpalColors.Muted) }
            },
            containerColor = OpalColors.Panel
        )
    }
}

@Composable
internal fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier,
                         hint: String = "搜索应用") {
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(OpalDimens.SearchRadius)
    Row(
        modifier.clip(shape)
            .background(OpalColors.SearchField)
            .border(1.dp, if (focused) OpalColors.Lime else OpalColors.Stroke, shape)
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Search, null, tint = if (focused) OpalColors.Lime else OpalColors.Muted,
            modifier = Modifier.size(20.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = OpalColors.Text, fontSize = 15.sp),
            cursorBrush = SolidColor(OpalColors.Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = hint },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = OpalDimens.SearchHeight)
                    .padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text(hint, color = OpalColors.Quiet,
                        fontSize = 14.sp, maxLines = 1, modifier = Modifier.clearAndSetSemantics {})
                    inner()
                }
            }
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onChange("") }) {
                Icon(Icons.Outlined.Close, "清除关键词", tint = OpalColors.Ice, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ConfirmSelection(count: Int, saving: Boolean, onSave: () -> Unit, modifier: Modifier = Modifier) {
    OpalPrimaryButton(
        text = if (saving) "正在添加…" else "添加 $count 个应用",
        onClick = onSave,
        modifier = modifier,
        enabled = !saving
    )
}

@Composable
private fun PendingChips(
    apps: List<ManagedApp>,
    onEdit: (String) -> Unit,
    onRemove: (String) -> Unit,
    onReview: () -> Unit,
    modifier: Modifier
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(apps, key = { it.packageName }) { app ->
                Row(
                    Modifier.clip(RoundedCornerShape(11.dp)).background(OpalColors.PanelRaised),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.sizeIn(minHeight = OpalDimens.TouchMin, minWidth = OpalDimens.TouchMin)
                            .clickable(role = Role.Button, onClickLabel = "编辑打开前") {
                                onEdit(app.packageName)
                            }
                            .padding(start = 14.dp, end = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(app.protectionLabel, color = OpalColors.Ice, fontSize = 13.sp,
                            modifier = Modifier.widthIn(max = 130.dp), maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { onRemove(app.packageName) },
                        modifier = Modifier.size(OpalDimens.TouchMin)) {
                        Icon(Icons.Outlined.Close, "取消选择" + app.protectionLabel,
                            tint = OpalColors.Ice, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        TextButton(onClick = onReview) {
            Text(if (apps.size == 1) "打开前" else "查看全部", color = OpalColors.Ice,
                fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CategoryHeader(title: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(3.dp, 8.dp).background(OpalColors.Violet))
            Box(Modifier.size(3.dp, 15.dp).background(OpalColors.Pink))
            Box(Modifier.size(3.dp, 11.dp).background(OpalColors.Violet))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            color = OpalColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun AppRow(app: InstalledApp, draft: ManagedApp?, onEdit: () -> Unit, onToggle: () -> Unit) {
    val selected = draft != null
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 14.dp, vertical = if (selected) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(app.packageName, app.label, 35.dp, app.label.hashCode())
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, color = OpalColors.Text, fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!selected && app.packageName == WECHAT_PACKAGE) {
                Text("可单独保护视频号", color = OpalColors.IconPurpleFg, fontSize = 13.sp)
            }
        }
        if (draft != null) {
            TextButton(onClick = onEdit,
                modifier = Modifier.semantics { contentDescription = app.label + "打开前" }) {
                Text(if (draft.prelude.mode == PreludeMode.NONE) "打开前" else "编辑",
                    color = OpalColors.Ice, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.width(6.dp))
        val shape = RoundedCornerShape(7.dp)
        Box(
            Modifier.size(26.dp).clip(shape)
                .background(if (selected) OpalColors.Lime else OpalColors.PanelRaised)
                .border(1.dp, if (selected) OpalColors.Lime else OpalColors.Quiet, shape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Icons.Outlined.Check, contentDescription = null,
                modifier = Modifier.size(20.dp), tint = OpalColors.PrimaryInk)
        }
    }
    if (draft?.prelude?.mode == PreludeMode.REDIRECT) {
        RouteRibbon(draft, modifier = Modifier.clickable(role = Role.Button, onClickLabel = "编辑跳转", onClick = onEdit)
            .padding(horizontal = 14.dp, vertical = 8.dp))
    } else if (draft?.prelude?.mode == PreludeMode.MESSAGE) {
        Text("先看留言", color = OpalColors.Muted, fontSize = 12.sp,
            modifier = Modifier.padding(start = 61.dp, bottom = 12.dp))
    }
}

private fun categoryOf(app: InstalledApp): String {
    val p = app.packageName
    return when {
        p.contains("tencent.mm") || p.contains("whatsapp") || p.contains("telegram") ||
            p.contains("instagram") || p.contains("twitter") || p.contains("weibo") ||
            p.contains("soul") || p.contains("xingin") -> "社交"
        p.contains("douyin") || p.contains("aweme") || p.contains("kuaishou") ||
            p.contains("bili") -> "短视频"
        p.contains("news") || p.contains("zhihu") || p.contains("toutiao") ||
            p.contains("douban") -> "娱乐"
        p.contains("chrome") || p.contains("browser") || p.contains("microsoft") ||
            p.contains("wps") || p.contains("office") -> "工具"
        else -> "其他"
    }
}

@Composable
private fun ManagedRow(app: ManagedApp, onEdit: () -> Unit, onRemove: () -> Unit) {
    val redirect = app.prelude.mode == PreludeMode.REDIRECT
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button,
        onClickLabel = "编辑" + app.protectionLabel, onClick = onEdit).padding(horizontal = 14.dp, vertical = 8.dp)) {
        if (redirect) RouteRibbon(app)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!redirect) {
                AppIcon(app.packageName, app.label, 35.dp, app.label.hashCode())
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                if (!redirect) Text(app.protectionLabel, color = OpalColors.Text, fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    when (app.prelude.mode) {
                        PreludeMode.REDIRECT -> "换个应用"
                        PreludeMode.MESSAGE -> "先看留言"
                        PreludeMode.NONE -> when (app.friction) {
                            FrictionMode.BREATHING -> "呼吸"
                            FrictionMode.WAIT_10S -> "等待"
                            FrictionMode.WRITE_REASON -> "写下理由"
                        }
                    }, color = OpalColors.Muted, fontSize = 13.sp
                )
            }
            TextButton(onClick = onEdit,
                modifier = Modifier.semantics { contentDescription = "编辑" + app.protectionLabel }) {
                Text("编辑", color = OpalColors.Ice, fontSize = 14.sp)
            }
            TextButton(onClick = onRemove,
                modifier = Modifier.semantics { contentDescription = "解除" + app.protectionLabel }) {
                Text("解除", color = OpalColors.Muted, fontSize = 14.sp)
            }
        }
    }
}
