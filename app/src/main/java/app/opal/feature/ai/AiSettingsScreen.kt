package app.opal.feature.ai

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.opal.AppGraph
import app.opal.core.design.OpalCard
import app.opal.core.design.OpalColors
import app.opal.core.design.OpalListRow
import app.opal.core.design.OpalSmallButton
import kotlinx.coroutines.launch

@Composable
internal fun LocalKeyRemoval() {
    var confirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    OpalCard(contentPadding = 0.dp) {
        OpalListRow("本机保存的 DeepSeek Key", "仅可移除本机副本", Modifier.padding(horizontal = 16.dp)) {
            OpalSmallButton("删除", onClick = { confirm = true })
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("删除本机保存的 Key？") },
            text = { Text("此操作只删除本机副本。如需撤销密钥，请前往 DeepSeek 管理。") },
            confirmButton = {
                OpalSmallButton("删除", onClick = {
                    confirm = false
                    scope.launch { AppGraph.repository.updateSettings { it.copy(aiApiKey = "") } }
                })
            },
            dismissButton = { OpalSmallButton("取消", onClick = { confirm = false }) },
            containerColor = OpalColors.Panel,
            titleContentColor = OpalColors.Text,
            textContentColor = OpalColors.Muted
        )
    }
}
