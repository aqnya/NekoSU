package me.aqnya.nekosu.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import me.aqnya.nekosu.data.Md3ColorPreset

val primaryLight = Color(0xFF00506E)
val primaryContainerLight = Color(0xFF23759B)
val secondaryLight = Color(0xFF486271)
val tertiaryLight = Color(0xFF613A73)

val primaryDark = Color(0xFF87CFF9)
val primaryContainerDark = Color(0xFF005C7D)
val secondaryDark = Color(0xFFB0CADC)
val tertiaryDark = Color(0xFFE6B5F8)

/** Harmonized semantic status colors for kernel state indicators and badges. */
@Immutable
data class Md3SemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

val LightSemanticColors =
    Md3SemanticColors(
        success = Color(0xFF1B6D38),
        onSuccess = Color(0xFFFFFFFF),
        successContainer = Color(0xFFA6F5B4),
        onSuccessContainer = Color(0xFF00210B),
        warning = Color(0xFF8B5000),
        onWarning = Color(0xFFFFFFFF),
        warningContainer = Color(0xFFFFDCBE),
        onWarningContainer = Color(0xFF2C1600),
    )

val DarkSemanticColors =
    Md3SemanticColors(
        success = Color(0xFF8AD89A),
        onSuccess = Color(0xFF003917),
        successContainer = Color(0xFF005324),
        onSuccessContainer = Color(0xFFA6F5B4),
        warning = Color(0xFFFFB870),
        onWarning = Color(0xFF4A2800),
        warningContainer = Color(0xFF693C00),
        onWarningContainer = Color(0xFFFFDCBE),
    )

val OceanLightColorScheme =
    lightColorScheme(
        primary = primaryLight,
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFC5E7FF),
        onPrimaryContainer = Color(0xFF001E2D),
        secondary = secondaryLight,
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFCCE6F8),
        onSecondaryContainer = Color(0xFF041E2B),
        tertiary = tertiaryLight,
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFF6D9FF),
        onTertiaryContainer = Color(0xFF29003B),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF410002),
        background = Color(0xFFF6FAFD),
        onBackground = Color(0xFF171C20),
        surface = Color(0xFFF6FAFD),
        onSurface = Color(0xFF171C20),
        surfaceVariant = Color(0xFFDCE4EA),
        onSurfaceVariant = Color(0xFF40484E),
        outline = Color(0xFF70787E),
        outlineVariant = Color(0xFFC0C8CE),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF0F4F8),
        surfaceContainer = Color(0xFFEAEEF2),
        surfaceContainerHigh = Color(0xFFE5E9EC),
        surfaceContainerHighest = Color(0xFFDFE3E7),
        surfaceBright = Color(0xFFF6FAFD),
        surfaceDim = Color(0xFFD6DBE0),
        inverseSurface = Color(0xFF2C3135),
        inverseOnSurface = Color(0xFFEDF1F5),
        inversePrimary = primaryDark,
        surfaceTint = primaryLight,
    )

val OceanDarkColorScheme =
    darkColorScheme(
        primary = primaryDark,
        onPrimary = Color(0xFF00344A),
        primaryContainer = primaryContainerDark,
        onPrimaryContainer = Color(0xFFC5E7FF),
        secondary = secondaryDark,
        onSecondary = Color(0xFF1A3341),
        secondaryContainer = Color(0xFF314A59),
        onSecondaryContainer = Color(0xFFCCE6F8),
        tertiary = tertiaryDark,
        onTertiary = Color(0xFF431C55),
        tertiaryContainer = Color(0xFF5A346C),
        onTertiaryContainer = Color(0xFFF6D9FF),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        background = Color(0xFF0F1418),
        onBackground = Color(0xFFDFE3E7),
        surface = Color(0xFF0F1418),
        onSurface = Color(0xFFDFE3E7),
        surfaceVariant = Color(0xFF40484E),
        onSurfaceVariant = Color(0xFFC0C8CE),
        outline = Color(0xFF8A9298),
        outlineVariant = Color(0xFF40484E),
        surfaceContainerLowest = Color(0xFF0A0F12),
        surfaceContainerLow = Color(0xFF171C20),
        surfaceContainer = Color(0xFF1B2024),
        surfaceContainerHigh = Color(0xFF262B2F),
        surfaceContainerHighest = Color(0xFF303539),
        surfaceBright = Color(0xFF353A3E),
        surfaceDim = Color(0xFF0F1418),
        inverseSurface = Color(0xFFDFE3E7),
        inverseOnSurface = Color(0xFF2C3135),
        inversePrimary = primaryLight,
        surfaceTint = primaryDark,
    )

