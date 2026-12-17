package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val SkyBeatDarkColorScheme = darkColorScheme(
    primary = SkyBlueDark,
    onPrimary = OnSkyBlueDark,
    primaryContainer = SkyContainerDark,
    onPrimaryContainer = OnSkyContainerDark,
    secondary = CrimsonRedDark,
    onSecondary = OnCrimsonDark,
    secondaryContainer = CrimsonContainerDark,
    onSecondaryContainer = OnCrimsonContainerDark,
    tertiary = SkyBlueBright,
    onTertiary = OnSkyBlueDark,
    background = MidnightSkyBackground,
    onBackground = CrispSnowText,
    surface = MidnightSurface,
    onSurface = CrispSnowText,
    surfaceVariant = MidnightSurfaceElevated,
    onSurfaceVariant = SlateMutedDark,
    surfaceContainerLowest = MidnightSkyBackground,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightSurfaceElevated,
    surfaceContainerHigh = MidnightSurfaceHighest,
    surfaceContainerHighest = MidnightSurfaceHighest,
    outline = OutlineDark,
    error = CrimsonRedDark,
    onError = OnCrimsonDark
)

private val SkyBeatLightColorScheme = lightColorScheme(
    primary = SkyBlueLight,
    onPrimary = PureWhite,
    primaryContainer = SkyContainerLight,
    onPrimaryContainer = OnSkyContainerLight,
    secondary = CrimsonRedLight,
    onSecondary = PureWhite,
    secondaryContainer = CrimsonContainerLight,
    onSecondaryContainer = OnCrimsonContainerLight,
    tertiary = SkyBlueDeep,
    onTertiary = PureWhite,
    background = SoftSkyBackground,
    onBackground = DarkNavyInk,
    surface = PureWhite,
    onSurface = DarkNavyInk,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = SlateMutedLight,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = SoftSkyBackground,
    surfaceContainer = PureWhite,
    surfaceContainerHigh = LightSurfaceVariant,
    surfaceContainerHighest = SkyContainerLight,
    outline = OutlineLight,
    error = CrimsonRedLight,
    onError = PureWhite
)

@Composable
fun SkyBeatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) SkyBeatDarkColorScheme else SkyBeatLightColorScheme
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

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
