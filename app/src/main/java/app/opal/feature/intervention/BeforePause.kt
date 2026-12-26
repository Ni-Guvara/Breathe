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
import androidx.compose.ui.platform.LocalDensity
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

/** Every new pause reads the current rule. Resuming its duration step must not replay it. */
internal fun preludeForPause(app: ManagedApp?, kind: BlockKind, stage: Int): Prelude {
    if (!kind.allowsPrelude(stage) || app?.enabled != true) return Prelude()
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
    redirecting: Boolean = false,
    redirectError: Boolean = false,
    onRedirect: (String) -> Unit = {},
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
    var passed by rememberSaveable(packageName, kind, initialStage, rule) { mutableStateOf(false) }
    var leaving by remember(packageName) { mutableStateOf(false) }
    val offer = rule.mode == PreludeMode.REDIRECT
    val destination = remember(rule.target, offer) {
        // Package queries can briefly fail while the system is switching apps.
        // The launch path must still resolve and validate the actual component on every tap.
        if (offer) AppGraph.catalog.labelOf(rule.target) ?: "目标应用" else null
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
    if (offer && !canRedirect(packageName, rule.target, state.apps)) {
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
            val compact = available < 424.dp
            val padding = if (compact) 10.dp else 18.dp
            val titleSize = if (compact) 36.sp else 43.sp
            val aboveWave = if (compact) 8.dp else 12.dp
            val belowWave = if (compact) 12.dp else 18.dp
            // Give the route icons and labels space before sizing the decorative wave.
            val routeSpace = padding * 2 + aboveWave + belowWave + RouteIconBlockHeight + 10.dp +
                with(LocalDensity.current) { (titleSize * 1.22f).toDp() + 24.sp.toDp() }
            val heroHeight = minOf(maxWidth * .70f, available * .52f, available - routeSpace)
                .coerceIn(76.dp, 294.dp)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = available)
                    .padding(vertical = padding)
            ) {
                Spacer(Modifier.weight(1f))
                if (offer) {
                    NightTitle("切换频道？", fontSize = titleSize)
                    Spacer(Modifier.height(aboveWave))
                    WaveHero(Modifier.fillMaxWidth().height(heroHeight))
                    Spacer(Modifier.height(belowWave))
                    RouteRibbon(app, compact = compact, targetLabel = destination)
                } else {
                    val message = rule.displayMessage
                    val standard = message == DEFAULT_PRELUDE_MESSAGE
                    val size = when {
                        message.length > 40 -> 24
                        message.length > 16 -> 30
                        compact -> 34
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
                        AppIcon(app.packageName, app.protectionLabel, 30.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(app.protectionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = OpalColors.Muted)
                    }
                }
                Spacer(Modifier.weight(2f))
            }
        }
        val exitLabel = if (preview) "退出预览" else "返回桌面"
        if (redirectError && offer) {
            Text("未能打开，可重试或返回桌面", textAlign = TextAlign.Center, color = OpalColors.Coral,
                fontSize = 14.sp, modifier = Modifier.padding(bottom = 10.dp))
        }
        val primaryLabel = when {
            !offer -> exitLabel
            redirecting -> "正在打开…"
            else -> "去 $destination"
        }
        OpalPrimaryButton(primaryLabel, enabled = !redirecting, showArrow = offer && !redirecting, onClick = {
            if (!leaving && !passed && !redirecting) {
                if (!offer || preview) {
                    if (offer) Toast.makeText(context, "仅预览，未打开应用", Toast.LENGTH_SHORT).show()
                    exit()
                } else onRedirect(rule.target)
            }
        })
        if (offer) {
            Spacer(Modifier.height(7.dp))
            OpalSmallButton(exitLabel, onClick = { exit() }, modifier = Modifier.fillMaxWidth(),
                fontSize = OpalType.Button)
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickableNoRipple(!redirecting) {
            if (!leaving && !passed && !redirecting) passed = true
        }.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(if (offer) "继续打开" else "继续打开 ${app.protectionLabel}",
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false), color = OpalColors.Text,
                fontWeight = FontWeight.Bold, fontSize = 16.sp)
            if (!offer) {
                val gate = when (app.friction) {
                    FrictionMode.BREATHING -> "先呼吸"
                    FrictionMode.WAIT_10S -> "先等待"
                    FrictionMode.WRITE_REASON -> "先写理由"
                }
                Text(" · $gate", color = OpalColors.Muted, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