val SakuraLightColorScheme =
    lightColorScheme(
        primary = Color(0xFF984061),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFD9E2),
        onPrimaryContainer = Color(0xFF3E001D),
        secondary = Color(0xFF74565F),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFD9E2),
        onSecondaryContainer = Color(0xFF2B151C),
        tertiary = Color(0xFF7C5635),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFDCC1),
        onTertiaryContainer = Color(0xFF2E1500),
        background = Color(0xFFFFF8F8),
        onBackground = Color(0xFF22191C),
        surface = Color(0xFFFFF8F8),
        onSurface = Color(0xFF22191C),
        surfaceVariant = Color(0xFFF2DDE1),
        onSurfaceVariant = Color(0xFF514347),
        outline = Color(0xFF837377),
        outlineVariant = Color(0xFFD5C2C6),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF0F2),
        surfaceContainer = Color(0xFFFAEAED),
        surfaceContainerHigh = Color(0xFFF4E4E7),
        surfaceContainerHighest = Color(0xFFEFDFE1),
        inverseSurface = Color(0xFF372E30),
        inverseOnSurface = Color(0xFFFDEDF0),
        inversePrimary = Color(0xFFFFB0C8),
    )

val SakuraDarkColorScheme =
    darkColorScheme(
        primary = Color(0xFFFFB0C8),
        onPrimary = Color(0xFF5E1133),
        primaryContainer = Color(0xFF7B2949),
        onPrimaryContainer = Color(0xFFFFD9E2),
        secondary = Color(0xFFE3BDC6),
        onSecondary = Color(0xFF422931),
        secondaryContainer = Color(0xFF5B3F47),
        onSecondaryContainer = Color(0xFFFFD9E2),
        tertiary = Color(0xFFEFBD94),
        onTertiary = Color(0xFF48290C),
        tertiaryContainer = Color(0xFF623F20),
        onTertiaryContainer = Color(0xFFFFDCC1),
        background = Color(0xFF191113),
        onBackground = Color(0xFFEFDFE1),
        surface = Color(0xFF191113),
        onSurface = Color(0xFFEFDFE1),
        surfaceVariant = Color(0xFF514347),
        onSurfaceVariant = Color(0xFFD5C2C6),
        outline = Color(0xFF9E8C90),
        outlineVariant = Color(0xFF514347),
        surfaceContainerLowest = Color(0xFF130C0E),
        surfaceContainerLow = Color(0xFF22191C),
        surfaceContainer = Color(0xFF261D20),
        surfaceContainerHigh = Color(0xFF31282A),
        surfaceContainerHighest = Color(0xFF3C3235),
        inverseSurface = Color(0xFFEFDFE1),
        inverseOnSurface = Color(0xFF372E30),
        inversePrimary = Color(0xFF984061),
    )

val ForestLightColorScheme =
    lightColorScheme(
        primary = Color(0xFF2C6A45),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFB0F1C3),
        onPrimaryContainer = Color(0xFF00210E),
        secondary = Color(0xFF4F6354),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFD2E8D5),
        onSecondaryContainer = Color(0xFF0D1F13),
        tertiary = Color(0xFF3B6470),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFBFE9F7),
        onTertiaryContainer = Color(0xFF001F27),
        background = Color(0xFFF6FBF4),
        onBackground = Color(0xFF171D19),
        surface = Color(0xFFF6FBF4),
        onSurface = Color(0xFF171D19),
        surfaceVariant = Color(0xFFDDE5DC),
        onSurfaceVariant = Color(0xFF414942),
        outline = Color(0xFF717972),
        outlineVariant = Color(0xFFC1C9C0),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF0F5EE),
        surfaceContainer = Color(0xFFEAEFE9),
        surfaceContainerHigh = Color(0xFFE4EAE3),
        surfaceContainerHighest = Color(0xFFDFE4DD),
        inverseSurface = Color(0xFF2C322D),
        inverseOnSurface = Color(0xFFEDF2EB),
        inversePrimary = Color(0xFF94D5A8),
    )

