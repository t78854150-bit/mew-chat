package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val MewDarkColorScheme = darkColorScheme(
    primary = MewVioletBright,
    onPrimary = Color.White,
    primaryContainer = MewLavenderContainer,
    onPrimaryContainer = MewLavenderLight,
    secondary = MewLavenderLight,
    onSecondary = MewPlumBgDark,
    secondaryContainer = MewPlumCardDark,
    onSecondaryContainer = MewTextLight,
    tertiary = MewOnlineGreen,
    onTertiary = Color.Black,
    background = MewPlumBgDark,
    onBackground = MewTextLight,
    surface = MewPlumSurfaceDark,
    onSurface = MewTextLight,
    surfaceVariant = MewPlumCardDark,
    onSurfaceVariant = MewMutedLight,
    outline = MewPlumOutlineDark,
    error = MewUrgentRed,
    onError = Color.White
)

private val MewLightColorScheme = lightColorScheme(
    primary = MewVioletPrimary,
    onPrimary = Color.White,
    primaryContainer = MewBubbleTheirsLight,
    onPrimaryContainer = MewTextDark,
    secondary = MewVioletBright,
    onSecondary = Color.White,
    secondaryContainer = MewBubbleTheirsLight,
    onSecondaryContainer = MewTextDark,
    tertiary = MewOnlineGreen,
    onTertiary = Color.White,
    background = MewMistBgLight,
    onBackground = MewTextDark,
    surface = MewCardLight,
    onSurface = MewTextDark,
    surfaceVariant = MewBubbleTheirsLight,
    onSurfaceVariant = MewMutedDark,
    outline = MewOutlineLight,
    error = MewUrgentRed,
    onError = Color.White
)

val MewShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MewChatTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MewDarkColorScheme else MewLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MewTypography,
        shapes = MewShapes,
        content = content
    )
}
