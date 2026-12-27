package fr.antoninpamart.kadens.plan.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import fr.antoninpamart.kadens.plan.R

/** Les couleurs du site (`assets/styles/tokens.css`) : encre, papier, un seul rouge. */
object Kadens {
    val Paper = Color(0xFFF7F7F5)
    val Surface = Color(0xFFFFFFFF)
    val Fill = Color(0xFFF3F3F1)
    val Track = Color(0xFFECECE8)
    val Ink = Color(0xFF0B0B0B)
    val InkMuted = Color(0xFF5C5C56)
    val InkSoft = Color(0xFF6E6E68)
    val Border = Color(0xFFE2E2DE)
    val BorderStrong = Color(0xFFC9C9C2)
    val Accent = Color(0xFFD8261E)
    val AccentDark = Color(0xFFA81A14)
    val AccentTint = Color(0xFFFBE9E8)
    val Up = Color(0xFF1F6B3A)
    val Gym = Color(0xFFBD1F44)
    val GymTint = Color(0xFFF7E4E9)
    val Run = Color(0xFFAA5300)
    val RunTint = Color(0xFFF5EAE0)

    /** Les trois teintes de la carte musculaire du site (`--kd-bodymap-*`). */
    val BodyLight = Color(0xFFFBE9E8)
    val BodyMid = Color(0xFFCB7672)
    val BodyFull = Color(0xFFA81A14)
}

private val Barlow = FontFamily(
    Font(R.font.barlow_400, FontWeight.Normal),
    Font(R.font.barlow_500, FontWeight.Medium),
    Font(R.font.barlow_600, FontWeight.SemiBold),
)

val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_600, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_700, FontWeight.Bold),
)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, family: FontFamily = Barlow) =
    TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp)

private val Type = Typography(
    headlineMedium = text(28, 32, FontWeight.Bold, BarlowCondensed),
    titleLarge = text(22, 26, FontWeight.Bold, BarlowCondensed),
    titleMedium = text(18, 22, FontWeight.SemiBold, BarlowCondensed),
    titleSmall = text(15, 20, FontWeight.SemiBold),
    bodyLarge = text(16, 22),
    bodyMedium = text(15, 20),
    bodySmall = text(13, 18),
    labelLarge = text(15, 20, FontWeight.SemiBold),
    labelMedium = text(13, 16, FontWeight.Medium),
    labelSmall = text(11, 13, FontWeight.Medium),
)

@Composable
fun KadensTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Kadens.Accent,
            onPrimary = Color.White,
            primaryContainer = Kadens.AccentTint,
            onPrimaryContainer = Kadens.AccentDark,
            secondaryContainer = Kadens.AccentTint,
            onSecondaryContainer = Kadens.AccentDark,
            background = Kadens.Paper,
            onBackground = Kadens.Ink,
            surface = Kadens.Paper,
            onSurface = Kadens.Ink,
            onSurfaceVariant = Kadens.InkMuted,
            surfaceVariant = Kadens.Fill,
            surfaceContainer = Kadens.Surface,
            surfaceContainerHigh = Kadens.Surface,
            surfaceContainerHighest = Kadens.Fill,
            outline = Kadens.BorderStrong,
            outlineVariant = Kadens.Border,
        ),
        typography = Type,
        content = content,
    )
}
