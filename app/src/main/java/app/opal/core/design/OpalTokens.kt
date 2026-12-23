package app.opal.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A paper canvas, one solar orange and dark ink for controls and small text. */
object OpalColors {
    val Base = Color(0xFFFFF5DF)
    val Panel = Color(0xFFFFFCF4)
    val PanelTranslucent = Panel
    val PanelRaised = Color(0xFFFFDCBC)
    val SearchField = Color(0xFFFFE9C8)

    val Text = Color(0xFF201B17)
    val Muted = Color(0xFF635143)
    val Quiet = Color(0xFF745D4C)
    val Sun = Color(0xFFFF542D)
    val Gold = Color(0xFFF9B61D)
    val Accent = Color(0xFFA53212)
    val Ice = Color(0xFF8C2F12)
    val Coral = Color(0xFFA32718)
    val Amber = Color(0xFF875100)
    val Stroke = Color(0x30724922)
    val StrokeSoft = Color(0x12724922)
    val Track = Color(0x33724922)
    val Tick = Color(0x906E4521)
    val HeroGlow = Color(0x22F9B61D)
    val PrimaryStart = Text
    val PrimaryEnd = Text
    val PrimaryInk = Panel
    val RuleStart = Color(0xFFFFDF85)
    val RuleEnd = RuleStart
    val BarTop = Sun
    val BarBottom = Sun

    val IconRedBg = PanelRaised
    val IconRedFg = Accent
    val IconGreenBg = Color(0xFFDCEAB0)
    val IconGreenFg = Color(0xFF31451F)
    val IconBlackBg = Text
    val IconBlackFg = Base
    val IconPurpleBg = RuleStart
    val IconPurpleFg = Text
}

object OpalDimens {
    val PageH = 22.dp
    val PageTop = 22.dp
    val PageBottom = 28.dp

    val CardRadius = 26.dp
    val CardPadding = 18.dp
    val CardGap = 10.dp
    val SectionGap = 25.dp
    val SectionHeadGap = 12.dp

    val TouchMin = 48.dp
    val PrimaryHeight = 56.dp
    val PrimaryRadius = 32.dp
    val SmallButtonHeight = 48.dp
    val SmallButtonRadius = 26.dp
    val OptionRadius = 18.dp
    val OptionHeight = 78.dp
    val SearchHeight = 50.dp
    val SearchRadius = 16.dp
    val PermissionRadius = 20.dp

    val BottomBarHeight = 64.dp
    val BottomBarInset = 14.dp
    val BottomBarRadius = 32.dp
    val RingSize = 211.dp
    val RingStroke = 6.dp
    val BreathSize = 280.dp
}

object OpalType {
    val Title = 31.sp
    val TitleTracking = -0.035f
    val Body = 15.sp
    val BodyLarge = 16.sp
    val Micro = 12.sp
    val MicroTracking = 0.07f
    val Number = 40.sp
    val NumberTracking = -0.055f
    val StatValue = 19.sp
    val SectionTitle = 16.sp
    val Button = 17.sp
}

object OpalMotion {
    const val EnterMs = 320
    const val PressMs = 160
    const val CountMs = 650
    const val BreathMs = 10_000
}
