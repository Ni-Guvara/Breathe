package app.opal.core.design

import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun OpalBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(modifier.fillMaxSize().background(OpalColors.Base)) {
        content()
    }
}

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
    }
}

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
            .background(Brush.linearGradient(listOf(OpalColors.RuleStart, OpalColors.RuleEnd)))
            .then(if (onClick != null) Modifier.clickableNoRipple(true, onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        content = content
    )
}

@Composable
fun OpalPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showArrow: Boolean = false
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = OpalDimens.PrimaryHeight)
            .clip(RoundedCornerShape(OpalDimens.PrimaryRadius))
            .background(if (enabled) OpalColors.Lime else OpalColors.StrokeSoft)
            .clickableNoRipple(enabled, onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val ink = if (enabled) OpalColors.PrimaryInk else OpalColors.Quiet
            Text(
                text = text,
                color = ink,
                fontSize = OpalType.Button,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false),
                fontWeight = FontWeight.Bold
            )
            if (showArrow) {
                Spacer(Modifier.width(9.dp))
                Canvas(Modifier.size(14.dp)) {
                    val a = size.width * .13f
                    val b = size.width - a
                    val tip = Offset(b, a)
                    drawLine(ink, Offset(a, b), tip, 2.dp.toPx())
                    drawLine(ink, Offset(a, a), Offset(size.width, a), 2.dp.toPx())
                    drawLine(ink, tip, Offset(b, b), 2.dp.toPx())
                }
            }
        }
    }
}

@Composable
fun OpalSmallButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    Box(
        modifier = modifier
            .heightIn(min = OpalDimens.SmallButtonHeight)
            .clip(RoundedCornerShape(OpalDimens.SmallButtonRadius))
            .background(if (accent) OpalColors.Lime else OpalColors.PanelRaised)
            .clickableNoRipple(true, onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (accent) OpalColors.PrimaryInk else OpalColors.Text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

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
            color = if (enabled) OpalColors.Text else OpalColors.Quiet,
            fontWeight = if (enabled) FontWeight.SemiBold else FontWeight.Normal,
            fontSize = 15.sp
        )
    }
}

@Composable
fun OpalChip(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = OpalColors.Accent
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.09f))
            .padding(horizontal = 11.dp, vertical = 8.dp)
    ) {
        Text(text, color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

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
            fontWeight = FontWeight.SemiBold
        )
        when {
            action != null -> Text(
                text = "$action ›",
                color = OpalColors.Accent,
                fontSize = 13.sp,
                modifier = Modifier
                    .clickableNoRipple(onAction != null) { onAction?.invoke() }
                    .padding(vertical = 12.dp)
            )
            trailing != null -> Text(trailing, color = OpalColors.Quiet, fontSize = OpalType.Micro)
        }
    }
}

@Composable
fun OpalMicro(text: String, modifier: Modifier = Modifier, color: Color = OpalColors.Quiet) {
    Text(
        modifier = modifier,
        text = text,
        color = color,
        fontSize = OpalType.Micro,
        letterSpacing = 0.07.sp,
        lineHeight = 16.sp
    )
}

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
        Text(text, color = color, fontSize = 13.sp)
    }
}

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
            fontWeight = FontWeight.SemiBold,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
        )
    }
}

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
            fontWeight = FontWeight.SemiBold
        )
    }
}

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
            Text(label, color = OpalColors.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = OpalColors.Muted, fontSize = 13.sp)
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
            Text(title, color = OpalColors.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, color = OpalColors.Muted, fontSize = 13.sp)
            }
        }
        if (trailing != null) trailing()
    }
}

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