val ForestDarkColorScheme =
    darkColorScheme(
        primary = Color(0xFF94D5A8),
        onPrimary = Color(0xFF00391D),
        primaryContainer = Color(0xFF0F512F),
        onPrimaryContainer = Color(0xFFB0F1C3),
        secondary = Color(0xFFB6CCB9),
        onSecondary = Color(0xFF223527),
        secondaryContainer = Color(0xFF384B3D),
        onSecondaryContainer = Color(0xFFD2E8D5),
        tertiary = Color(0xFFA3CDDB),
        onTertiary = Color(0xFF033640),
        tertiaryContainer = Color(0xFF214C57),
        onTertiaryContainer = Color(0xFFBFE9F7),
        background = Color(0xFF0F1511),
        onBackground = Color(0xFFDFE4DD),
        surface = Color(0xFF0F1511),
        onSurface = Color(0xFFDFE4DD),
        surfaceVariant = Color(0xFF414942),
        onSurfaceVariant = Color(0xFFC1C9C0),
        outline = Color(0xFF8B938B),
        outlineVariant = Color(0xFF414942),
        surfaceContainerLowest = Color(0xFF0A100C),
        surfaceContainerLow = Color(0xFF171D19),
        surfaceContainer = Color(0xFF1B211D),
        surfaceContainerHigh = Color(0xFF262B27),
        surfaceContainerHighest = Color(0xFF303632),
        inverseSurface = Color(0xFFDFE4DD),
        inverseOnSurface = Color(0xFF2C322D),
        inversePrimary = Color(0xFF2C6A45),
    )

val LavenderLightColorScheme =
    lightColorScheme(
        primary = Color(0xFF6750A4),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFEADDFF),
        onPrimaryContainer = Color(0xFF21005D),
        secondary = Color(0xFF625B71),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE8DEF8),
        onSecondaryContainer = Color(0xFF1D192B),
        tertiary = Color(0xFF7D5260),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFD8E4),
        onTertiaryContainer = Color(0xFF31111D),
        background = Color(0xFFFEF7FF),
        onBackground = Color(0xFF1D1B20),
        surface = Color(0xFFFEF7FF),
        onSurface = Color(0xFF1D1B20),
        surfaceVariant = Color(0xFFE7E0EC),
        onSurfaceVariant = Color(0xFF49454F),
        outline = Color(0xFF79747E),
        outlineVariant = Color(0xFFCAC4D0),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF7F2FA),
        surfaceContainer = Color(0xFFF3EDF7),
        surfaceContainerHigh = Color(0xFFECE6F0),
        surfaceContainerHighest = Color(0xFFE6E0E9),
        inverseSurface = Color(0xFF322F35),
        inverseOnSurface = Color(0xFFF5EFF7),
        inversePrimary = Color(0xFFD0BCFF),
    )

val LavenderDarkColorScheme =
    darkColorScheme(
        primary = Color(0xFFD0BCFF),
        onPrimary = Color(0xFF381E72),
        primaryContainer = Color(0xFF4F378B),
        onPrimaryContainer = Color(0xFFEADDFF),
        secondary = Color(0xFFCCC2DC),
        onSecondary = Color(0xFF332D41),
        secondaryContainer = Color(0xFF4A4458),
        onSecondaryContainer = Color(0xFFE8DEF8),
        tertiary = Color(0xFFEFB8C8),
        onTertiary = Color(0xFF492532),
        tertiaryContainer = Color(0xFF633B48),
        onTertiaryContainer = Color(0xFFFFD8E4),
        background = Color(0xFF141218),
        onBackground = Color(0xFFE6E0E9),
        surface = Color(0xFF141218),
        onSurface = Color(0xFFE6E0E9),
        surfaceVariant = Color(0xFF49454F),
        onSurfaceVariant = Color(0xFFCAC4D0),
        outline = Color(0xFF938F99),
        outlineVariant = Color(0xFF49454F),
        surfaceContainerLowest = Color(0xFF0F0D13),
        surfaceContainerLow = Color(0xFF1D1B20),
        surfaceContainer = Color(0xFF211F26),
        surfaceContainerHigh = Color(0xFF2B2930),
        surfaceContainerHighest = Color(0xFF36343B),
        inverseSurface = Color(0xFFE6E0E9),
        inverseOnSurface = Color(0xFF322F35),
        inversePrimary = Color(0xFF6750A4),
    )

