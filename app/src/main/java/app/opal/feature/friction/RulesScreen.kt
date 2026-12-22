package app.opal.feature.friction

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.*
import app.opal.core.model.FrictionMode
import app.opal.feature.intervention.PreviewActivity

@Composable
fun RulesScreen(onAddApps: () -> Unit, onOpenFriction: () -> Unit) {
    val state by AppGraph.repository.state.collectAsState()
    val context = LocalContext.current
    val apps = state.apps.filter { it.enabled }
    val mode = when (state.settings.defaultFriction) {
        FrictionMode.BREATHING -> "呼吸引导"
        FrictionMode.WAIT_10S -> "等待 10 秒"
        FrictionMode.WRITE_REASON -> "写下理由"
    }
    OpalBackground {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = OpalDimens.PageH, vertical = 20.dp).opalEnter()) {
            Text("拦截", style = MaterialTheme.typography.headlineMedium, color = OpalColors.Text)
            Spacer(Modifier.height(18.dp))
            OpalRuleCard(onClick = onAddApps) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (apps.isEmpty()) "选择要暂停的应用" else "已选 " + apps.size + " 个应用",
                        color = OpalColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f))
                    Text("管理应用 ›", color = OpalColors.Ice, fontSize = 13.sp)
                }
                Spacer(Modifier.height(16.dp))
                if (apps.isEmpty()) {
                    Text("先从一个容易分心的应用开始。", color = OpalColors.Muted, fontSize = 13.sp)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        apps.take(5).forEachIndexed { i, app -> AppIcon(app.packageName, app.label, 34.dp, i) }
                        if (apps.size > 5) Text("+" + (apps.size - 5), color = OpalColors.Muted)
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            OpalCard(contentPadding = 0.dp) {
                OpalListRow("暂停方式", mode, Modifier.padding(horizontal = 16.dp), onOpenFriction) {
                    Text("更改 ›", color = OpalColors.Ice, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            OpalCard {
                Text("体验一次暂停", color = OpalColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text("用时钟演示已保存的方式，不会打开应用或计入统计。",
                    color = OpalColors.Muted, fontSize = 13.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(16.dp))
                OpalPrimaryButton("预览暂停页", onClick = { PreviewActivity.start(context) })
            }
        }
    }
}
