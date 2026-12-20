package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

data class FolioExtendedColors(
    val hairline: Color,
    val hairlineStrong: Color,
    val surfaceSubtle: Color,
    val inkMuted: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val glassStroke: Color,
    val folderBack: Color,
    val dockBackground: Color,
    val dockActivePill: Color,
    val dockActiveInk: Color
)

val LocalFolioColors = staticCompositionLocalOf {
    FolioExtendedColors(
        hairline = FolioBorderLight,
        hairlineStrong = FolioBorderStrongLight,
        surfaceSubtle = FolioSurfaceSubtleLight,
        inkMuted = FolioInkMutedLight,
        glassTop = Color(0xCCFFFFFF),
        glassBottom = Color(0xEBEEF3F9),
        glassStroke = Color(0xE6FFFFFF),
        folderBack = Color(0xFFE5EAF1),
        dockBackground = Color(0xEBFFFFFF),
        dockActivePill = FolioInkPrimaryLight,
        dockActiveInk = FolioWhite
    )
}

private val LightColorScheme = lightColorScheme(
    primary = FolioAccentBlue,
    onPrimary = FolioWhite,
    primaryContainer = FolioAccentBlueSoft,
    onPrimaryContainer = FolioAccentBlue,
    secondary = FolioInkSecondaryLight,
    onSecondary = FolioWhite,
    secondaryContainer = FolioSurfaceSubtleLight,
    onSecondaryContainer = FolioInkPrimaryLight,
    background = FolioCanvasLight,
    onBackground = FolioInkPrimaryLight,
    surface = FolioSurfaceElevatedLight,
    onSurface = FolioInkPrimaryLight,
    surfaceVariant = FolioSurfaceSubtleLight,
    onSurfaceVariant = FolioInkSecondaryLight,
    outline = FolioBorderStrongLight,
    outlineVariant = FolioBorderLight,
    error = FolioDangerRed,
    onError = FolioWhite
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF6EA0FF),
    onPrimary = Color(0xFF0A1B3D),
    primaryContainer = FolioAccentBlueDarkSoft,
    onPrimaryContainer = Color(0xFFC9DCFF),
    secondary = FolioInkSecondaryDark,
    onSecondary = FolioCanvasDark,
    secondaryContainer = FolioSurfaceSubtleDark,
    onSecondaryContainer = FolioInkPrimaryDark,
    background = FolioCanvasDark,
    onBackground = FolioInkPrimaryDark,
    surface = FolioSurfaceElevatedDark,
    onSurface = FolioInkPrimaryDark,
    surfaceVariant = FolioSurfaceSubtleDark,
    onSurfaceVariant = FolioInkSecondaryDark,
    outline = FolioBorderStrongDark,
    outlineVariant = FolioBorderDark,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF2B0B0B)
)

@Composable
fun FolioTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) {
        FolioExtendedColors(
            hairline = FolioBorderDark,
            hairlineStrong = FolioBorderStrongDark,
            surfaceSubtle = FolioSurfaceSubtleDark,
            inkMuted = FolioInkMutedDark,
            glassTop = Color(0xB82A3240),
            glassBottom = Color(0xE01A1F29),
            glassStroke = Color(0x47FFFFFF),
            folderBack = Color(0xFF242B37),
            dockBackground = Color(0xEB1A1F29),
            dockActivePill = Color(0xFFF2F5FA),
            dockActiveInk = Color(0xFF14171F)
        )
    } else {
        FolioExtendedColors(
            hairline = FolioBorderLight,
            hairlineStrong = FolioBorderStrongLight,
            surfaceSubtle = FolioSurfaceSubtleLight,
            inkMuted = FolioInkMutedLight,
            glassTop = Color(0xC9FFFFFF),
            glassBottom = Color(0xEEF2F5FA),
            glassStroke = Color(0xF2FFFFFF),
            folderBack = Color(0xFFE4E9F1),
            dockBackground = Color(0xF0FFFFFF),
            dockActivePill = FolioInkPrimaryLight,
            dockActiveInk = FolioWhite
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(LocalFolioColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FolioTypography,
            content = content
        )
    }
}