val AmberLightColorScheme =
    lightColorScheme(
        primary = Color(0xFF8C5000),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFFDCBE),
        onPrimaryContainer = Color(0xFF2D1600),
        secondary = Color(0xFF735A42),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFDCBE),
        onSecondaryContainer = Color(0xFF291806),
        tertiary = Color(0xFF5A6331),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFDFE8AA),
        onTertiaryContainer = Color(0xFF181E00),
        background = Color(0xFFFFF8F5),
        onBackground = Color(0xFF221A14),
        surface = Color(0xFFFFF8F5),
        onSurface = Color(0xFF221A14),
        surfaceVariant = Color(0xFFF2DFD1),
        onSurfaceVariant = Color(0xFF51443A),
        outline = Color(0xFF837468),
        outlineVariant = Color(0xFFD5C3B6),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFFFF1E8),
        surfaceContainer = Color(0xFFFAECE2),
        surfaceContainerHigh = Color(0xFFF4E6DC),
        surfaceContainerHighest = Color(0xFFEEE0D7),
        inverseSurface = Color(0xFF382F28),
        inverseOnSurface = Color(0xFFFEEEE3),
        inversePrimary = Color(0xFFFFB870),
    )

val AmberDarkColorScheme =
    darkColorScheme(
        primary = Color(0xFFFFB870),
        onPrimary = Color(0xFF4A2800),
        primaryContainer = Color(0xFF6A3B00),
        onPrimaryContainer = Color(0xFFFFDCBE),
        secondary = Color(0xFFE2C1A4),
        onSecondary = Color(0xFF402C18),
        secondaryContainer = Color(0xFF59422C),
        onSecondaryContainer = Color(0xFFFFDCBE),
        tertiary = Color(0xFFC3CC90),
        onTertiary = Color(0xFF2C3407),
        tertiaryContainer = Color(0xFF424B1C),
        onTertiaryContainer = Color(0xFFDFE8AA),
        background = Color(0xFF19120C),
        onBackground = Color(0xFFEEE0D7),
        surface = Color(0xFF19120C),
        onSurface = Color(0xFFEEE0D7),
        surfaceVariant = Color(0xFF51443A),
        onSurfaceVariant = Color(0xFFD5C3B6),
        outline = Color(0xFF9E8E81),
        outlineVariant = Color(0xFF51443A),
        surfaceContainerLowest = Color(0xFF130D08),
        surfaceContainerLow = Color(0xFF221A14),
        surfaceContainer = Color(0xFF261E17),
        surfaceContainerHigh = Color(0xFF312821),
        surfaceContainerHighest = Color(0xFF3C332C),
        inverseSurface = Color(0xFFEEE0D7),
        inverseOnSurface = Color(0xFF382F28),
        inversePrimary = Color(0xFF8C5000),
    )

fun Md3ColorPreset.colorScheme(dark: Boolean): ColorScheme =
    when (this) {
        Md3ColorPreset.Ocean -> if (dark) OceanDarkColorScheme else OceanLightColorScheme
        Md3ColorPreset.Sakura -> if (dark) SakuraDarkColorScheme else SakuraLightColorScheme
        Md3ColorPreset.Forest -> if (dark) ForestDarkColorScheme else ForestLightColorScheme
        Md3ColorPreset.Lavender -> if (dark) LavenderDarkColorScheme else LavenderLightColorScheme
        Md3ColorPreset.Amber -> if (dark) AmberDarkColorScheme else AmberLightColorScheme
    }

/** Swatch preview color for each preset in the theme picker. */
fun Md3ColorPreset.previewColor(dark: Boolean): Color = colorScheme(dark).primary

/** Adjusts a dark [ColorScheme] to true black OLED surfaces. */
fun ColorScheme.toPureBlack(): ColorScheme =
    copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF0E0E0E),
        surfaceContainer = Color(0xFF141414),
        surfaceContainerHigh = Color(0xFF1D1D1D),
        surfaceContainerHighest = Color(0xFF262626),
        surfaceBright = Color(0xFF2C2C2C),
    )
