package app.opal.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Opal / Ion tokens — single source of truth.
 *
 * Source of truth: `one-sec-ui-interactive.html` + `opal-refined.css` (.phone.opal scope).
 * Palette is a deep navy canvas with ONE electric-blue accent; depth comes from value
 * and hairlines, never from shadows.
 */
object OpalColors {
    // canvas
    val Base = Color(0xFF111827)
    val Panel = Color(0xFF1B273B)
    val PanelTranslucent = Color(0xCC1B273B)
    val PanelRaised = Color(0xFF293B60)
    val SearchField = Color(0xFF1B2C46)

    // type
    val Text = Color(0xFFF0F4FF)
    val Muted = Color(0xFFAEBBD0)
    val Quiet = Color(0xFF9BAAC4)

    // accent family
    val Accent = Color(0xFF8EAFFF)
    val Ice = Color(0xFFC6D8FF)

    // hairlines & tracks (all "stroke: #b9ccff18" family)
    val Stroke = Color(0x18B9CCFF)
    val StrokeSoft = Color(0x0FB9CCFF)
    val Track = Color(0x24AACBD6)
    val Tick = Color(0x55BBD7DE)

    // glows (background + hero)
    val GlowA = Color(0x1B809BFF)
    val GlowB = Color(0x0A6388FF)
    val HeroGlow = Color(0x1088AAFF)

    // gradients
    val PrimaryStart = Color(0xFFB5CBFF)
    val PrimaryEnd = Color(0xFF86A8FF)
    val PrimaryInk = Color(0xFF13264E)
    val RuleStart = Color(0xFF263957)
    val RuleEnd = Color(0xFF1E2E49)
    val BarTop = Color(0xFF8EAFFF)
    val BarBottom = Color(0xFF4D69A3)

    // app icon tints (from .appicon.red/.green/.black/.purple)
    val IconRedBg = Color(0xFF3C3139)
    val IconRedFg = Color(0xFFEFB9BF)
    val IconGreenBg = Color(0xFF2B3A56)
    val IconGreenFg = Color(0xFFC4D6FF)
    val IconBlackBg = Color(0xFF2C3A42)
    val IconBlackFg = Color(0xFFD3E1E6)
    val IconPurpleBg = Color(0xFF3E3D51)
    val IconPurpleFg = Color(0xFFD1CBEA)

    // status
    val Coral = Color(0xFFFFB4A8)
    val Amber = Color(0xFFF5E27A)
}

object OpalDimens {
    /** `.opal .page{padding:22px 24px 28px}` */
    val PageH = 24.dp
    val PageTop = 22.dp
    val PageBottom = 28.dp

    val CardRadius = 22.dp
    val CardPadding = 18.dp
    val CardGap = 10.dp
    val SectionGap = 25.dp
    val SectionHeadGap = 12.dp

    val TouchMin = 48.dp
    val PrimaryHeight = 54.dp
    val PrimaryRadius = 18.dp
    val SmallButtonHeight = 48.dp
    val SmallButtonRadius = 14.dp
    val OptionRadius = 18.dp
    val OptionHeight = 78.dp
    val SearchHeight = 50.dp
    val SearchRadius = 16.dp
    val PermissionRadius = 20.dp

    val BottomBarHeight = 69.dp
    val BottomBarInset = 14.dp
    val BottomBarRadius = 23.dp
    val RingSize = 211.dp
    val RingStroke = 6.dp
    val BreathSize = 280.dp
}

object OpalType {
    val Title = 27.sp        // .opal .title
    val TitleTracking = -0.035f
    val Body = 13.sp         // .opal .sub
    val BodyLarge = 16.sp
    val Micro = 11.sp        // .opal .micro
    val MicroTracking = 0.07f
    val Number = 40.sp       // .opal .number
    val NumberTracking = -0.055f
    val StatValue = 19.sp
    val SectionTitle = 14.sp
    val Button = 15.sp
}

object OpalMotion {
    const val EnterMs = 320
    const val PressMs = 160
    const val CountMs = 650
    const val BreathMs = 10_000
}
