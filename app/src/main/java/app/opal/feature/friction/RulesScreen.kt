package app.opal.feature.friction

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.*
import app.opal.core.model.FrictionMode
import app.opal.core.model.ManagedApp
import app.opal.core.model.PreludeMode
import app.opal.feature.intervention.PreviewActivity

@Composable
fun RulesScreen(onAddApps: () -> Unit, onOpenFriction: () -> Unit, onEditApp: (String) -> Unit) {
    val state by AppGraph.repository.state.collectAsState()
    val context = LocalContext.current
    val apps = state.apps.filter { it.enabled }
    OpalBackground {
        LazyColumn(
            modifier = Modifier.fillMaxSize().opalEnter(),
            contentPadding = PaddingValues(horizontal = OpalDimens.PageH, vertical = OpalDimens.PageTop),
            verticalArrangement = Arrangement.spacedBy(OpalDimens.CardGap)
        ) {
            item {
                Text("拦截", modifier = Modifier.semantics { heading() }.padding(bottom = 6.dp),
                    color = OpalColors.Text, fontSize = 31.sp, lineHeight = 38.sp,
                    fontWeight = FontWeight.Black)
            }
            item {
                OpalRuleCard(onClick = onAddApps) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SunFace(modifier = Modifier.size(52.dp), wink = true)
                        Spacer(Modifier.width(12.dp))
                        Text(if (apps.isEmpty()) "选择应用" else "已选 ${apps.size} 个应用",
                            color = OpalColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Text("管理应用 ›", color = OpalColors.Text,
                            fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            item {
                OpalCard(contentPadding = 0.dp) {
                    OpalListRow("暂停方式", state.settings.defaultFriction.title(),
                        Modifier.padding(horizontal = 18.dp), onOpenFriction) {
                        Text("更改 ›", color = OpalColors.Ice,
                            fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (apps.isNotEmpty()) {
                item {
                    Text("打开前", color = OpalColors.Text, fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 10.dp).semantics { heading() })
                }
                items(apps, key = { it.packageName }) { app ->
                    ProtectedAppRule(
                        app,
                        onEdit = { onEditApp(app.packageName) },
                        onPreview = { PreviewActivity.start(context, sample = app) }
                    )
                }
            }
            item {
                OpalCard {
                    OpalPrimaryButton("预览暂停页", onClick = { PreviewActivity.start(context) })
                    Spacer(Modifier.height(8.dp))
                    Text("仅演示，不计入统计", fontSize = 13.sp, color = OpalColors.Muted,
                        modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
    }
}

@Composable
private fun ProtectedAppRule(app: ManagedApp, onEdit: () -> Unit, onPreview: () -> Unit) {
    OpalCard(contentPadding = 0.dp, onClick = onEdit) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
            val redirect = app.prelude.mode == PreludeMode.REDIRECT
            val note = app.prelude.mode == PreludeMode.MESSAGE
            if (redirect) RouteRibbon(source = app)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stackActions = !redirect && maxWidth < 114.dp + with(LocalDensity.current) { 122.sp.toDp() }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!redirect) {
                            AppIcon(app.packageName, app.label, 37.dp)
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(if (redirect) "换个应用" else app.label,
                                color = OpalColors.Text, fontWeight = FontWeight.Bold,
                                fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (!redirect && !note) {
                                Text(app.friction.title(), color = OpalColors.Muted, fontSize = 13.sp)
                            }
                        }
                        if (!stackActions) RuleActions(app.label, onEdit, onPreview)
                    }
                    if (note) {
                        Text("“${app.prelude.displayMessage.replace('\n', ' ')}”",
                            modifier = Modifier.fillMaxWidth().padding(top = 5.dp, bottom = 3.dp),
                            color = OpalColors.Ice, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (stackActions) {
                        Spacer(Modifier.height(6.dp))
                        Row(Modifier.align(Alignment.End)) { RuleActions(app.label, onEdit, onPreview) }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleActions(label: String, onEdit: () -> Unit, onPreview: () -> Unit) {
    TextButton(onClick = onPreview, modifier = Modifier.semantics { contentDescription = "预览" + label }) {
        Text("预览", color = OpalColors.Ice, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
    OpalSmallButton("编辑", onClick = onEdit,
        modifier = Modifier.semantics { contentDescription = "编辑" + label })
}

private fun FrictionMode.title(): String = when (this) {
    FrictionMode.BREATHING -> "呼吸引导"
    FrictionMode.WAIT_10S -> "等待 10 秒"
    FrictionMode.WRITE_REASON -> "写下理由"
}
