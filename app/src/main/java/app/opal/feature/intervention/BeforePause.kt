package app.opal.feature.intervention

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.opal.AppGraph
import app.opal.core.design.*
import app.opal.core.model.*

/** Only first opens may offer an alternative. A deadline or hard block always takes priority. */
internal fun preludeForPause(app: ManagedApp?, kind: BlockKind, stage: Int): Prelude {
    if (kind != BlockKind.INTERVENTION || stage != 0 || app?.enabled != true) return Prelude()
    return app.prelude
}

@Composable
internal fun PauseFlow(
    packageName: String,
    kind: BlockKind,
    durationMs: Int,
    initialStage: Int = 0,
    preview: Boolean = false,
    previewMode: FrictionMode? = null,
    fromSettings: Boolean = false,
    sample: ManagedApp? = null,
    onRedirect: (String) -> Boolean = { false },
    onEnter: (Int) -> Unit,
    onLeave: () -> Unit
) {
    val ready by AppGraph.repository.ready.collectAsState()
    val failed by AppGraph.repository.loadFailed.collectAsState()
    if (failed) {
        BackHandler { onLeave() }
        Column(Modifier.fillMaxSize().background(OpalColors.Base).systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            WaveMark()
            Text("保护设置读取失败，请重新打开 breathe", color = OpalColors.Text,
                textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 22.dp))
            OpalPrimaryButton(if (preview) "退出预览" else "返回桌面", onLeave)
        }
        return
    }
    if (!ready) {
        BackHandler { onLeave() }
        Box(Modifier.fillMaxSize().background(OpalColors.Base), contentAlignment = Alignment.Center) {
            WaveMark()
        }
        return
    }
    val context = LocalContext.current
    val state by AppGraph.repository.state.collectAsState()
    val app = sample ?: state.apps.firstOrNull { it.packageName == packageName }
    val rule = preludeForPause(app, kind, initialStage)
    var passed by rememberSaveable(packageName, kind, initialStage) { mutableStateOf(false) }
    var leaving by remember(packageName) { mutableStateOf(false) }
    val offer = rule.mode == PreludeMode.REDIRECT
    val destination = remember(rule.target, offer) {
        if (offer && AppGraph.catalog.canLaunch(rule.target)) AppGraph.catalog.labelOf(rule.target) else null
    }
    fun fallBack() {
        passed = true
        Toast.makeText(context, "暂时无法跳转，继续暂停", Toast.LENGTH_SHORT).show()
    }
    // The timer and the reason field do not exist until this decision has been made.
    if (passed || app == null || rule.mode == PreludeMode.NONE) {
        InterventionScreen(
            packageName = packageName, kind = kind, durationMs = durationMs,
            initialStage = initialStage, preview = preview, previewMode = sample?.friction ?: previewMode,
            fromSettings = fromSettings, sampleLabel = sample?.label, afterChoice = passed, onEnter = onEnter, onLeave = onLeave
        )
        return
    }
    if (offer && (destination == null || !canRedirect(packageName, rule.target, state.apps))) {
        LaunchedEffect(rule) { fallBack() }
        BackHandler { onLeave() }
        return
    }

    fun exit() {
        if (!leaving && !passed) {
            leaving = true
            onLeave()
        }
    }

    BackHandler { exit() }
    Column(
        Modifier.fillMaxSize().background(OpalColors.Base).systemBarsPadding()
            .displayCutoutPadding().padding(horizontal = OpalDimens.PageH),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Wordmark()
            Text(if (preview) "预览" else if (offer) "打开前" else "给自己的话",
                color = OpalColors.Lime, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val available = maxHeight
            val heroHeight = (maxWidth * .70f).coerceAtMost(available * .52f).coerceIn(134.dp, 294.dp)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = available)
                    .padding(vertical = 18.dp)
            ) {
                Spacer(Modifier.weight(1f))
                if (offer) {
                    NightTitle("切换频道？", fontSize = 43.sp)
                    Spacer(Modifier.height(12.dp))
                    WaveHero(Modifier.fillMaxWidth().height(heroHeight), arrow = true)
                    Spacer(Modifier.height(18.dp))
                    RouteRibbon(app)
                } else {
                    val message = rule.displayMessage
                    val standard = message == DEFAULT_PRELUDE_MESSAGE
                    val size = when {
                        message.length > 40 -> 24
                        message.length > 16 -> 30
                        else -> 40
                    }
                    if (message.length <= 16) {
                        NightTitle(if (standard) message.replace("！", "！\n").trimEnd() else message,
                            fontSize = size.sp)
                    } else {
                        Text(message, Modifier.semantics { heading() }, color = OpalColors.Text,
                            fontWeight = FontWeight.Bold, fontSize = size.sp, lineHeight = (size * 1.38f).sp)
                    }
                    Spacer(Modifier.height(16.dp))
                    WaveHero(Modifier.fillMaxWidth().height(if (message.length > 24) 112.dp else heroHeight * .80f))
                    Spacer(Modifier.height(16.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app.packageName, app.label, 30.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = OpalColors.Muted)
                    }
                }
                Spacer(Modifier.weight(2f))
            }
        }
        val exitLabel = if (preview) "退出预览" else "返回桌面"
        OpalPrimaryButton(if (offer) "去 $destination" else exitLabel, showArrow = offer, onClick = {
            if (!leaving && !passed) {
                if (!offer || preview) {
                    if (offer) Toast.makeText(context, "仅预览，未打开应用", Toast.LENGTH_SHORT).show()
                    exit()
                } else {
                    leaving = true
                    if (!onRedirect(rule.target)) {
                        leaving = false
                        fallBack()
                    }
                }
            }
        })
        val gate = when (app.friction) {
            FrictionMode.BREATHING -> "先呼吸"
            FrictionMode.WAIT_10S -> "先等待"
            FrictionMode.WRITE_REASON -> "先写理由"
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickableNoRipple {
            if (!leaving && !passed) passed = true
        }.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text("继续打开 ${app.label}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false), color = OpalColors.Text,
                fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(" · $gate", color = OpalColors.Muted, fontSize = 14.sp)
        }
        if (offer) OpalGhostButton(exitLabel, onClick = { exit() })
        Spacer(Modifier.height(12.dp))
    }
}
