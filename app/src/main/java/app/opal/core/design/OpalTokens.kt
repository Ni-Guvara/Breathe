package app.opal.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Night radio. Lime identifies actions, violet and pink carry the wave. */
object OpalColors {
    val Base = Color(0xFF131019)
    val Panel = Color(0xFF211D2A)
    val PanelTranslucent = Panel
    val PanelRaised = Color(0xFF373046)
    val SearchField = Color(0xFF2D2739)
    val Text = Color(0xFFFFFBF9)
    val Muted = Color(0xFFD0C9DC)
    val Quiet = Color(0xFFB2A9C4)

    val Lime = Color(0xFFCCFF52)
    val Pink = Color(0xFFFF5893)
    val Violet = Color(0xFFA655FF)
    val Accent = Lime
    val Ice = Lime
    val Coral = Color(0xFFFF89A5)
    val Amber = Color(0xFFFFCF70)
    val Stroke = Color(0x38D6C7F0)
    val StrokeSoft = Color(0x1AD6C7F0)
    val Track = Color(0xFF40364E)
    val Tick = Color(0xFF9C8BB2)
    val PrimaryInk = Color(0xFF161518)
    val RuleStart = Color(0xFF2B213D)
    val RuleEnd = Color(0xFF231C30)

    val IconRedBg = Color(0xFF49253B)
    val IconRedFg = Color(0xFFFFBFD9)
    val IconGreenBg = Color(0xFF324028)
    val IconGreenFg = Lime
    val IconBlackBg = Text
    val IconBlackFg = Base
    val IconPurpleBg = Color(0xFF3A245D)
    val IconPurpleFg = Color(0xFFDEBBFF)
}

object OpalDimens {
    val PageH = 22.dp
    val PageTop = 22.dp
    val PageBottom = 28.dp

    val CardRadius = 18.dp
    val CardPadding = 18.dp
    val CardGap = 10.dp
    val SectionGap = 25.dp
    val SectionHeadGap = 12.dp

    val TouchMin = 48.dp
    val PrimaryHeight = 56.dp
    val PrimaryRadius = 14.dp
    val SmallButtonHeight = 48.dp
    val SmallButtonRadius = 12.dp
    val OptionRadius = 14.dp
    val OptionHeight = 78.dp
    val SearchHeight = 50.dp
    val SearchRadius = 14.dp
    val PermissionRadius = 14.dp

    val BottomBarHeight = 64.dp
    val BottomBarInset = 14.dp
    val BottomBarRadius = 18.dp
    val RingSize = 211.dp
    val RingStroke = 6.dp
    val BreathSize = 280.dp
}

object OpalType {
    val Title = 34.sp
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
