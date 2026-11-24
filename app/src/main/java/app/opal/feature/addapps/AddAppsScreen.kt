package app.opal.feature.addapps

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.data.InstalledApp
import app.opal.core.design.AppIcon
import app.opal.core.design.OpalBackground
import app.opal.core.design.opalEnter
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalDimens
import app.opal.core.design.OpalPrimaryButton
import app.opal.core.design.OpalSmallButton
import app.opal.core.design.clickableNoRipple
import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import kotlinx.coroutines.launch

@Composable
fun AddAppsScreen(onDone: () -> Unit) {
    val state by AppGraph.repository.state.collectAsState()
    val installed = remember { AppGraph.catalog.launcherApps() }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var removeTarget by remember { mutableStateOf<ManagedApp?>(null) }
    val scope = rememberCoroutineScope()

    val managedPkgs = state.apps.map { it.packageName }.toSet()
    val filtered = installed.filter {
        query.isBlank() || it.label.contains(query, ignoreCase = true) ||
            it.packageName.contains(query, ignoreCase = true)
    }
    val groups = filtered
        .filterNot { it.packageName in managedPkgs }
        .groupBy { categoryOf(it) }
        .toList()
        .sortedBy { it.first }

    fun save() {
        scope.launch {
            AppGraph.repository.upsertApps(
                selected.map { pkg ->
                    ManagedApp(
                        packageName = pkg,
                        label = AppGraph.catalog.labelOf(pkg) ?: pkg,
                        friction = state.settings.defaultFriction
                    )
                }
            )
            onDone()
        }
    }

    OpalBackground {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = OpalDimens.PageH)
                .opalEnter()
        ) {
            Spacer(Modifier.height(26.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("拦截管理", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
                Spacer(Modifier.weight(1f))
                OpalSmallButton(text = "返回", onClick = onDone)
            }

            Spacer(Modifier.height(18.dp))

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(OpalDimens.SearchHeight)
                    .clip(RoundedCornerShape(OpalDimens.SearchRadius))
                    .background(OpalColors.SearchField)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text("搜索应用", color = OpalColors.Quiet, fontSize = 14.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    textStyle = TextStyle(color = OpalColors.Text, fontSize = 14.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(OpalColors.Accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(15.dp))
            Text(
                "选择你想在打开前暂停一下的应用。",
                color = OpalColors.Muted,
                fontSize = 12.sp
            )

            LazyColumn(Modifier.weight(1f)) {
                if (state.apps.isNotEmpty()) {
                    item { CategoryHeader("已保护 ${state.apps.size} 个应用") }
                    item {
                        OpalCard(contentPadding = 0.dp) {
                            state.apps.forEachIndexed { index, app ->
                                ManagedRow(
                                    app = app,
                                    onRemove = { removeTarget = app }
                                )
                                if (index != state.apps.lastIndex) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .padding(horizontal = 16.dp)
                                            .background(OpalColors.Stroke)
                                    )
                                }
                            }
                        }
                    }
                }

                groups.forEach { (category, apps) ->
                    item { CategoryHeader(category) }
                    item {
                        OpalCard(contentPadding = 0.dp) {
                            apps.forEachIndexed { index, app ->
                                AppRow(
                                    app = app,
                                    selected = app.packageName in selected,
                                    onToggle = {
                                        selected = if (app.packageName in selected) {
                                            selected - app.packageName
                                        } else {
                                            selected + app.packageName
                                        }
                                    }
                                )
                                if (index != apps.lastIndex) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height(1.dp)
                                            .padding(horizontal = 16.dp)
                                            .background(OpalColors.Stroke)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (selected.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                OpalPrimaryButton(
                    text = "添加 ${selected.size} 个应用",
                    enabled = true,
                    onClick = { save() }
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    removeTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { removeTarget = null },
            title = { Text("解除管理？", color = OpalColors.Text) },
            text = {
                Text(
                    "解除后打开 ${target.label} 就不会再出现暂停页，历史统计仍会保留。",
                    color = OpalColors.Muted
                )
            },
            confirmButton = {
                Text(
                    "解除",
                    color = OpalColors.Coral,
                    modifier = Modifier
                        .clickableNoRipple(true) {
                            scope.launch {
                                AppGraph.repository.removeApp(target.packageName)
                            }
                            removeTarget = null
                        }
                        .padding(12.dp)
                )
            },
            dismissButton = {
                Text(
                    "取消",
                    color = OpalColors.Muted,
                    modifier = Modifier
                        .clickableNoRipple(true) { removeTarget = null }
                        .padding(12.dp)
                )
            },
            containerColor = OpalColors.Panel,
            titleContentColor = OpalColors.Text,
            textContentColor = OpalColors.Muted
        )
    }
}

@Composable
private fun CategoryHeader(title: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, bottom = 8.dp),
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
        Spacer(Modifier.width(8.dp))
        Text("·", color = OpalColors.Quiet, fontSize = 12.sp)
    }
}

@Composable
private fun AppRow(app: InstalledApp, selected: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickableNoRipple(true, onToggle)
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
                Text("✓", color = OpalColors.PrimaryInk, fontSize = 14.sp, fontWeight = FontWeight.Bold)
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
            p.contains("weibo") || p.contains("douban") -> "娱乐"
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
