package app.opal.feature.addapps

import androidx.compose.runtime.rememberUpdatedState
import android.widget.Toast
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import app.opal.core.design.opalEnter
import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AddAppsScreen(onDone: () -> Unit) {
    val state by AppGraph.repository.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var removeTarget by remember { mutableStateOf<ManagedApp?>(null) }
    var saving by remember { mutableStateOf(false) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var loadFailed by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf<List<InstalledApp>?>(null) }

    LaunchedEffect(retry) {
        loadFailed = false
        try {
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
    val pending = remember(selected, byPackage, managed) {
        pendingPackages(selected, byPackage.keys, managed).map { byPackage.getValue(it) }
    }
    // A stable footer can outlive the first selection. Snapshot the current chips at click time.
    val latestPending by rememberUpdatedState(pending)
    val matches = remember(state.apps, query) {
        state.apps.filter { matchesApp(query, it.label, it.packageName) }
    }
    val groups = remember(installed, managed, query) {
        installed.orEmpty().filter {
            it.packageName !in managed && matchesApp(query, it.label, it.packageName)
        }.groupBy(::categoryOf).toList().sortedBy { it.first == "其他" }
    }

    fun toggle(pkg: String) {
        if (saving) return
        selected = toggleSelection(selected, pkg)
        if (selected.isEmpty()) reviewing = false
    }

    fun save() {
        val batch = latestPending
        if (saving || batch.isEmpty()) return
        saving = true
        focus.clearFocus()
        scope.launch {
            try {
                AppGraph.repository.upsertApps(batch.map {
                    ManagedApp(it.packageName, it.label, friction = state.settings.defaultFriction)
                })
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
    OpalBackground {
        BoxWithConstraints(Modifier.fillMaxSize().opalEnter()) {
            // The parent supplies the space remaining above the IME and system navigation.
            val compact = maxHeight < 400.dp
            val inlineFooter = maxHeight < 260.dp || maxWidth > 560.dp
            val landscape = maxWidth > 500.dp && maxHeight < 220.dp
            val inset = if (compact) 12.dp else OpalDimens.PageH
            Column(Modifier.fillMaxSize().padding(horizontal = inset)) {
                if (!compact) {
                    Spacer(Modifier.height(20.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("管理应用", style = MaterialTheme.typography.headlineMedium,
                            color = OpalColors.Text, modifier = Modifier.weight(1f))
                        OpalSmallButton(text = "返回", onClick = onDone)
                    }
                    Spacer(Modifier.height(14.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchField(query, { query = it }, Modifier.weight(1f))
                    if (landscape && pending.isNotEmpty()) {
                        ConfirmSelection(pending.size, saving, { save() }, Modifier.fillMaxWidth(.32f))
                    }
                    if (compact) OpalSmallButton(text = "返回", onClick = onDone)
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
                                    ManagedRow(app) {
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
                                    AppRow(app, app.packageName in selected) { toggle(app.packageName) }
                                }
                            }
                        }
                    }
                    if (landscape && pending.isNotEmpty()) {
                        PendingChips(pending, ::toggle, { reviewing = true }, Modifier.fillMaxWidth(.42f))
                    }
                }

                if (!landscape && pending.isNotEmpty()) {
                    if (inlineFooter) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PendingChips(pending, ::toggle, { reviewing = true }, Modifier.weight(1f))
                            ConfirmSelection(pending.size, saving, { save() }, Modifier.weight(1f))
                        }
                    } else {
                        PendingChips(pending, ::toggle, { reviewing = true }, Modifier.fillMaxWidth())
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(app.label, Modifier.weight(1f), color = OpalColors.Text)
                            TextButton(onClick = { toggle(app.packageName) }) {
                                Text("移除", color = OpalColors.Ice)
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
                Text("解除后打开 ${target.label} 就不会再出现暂停页，历史统计仍会保留。",
                    color = OpalColors.Muted)
            },
            confirmButton = {
                TextButton(onClick = {
                    removeTarget = null
                    scope.launch { AppGraph.repository.removeApp(target.packageName) }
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
private fun SearchField(query: String, onChange: (String) -> Unit, modifier: Modifier) {
    val focus = LocalFocusManager.current
    Row(
        modifier.clip(RoundedCornerShape(OpalDimens.SearchRadius))
            .background(OpalColors.SearchField).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Search, null, tint = OpalColors.Quiet, modifier = Modifier.size(20.dp))
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = OpalColors.Text, fontSize = 15.sp),
            cursorBrush = SolidColor(OpalColors.Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.weight(1f).semantics { contentDescription = "搜索应用" },
            decorationBox = { inner ->
                Box(Modifier.fillMaxWidth().heightIn(min = OpalDimens.SearchHeight)
                    .padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("搜索应用", color = OpalColors.Quiet,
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
    apps: List<InstalledApp>,
    onRemove: (String) -> Unit,
    onReview: () -> Unit,
    modifier: Modifier
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(apps, key = { it.packageName }) { app ->
                Row(
                    Modifier.heightIn(min = OpalDimens.TouchMin)
                        .clickable(role = Role.Button, onClickLabel = "取消选择") { onRemove(app.packageName) }
                        .background(OpalColors.PanelRaised, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(app.label, color = OpalColors.Ice, fontSize = 13.sp,
                        modifier = Modifier.widthIn(max = 136.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Outlined.Close, null, tint = OpalColors.Ice, modifier = Modifier.size(15.dp))
                }
            }
        }
        if (apps.size > 1) {
            TextButton(onClick = onReview) {
                Text("查看全部", color = OpalColors.Accent, fontSize = 13.sp)
            }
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
        Box(
            Modifier
                .width(3.dp)
                .height(12.dp)
                .background(OpalColors.Accent, RoundedCornerShape(2.dp))
        )
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            color = OpalColors.Text,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun AppRow(app: InstalledApp, selected: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(app.packageName, app.label, 29.dp, app.label.hashCode())
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text("每次打开前提醒", color = OpalColors.Muted, fontSize = 12.sp)
        }
        Box(
            Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (selected) OpalColors.Accent else OpalColors.PanelRaised)
                .border(
                    1.dp,
                    if (selected) OpalColors.Accent else OpalColors.Stroke,
                    RoundedCornerShape(9.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Text("✓", modifier = Modifier.clearAndSetSemantics {}, color = OpalColors.PrimaryInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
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
private fun ManagedRow(app: ManagedApp, onRemove: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(app.packageName, app.label, 29.dp, app.label.hashCode())
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(frictionLabel(app.friction), color = OpalColors.Muted, fontSize = 11.sp)
        }
        OpalSmallButton(text = "解除", onClick = onRemove)
    }
}

private fun frictionLabel(mode: FrictionMode): String = when (mode) {
    FrictionMode.BREATHING -> "每次打开前呼吸"
    FrictionMode.WAIT_10S -> "每次打开前等待 10 秒"
    FrictionMode.WRITE_REASON -> "每次打开前写下理由"
}
