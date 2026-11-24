package app.opal.core.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Base canvas + the two large radial glows from `.phone.opal:before`. */
@Composable
fun OpalBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.fillMaxSize().background(OpalColors.Base)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.radialGradient(
                    colors = listOf(OpalColors.GlowA, Color.Transparent),
                    center = Offset(size.width * 0.9f, 0f),
                    radius = size.width * 1.1f
                )
            )
            drawRect(
                Brush.radialGradient(
                    colors = listOf(OpalColors.GlowB, Color.Transparent),
                    center = Offset(0f, size.height * 0.75f),
                    radius = size.width * 0.95f
                )
            )
        }
        content()
    }
}

/** `.card` — no border, radius 22, translucent panel, 18dp padding. */
@Composable
fun OpalCard(
    modifier: Modifier = Modifier,
    contentPadding: Dp = OpalDimens.CardPadding,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OpalDimens.CardRadius))
            .background(OpalColors.PanelTranslucent)
            .then(if (onClick != null) Modifier.clickableNoRipple(true, onClick) else Modifier)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(contentPadding),
            content = content
        )
        CardTopHighlight(Modifier.align(Alignment.TopCenter))
    }
}

/** `.rule-card` — the one gradient surface in the product. */
@Composable
fun OpalRuleCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(OpalDimens.CardRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(OpalColors.RuleStart, OpalColors.RuleEnd),
                    start = Offset.Zero,
                    end = Offset(900f, 320f)
                )
            )
            .border(1.dp, Color(0x12AFC7FF), RoundedCornerShape(OpalDimens.CardRadius))
            .then(if (onClick != null) Modifier.clickableNoRipple(true, onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        content = content
    )
}

/** `.primary` — 54dp pill with the ice→accent gradient and dark navy ink. */
@Composable
fun OpalPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(OpalDimens.PrimaryHeight)
            .clip(RoundedCornerShape(OpalDimens.PrimaryRadius))
            .background(
                if (enabled) {
                    Brush.linearGradient(
                        colors = listOf(OpalColors.PrimaryStart, OpalColors.PrimaryEnd),
                        start = Offset.Zero,
                        end = Offset(700f, 420f)
                    )
                } else {
                    Brush.linearGradient(listOf(OpalColors.StrokeSoft, OpalColors.StrokeSoft))
                }
            )
            .clickableNoRipple(enabled, onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) OpalColors.PrimaryInk else OpalColors.Quiet,
            fontSize = OpalType.Button,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** `.smallbtn` — quiet 48dp action used inside rows. */
@Composable
fun OpalSmallButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    Box(
        modifier = modifier
            .height(OpalDimens.SmallButtonHeight)
            .clip(RoundedCornerShape(OpalDimens.SmallButtonRadius))
            .background(Color(0x09B4D6DE))
            .clickableNoRipple(true, onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (accent) OpalColors.Accent else OpalColors.Text,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** `.ghost` — text-only exit. */
@Composable
fun OpalGhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(OpalDimens.SmallButtonRadius))
            .clickableNoRipple(enabled, onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) OpalColors.Muted else OpalColors.Quiet,
            fontSize = 14.sp
        )
    }
}

/** `.chip` — no border, 5% accent fill. */
@Composable
fun OpalChip(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = OpalColors.Accent
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(accent.copy(alpha = 0.05f))
            .padding(horizontal = 11.dp, vertical = 8.dp)
    ) {
        Text(text, color = accent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}

/** Section title (14sp / 550) with an optional text action on the right. */
@Composable
fun OpalSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null,
    trailing: String? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            color = OpalColors.Text,
            fontSize = OpalType.SectionTitle,
            fontWeight = FontWeight.Medium
        )
        when {
            action != null -> Text(
                text = "$action ›",
                color = OpalColors.Accent,
                fontSize = 12.sp,
                modifier = Modifier
                    .clickableNoRipple(onAction != null) { onAction?.invoke() }
                    .padding(vertical = 12.dp)
            )
            trailing != null -> Text(trailing, color = OpalColors.Quiet, fontSize = OpalType.Micro)
        }
    }
}

