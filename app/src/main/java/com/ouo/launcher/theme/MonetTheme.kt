package com.ouo.launcher.theme

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext

val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF2F5DA8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7E2FF),
    onPrimaryContainer = Color(0xFF001A41),
    secondary = Color(0xFF1F6B52),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFA8F2D3),
    onSecondaryContainer = Color(0xFF002116),
    tertiary = Color(0xFF6B5778),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3DAFF),
    onTertiaryContainer = Color(0xFF251431),
    background = Color(0xFFF9F9FF),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF9F9FF),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF44474F),
    surfaceContainer = Color(0xFFEDEDFA),
    surfaceContainerHigh = Color(0xFFE7E8F3),
    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC4C6D0),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    scrim = Color(0xFF000000)
)

val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFACC7FF),
    onPrimary = Color(0xFF002F68),
    primaryContainer = Color(0xFF12448E),
    onPrimaryContainer = Color(0xFFD7E2FF),
    secondary = Color(0xFF8CD5B7),
    onSecondary = Color(0xFF003828),
    secondaryContainer = Color(0xFF00513B),
    onSecondaryContainer = Color(0xFFA8F2D3),
    tertiary = Color(0xFFD7BDE4),
    onTertiary = Color(0xFF3B2948),
    tertiaryContainer = Color(0xFF533F5F),
    onTertiaryContainer = Color(0xFFF3DAFF),
    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF44474F),
    onSurfaceVariant = Color(0xFFC4C6D0),
    surfaceContainer = Color(0xFF1D2026),
    surfaceContainerHigh = Color(0xFF282A30),
    outline = Color(0xFF8E9099),
    outlineVariant = Color(0xFF44474F),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000)
)

/**
 * Jetpack Compose Material 3 Monet theme.
 * Uses wallpaper dynamic colors on Android 12+ and falls back to [LightColors]/[DarkColors] below Android 12.
 */
@Composable
fun FloatingLauncherTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = MonetTheme.resolveColorScheme(
        context = context,
        darkTheme = darkTheme,
        dynamicColor = dynamicColor
    )
    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

/**
 * Resolved ARGB color tokens backed by Compose Material 3 [ColorScheme],
 * allowing existing Views/Overlays to adopt Material You dynamic colors seamlessly.
 */
data class MonetColors(
    val isDark: Boolean,
    val background: Int,
    val onBackground: Int,
    val surface: Int,
    val surfaceOverlay: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceVariant: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val onSurfaceMuted: Int,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val outline: Int,
    val outlineVariant: Int,
    val error: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val scrimBackdrop: Int
)

object MonetTheme {

    fun isNightMode(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return uiMode == Configuration.UI_MODE_NIGHT_YES
    }

    fun resolveColorScheme(
        context: Context,
        darkTheme: Boolean = isNightMode(context),
        dynamicColor: Boolean = true
    ): ColorScheme {
        return when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (darkTheme) dynamicDarkColorScheme(context)
                else dynamicLightColorScheme(context)
            }

            darkTheme -> DarkColors
            else -> LightColors
        }
    }

    fun resolve(
        context: Context,
        darkTheme: Boolean = isNightMode(context),
        dynamicColor: Boolean = true
    ): MonetColors {
        val scheme = resolveColorScheme(context, darkTheme, dynamicColor)
        return MonetColors(
            isDark = darkTheme,
            background = scheme.background.toArgb(),
            onBackground = scheme.onBackground.toArgb(),
            surface = scheme.surface.toArgb(),
            surfaceOverlay = withAlpha(scheme.surface.toArgb(), if (darkTheme) 245 else 248),
            surfaceContainer = scheme.surfaceContainer.toArgb(),
            surfaceContainerHigh = scheme.surfaceContainerHigh.toArgb(),
            surfaceVariant = scheme.surfaceVariant.toArgb(),
            onSurface = scheme.onSurface.toArgb(),
            onSurfaceVariant = scheme.onSurfaceVariant.toArgb(),
            onSurfaceMuted = withAlpha(scheme.onSurfaceVariant.toArgb(), 105),
            primary = scheme.primary.toArgb(),
            onPrimary = scheme.onPrimary.toArgb(),
            primaryContainer = scheme.primaryContainer.toArgb(),
            onPrimaryContainer = scheme.onPrimaryContainer.toArgb(),
            secondary = scheme.secondary.toArgb(),
            onSecondary = scheme.onSecondary.toArgb(),
            secondaryContainer = scheme.secondaryContainer.toArgb(),
            onSecondaryContainer = scheme.onSecondaryContainer.toArgb(),
            outline = scheme.outline.toArgb(),
            outlineVariant = scheme.outlineVariant.toArgb(),
            error = scheme.error.toArgb(),
            errorContainer = scheme.errorContainer.toArgb(),
            onErrorContainer = scheme.onErrorContainer.toArgb(),
            scrimBackdrop = withAlpha(scheme.scrim.toArgb(), if (darkTheme) 110 else 72)
        )
    }

    fun withAlpha(color: Int, alpha: Int): Int {
        return AndroidColor.argb(
            alpha.coerceIn(0, 255),
            AndroidColor.red(color),
            AndroidColor.green(color),
            AndroidColor.blue(color)
        )
    }
}
