package app.opal.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp

private val OpalColorScheme = lightColorScheme(
    primary = OpalColors.Accent,
    onPrimary = OpalColors.PrimaryInk,
    secondary = OpalColors.Ice,
    onSecondary = OpalColors.Base,
    tertiary = OpalColors.Amber,
    onTertiary = OpalColors.Base,
    background = OpalColors.Base,
    onBackground = OpalColors.Text,
    surface = OpalColors.Panel,
    primaryContainer = OpalColors.RuleStart,
    onPrimaryContainer = OpalColors.Text,
    surfaceTint = OpalColors.Panel,
    onSurface = OpalColors.Text,
    surfaceVariant = OpalColors.PanelRaised,
    onSurfaceVariant = OpalColors.Muted,
    outline = OpalColors.Stroke,
    error = OpalColors.Coral,
    onError = OpalColors.Base
)

private fun opalTypography(): Typography {
    val sans = FontFamily.SansSerif
    return Typography(
        displayLarge = TextStyle(
            fontFamily = sans,
            fontWeight = FontWeight.Medium,
            fontSize = OpalType.Number,
            letterSpacing = OpalType.NumberTracking.em,
            lineHeight = 46.sp
        ),
        headlineMedium = TextStyle(
            fontFamily = sans,
            fontWeight = FontWeight.Black,
            fontSize = OpalType.Title,
            letterSpacing = OpalType.TitleTracking.em,
            lineHeight = 39.sp
        ),
        titleMedium = TextStyle(
            fontFamily = sans,
            fontWeight = FontWeight.Medium,
            fontSize = OpalType.BodyLarge,
            lineHeight = 24.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = sans,
            fontWeight = FontWeight.Normal,
            fontSize = OpalType.Body,
            lineHeight = 21.sp
        ),
        bodySmall = TextStyle(
            fontFamily = sans,
            fontWeight = FontWeight.Normal,
            fontSize = OpalType.Body,
            lineHeight = 21.sp
        ),
        labelSmall = TextStyle(
            fontFamily = sans,
            fontWeight = FontWeight.Medium,
            fontSize = OpalType.Micro,
            letterSpacing = OpalType.MicroTracking.em,
            lineHeight = 16.sp
        )
    )
}

private fun opalShapes(): Shapes = Shapes(
    extraSmall = RoundedCornerShape(9.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(OpalDimens.CardRadius),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun OpalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = OpalColorScheme,
        typography = opalTypography(),
        shapes = opalShapes(),
        content = content
    )
}