/** `.micro` — 11sp with 0.07em tracking. */
@Composable
fun OpalMicro(text: String, modifier: Modifier = Modifier, color: Color = OpalColors.Quiet) {
    Text(
        text = text,
        color = color,
        fontSize = OpalType.Micro,
        letterSpacing = 0.07.sp,
        lineHeight = 16.sp
    )
}

/** `.live-label` — accent dot + caption, used for the protection state. */
@Composable
fun OpalLiveLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = OpalColors.Accent
) {
    val pulse = rememberBreathAlpha()
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(5.dp)
                .graphicsLayer {
                    alpha = 0.55f + pulse * 0.45f
                    scaleX = 0.85f + pulse * 0.35f
                    scaleY = 0.85f + pulse * 0.35f
                }
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(7.dp))
        Text(text, color = color, fontSize = 11.sp)
    }
}

/** `.statline` — three figures separated by hairlines. */
@Composable
fun OpalStatLine(
    first: Pair<String, String>,
    second: Pair<String, String>,
    third: Pair<String, String>,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatCell(first.first, first.second, Modifier.weight(1f))
        Box(Modifier.width(1.dp).height(30.dp).background(OpalColors.Stroke))
        StatCell(second.first, second.second, Modifier.weight(1f))
        Box(Modifier.width(1.dp).height(30.dp).background(OpalColors.Stroke))
        StatCell(third.first, third.second, Modifier.weight(1f))
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 14.dp), horizontalAlignment = Alignment.Start) {
        Text(label, color = OpalColors.Quiet, fontSize = OpalType.Micro, letterSpacing = 0.07.sp)
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            color = OpalColors.Text,
            fontSize = OpalType.StatValue,
            fontWeight = FontWeight.Medium,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
        )
    }
}

/** `.appicon` — rounded 9–21dp tile with a tinted glyph. */
@Composable
fun OpalAppBadge(
    label: String,
    size: Dp = 29.dp,
    tintIndex: Int = 0
) {
    val bg: Color
    val fg: Color
    when (((tintIndex % 4) + 4) % 4) {
        0 -> { bg = OpalColors.IconRedBg; fg = OpalColors.IconRedFg }
        1 -> { bg = OpalColors.IconGreenBg; fg = OpalColors.IconGreenFg }
        2 -> { bg = OpalColors.IconBlackBg; fg = OpalColors.IconBlackFg }
        else -> { bg = OpalColors.IconPurpleBg; fg = OpalColors.IconPurpleFg }
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 3))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label.take(1),
            color = fg,
            fontSize = (size.value / 2.6f).sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/** `.activity-row` — bottom hairline, tabular duration on the right. */
@Composable
fun OpalActivityRow(
    packageName: String?,
    label: String,
    subtitle: String,
    trailing: String,
    tintIndex: Int = 0,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(packageName, label, 29.dp, tintIndex)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = OpalColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = OpalColors.Muted, fontSize = 12.sp)
        }
        Text(
            trailing,
            color = OpalColors.Muted,
            fontSize = 13.sp,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
        )
    }
}

@Composable
fun OpalDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(OpalColors.Stroke))
}

/** `.listrow` — 72dp min height, 14sp label, 12sp sub. */
@Composable
fun OpalListRow(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(72.dp)
            .then(if (onClick != null) Modifier.clickableNoRipple(true, onClick) else Modifier)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, color = OpalColors.Muted, fontSize = 12.sp)
            }
        }
        if (trailing != null) trailing()
    }
}

/** CSS `button:active{transform:scale(.97)}` for every tappable surface. */
@Composable
fun Modifier.clickableNoRipple(enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "press"
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = onClick
        )
}

/** `.page` padding container. */
@Composable
fun OpalPage(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = OpalDimens.PageH,
                end = OpalDimens.PageH,
                top = OpalDimens.PageTop,
                bottom = OpalDimens.PageBottom
            ),
        content = content
    )
}
