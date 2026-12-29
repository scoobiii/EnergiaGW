package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val MatrizDarkColorScheme = darkColorScheme(
    primary = SignalEmerald200,
    onPrimary = ForestTeal900,
    primaryContainer = ForestTeal700,
    onPrimaryContainer = SignalEmerald100,
    secondary = EthanolAmber300,
    onSecondary = Color(0xFF3E1F00),
    secondaryContainer = Color(0xFF5A3107),
    onSecondaryContainer = EthanolAmber100,
    tertiary = GridBlue300,
    onTertiary = Color(0xFF00344A),
    tertiaryContainer = Color(0xFF104961),
    onTertiaryContainer = GridBlue100,
    background = SlateBgDark,
    onBackground = SlateOnSurfaceDark,
    surface = SlateSurfaceDark,
    onSurface = SlateOnSurfaceDark,
    surfaceVariant = SlateSurfaceVarDark,
    onSurfaceVariant = SlateOnSurfaceVarDark,
    surfaceContainerLowest = Color(0xFF080E0D),
    surfaceContainerLow = Color(0xFF101817),
    surfaceContainer = SlateSurfaceDark,
    surfaceContainerHigh = SlateSurfaceVarDark,
    surfaceContainerHighest = SlateSurfaceHighDark,
    outline = SlateOutlineDark,
    outlineVariant = SlateOutlineVarDark,
    error = Color(0xFFFF897D),
    onError = Color(0xFF5F0E0A),
    errorContainer = Color(0xFF7D221D),
    onErrorContainer = Color(0xFFFFDAD6)
)

private val MatrizLightColorScheme = lightColorScheme(
    primary = ForestTeal800,
    onPrimary = Color.White,
    primaryContainer = SignalEmerald50,
    onPrimaryContainer = ForestTeal900,
    secondary = EthanolAmber600,
    onSecondary = Color.White,
    secondaryContainer = EthanolAmber50,
    onSecondaryContainer = EthanolAmber700,
    tertiary = GridBlue700,
    onTertiary = Color.White,
    tertiaryContainer = GridBlue100,
    onTertiaryContainer = Color(0xFF082E3E),
    background = MineralBgLight,
    onBackground = MineralOnSurfaceLight,
    surface = MineralSurfaceLight,
    onSurface = MineralOnSurfaceLight,
    surfaceVariant = MineralSurfaceVarLight,
    onSurfaceVariant = MineralOnSurfaceVarLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFA),
    surfaceContainer = MineralSurfaceLight,
    surfaceContainerHigh = MineralSurfaceVarLight,
    surfaceContainerHighest = Color(0xFFDEE7E4),
    outline = MineralOutlineLight,
    outlineVariant = MineralOutlineVarLight,
    error = StatusErrorRed,
    onError = Color.White,
    errorContainer = Color(0xFFFCEAE9),
    onErrorContainer = Color(0xFF5B1714)
)

val MatrizShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MatrizBrTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MatrizDarkColorScheme else MatrizLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MatrizTypography,
        shapes = MatrizShapes,
        content = content
    )
}
