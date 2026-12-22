package me.aqnya.nekosu.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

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
