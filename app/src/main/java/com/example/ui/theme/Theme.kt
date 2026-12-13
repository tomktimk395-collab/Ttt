package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class PilotExtraColors(
    val elevatedCard: Color,
    val borderSubtle: Color,
    val bannerScrimStart: Color,
    val bannerScrimEnd: Color
)

val LocalPilotExtraColors = staticCompositionLocalOf {
    PilotExtraColors(
        elevatedCard = CockpitSurfaceElevatedDark,
        borderSubtle = CockpitBorderDark,
        bannerScrimStart = CockpitSurfaceDark,
        bannerScrimEnd = CockpitSurfaceDark.copy(alpha = 0.55f)
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = CockpitPrimaryDark,
    onPrimary = CockpitOnPrimaryDark,
    primaryContainer = CockpitPrimaryContainerDark,
    onPrimaryContainer = CockpitOnPrimaryContainerDark,
    secondary = CockpitSecondaryDark,
    onSecondary = CockpitOnSecondaryDark,
    secondaryContainer = CockpitSecondaryContainerDark,
    onSecondaryContainer = CockpitOnSecondaryContainerDark,
    tertiary = CockpitTertiaryDark,
    onTertiary = CockpitOnTertiaryDark,
    tertiaryContainer = CockpitTertiaryContainerDark,
    onTertiaryContainer = CockpitOnTertiaryContainerDark,
    error = CockpitErrorDark,
    onError = CockpitOnErrorDark,
    errorContainer = CockpitErrorContainerDark,
    onErrorContainer = CockpitOnErrorContainerDark,
    background = CockpitBgDark,
    onBackground = CockpitTextPrimaryDark,
    surface = CockpitSurfaceDark,
    onSurface = CockpitTextPrimaryDark,
    surfaceVariant = CockpitSurfaceVariantDark,
    onSurfaceVariant = CockpitTextSecondaryDark,
    outline = CockpitBorderDark
)

private val LightColorScheme = lightColorScheme(
    primary = CockpitPrimaryLight,
    onPrimary = CockpitOnPrimaryLight,
    primaryContainer = CockpitPrimaryContainerLight,
    onPrimaryContainer = CockpitOnPrimaryContainerLight,
    secondary = CockpitSecondaryLight,
    onSecondary = CockpitOnSecondaryLight,
    secondaryContainer = CockpitSecondaryContainerLight,
    onSecondaryContainer = CockpitOnSecondaryContainerLight,
    tertiary = CockpitTertiaryLight,
    onTertiary = CockpitOnTertiaryLight,
    tertiaryContainer = CockpitTertiaryContainerLight,
    onTertiaryContainer = CockpitOnTertiaryContainerLight,
    error = CockpitErrorLight,
    onError = CockpitOnErrorLight,
    errorContainer = CockpitErrorContainerLight,
    onErrorContainer = CockpitOnErrorContainerLight,
    background = CockpitBgLight,
    onBackground = CockpitTextPrimaryLight,
    surface = CockpitSurfaceLight,
    onSurface = CockpitTextPrimaryLight,
    surfaceVariant = CockpitSurfaceVariantLight,
    onSurfaceVariant = CockpitTextSecondaryLight,
    outline = CockpitBorderLight
)

val PocketPilotShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PocketPilotTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extraColors = if (darkTheme) {
        PilotExtraColors(
            elevatedCard = CockpitSurfaceElevatedDark,
            borderSubtle = CockpitBorderDark,
            bannerScrimStart = CockpitSurfaceDark.copy(alpha = 0.94f),
            bannerScrimEnd = CockpitSurfaceDark.copy(alpha = 0.25f)
        )
    } else {
        PilotExtraColors(
            elevatedCard = CockpitSurfaceElevatedLight,
            borderSubtle = CockpitBorderLight,
            bannerScrimStart = CockpitSurfaceDark.copy(alpha = 0.92f),
            bannerScrimEnd = CockpitSurfaceDark.copy(alpha = 0.35f)
        )
    }

    CompositionLocalProvider(LocalPilotExtraColors provides extraColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PocketPilotTypography,
            shapes = PocketPilotShapes,
            content = content
        )
    }
}
