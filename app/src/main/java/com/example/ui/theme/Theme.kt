package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class MewThemeExtras(
    val style: AppThemeStyle,
    val bubbleMineStart: Color,
    val bubbleMineEnd: Color,
    val bubbleTheirsBg: Color,
    val chatBgTop: Color,
    val chatBgBottom: Color,
    val switchOffTrack: Color,
    val switchOffThumb: Color,
    val switchOffBorder: Color
)

val LocalMewThemeExtras = staticCompositionLocalOf {
    MewThemeExtras(
        style = AppThemeStyle.LIGHT,
        bubbleMineStart = Color(0xFF0284C7),
        bubbleMineEnd = Color(0xFF0369A1),
        bubbleTheirsBg = Color(0xFFFFFFFF),
        chatBgTop = Color(0xFFF0F6FB),
        chatBgBottom = Color(0xFFF8FAFC),
        switchOffTrack = Color(0xFFD5DCE6),
        switchOffThumb = Color(0xFF475569),
        switchOffBorder = Color(0xFF94A3B8)
    )
}

val MewShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private fun buildThemeSpec(style: AppThemeStyle): Pair<ColorScheme, MewThemeExtras> = when (style) {
    AppThemeStyle.LIGHT -> lightColorScheme(
        primary = Color(0xFF0284C7),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFE0F2FE),
        onPrimaryContainer = Color(0xFF0C4A6E),
        secondary = Color(0xFF0D9488),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFE2E8F0),
        onSecondaryContainer = Color(0xFF0F172A),
        tertiary = MewOnlineGreen,
        onTertiary = Color.White,
        background = Color(0xFFF4F7FB),
        onBackground = Color(0xFF0F172A),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF0F172A),
        surfaceVariant = Color(0xFFE9EFF6),
        onSurfaceVariant = Color(0xFF475569),
        outline = Color(0xFFCBD5E1),
        error = MewUrgentRed,
        onError = Color.White
    ) to MewThemeExtras(
        style = style,
        bubbleMineStart = Color(0xFF0EA5E9),
        bubbleMineEnd = Color(0xFF0369A1),
        bubbleTheirsBg = Color(0xFFFFFFFF),
        chatBgTop = Color(0xFFE7F1FA),
        chatBgBottom = Color(0xFFF8FAFC),
        switchOffTrack = Color(0xFFD5DCE6),
        switchOffThumb = Color(0xFF475569),
        switchOffBorder = Color(0xFF94A3B8)
    )

    AppThemeStyle.DARK -> darkColorScheme(
        primary = Color(0xFF10B981),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF134E4A),
        onPrimaryContainer = Color(0xFFA7F3D0),
        secondary = Color(0xFF38BDF8),
        onSecondary = Color(0xFF082F49),
        secondaryContainer = Color(0xFF1F2937),
        onSecondaryContainer = Color(0xFFF1F5F9),
        tertiary = MewOnlineGreen,
        onTertiary = Color.Black,
        background = Color(0xFF0B0E11),
        onBackground = Color(0xFFF3F4F6),
        surface = Color(0xFF151921),
        onSurface = Color(0xFFF3F4F6),
        surfaceVariant = Color(0xFF1F2632),
        onSurfaceVariant = Color(0xFF9CA3AF),
        outline = Color(0xFF374151),
        error = MewUrgentRed,
        onError = Color.White
    ) to MewThemeExtras(
        style = style,
        bubbleMineStart = Color(0xFF059669),
        bubbleMineEnd = Color(0xFF047857),
        bubbleTheirsBg = Color(0xFF1E2430),
        chatBgTop = Color(0xFF101820),
        chatBgBottom = Color(0xFF0B0E11),
        switchOffTrack = Color(0xFF28303D),
        switchOffThumb = Color(0xFFCBD5E1),
        switchOffBorder = Color(0xFF64748B)
    )

    AppThemeStyle.PURPLE -> darkColorScheme(
        primary = Color(0xFF8B5CF6),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF33265A),
        onPrimaryContainer = Color(0xFFC4B5FD),
        secondary = Color(0xFFC4B5FD),
        onSecondary = Color(0xFF100E18),
        secondaryContainer = Color(0xFF231E33),
        onSecondaryContainer = Color(0xFFF5F3FF),
        tertiary = MewOnlineGreen,
        onTertiary = Color.Black,
        background = Color(0xFF100E18),
        onBackground = Color(0xFFF5F3FF),
        surface = Color(0xFF1A1626),
        onSurface = Color(0xFFF5F3FF),
        surfaceVariant = Color(0xFF231E33),
        onSurfaceVariant = Color(0xFFA9A2C2),
        outline = Color(0xFF3F375B),
        error = MewUrgentRed,
        onError = Color.White
    ) to MewThemeExtras(
        style = style,
        bubbleMineStart = Color(0xFF7C3AED),
        bubbleMineEnd = Color(0xFF5B21B6),
        bubbleTheirsBg = Color(0xFF241E38),
        chatBgTop = Color(0xFF221640),
        chatBgBottom = Color(0xFF100E18),
        switchOffTrack = Color(0xFF2E2647),
        switchOffThumb = Color(0xFFD8D0F0),
        switchOffBorder = Color(0xFF6D6296)
    )

    AppThemeStyle.SUNNY -> lightColorScheme(
        primary = Color(0xFFEA580C),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFEDD5),
        onPrimaryContainer = Color(0xFF7C2D12),
        secondary = Color(0xFFD97706),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFFEF3C7),
        onSecondaryContainer = Color(0xFF451A03),
        tertiary = MewOnlineGreen,
        onTertiary = Color.White,
        background = Color(0xFFFFFBEB),
        onBackground = Color(0xFF291A08),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF291A08),
        surfaceVariant = Color(0xFFFEF3C7),
        onSurfaceVariant = Color(0xFF78522A),
        outline = Color(0xFFFCD34D),
        error = MewUrgentRed,
        onError = Color.White
    ) to MewThemeExtras(
        style = style,
        bubbleMineStart = Color(0xFFF97316),
        bubbleMineEnd = Color(0xFFC2410C),
        bubbleTheirsBg = Color(0xFFFFFFFF),
        chatBgTop = Color(0xFFFEF0C7),
        chatBgBottom = Color(0xFFFFFBEB),
        switchOffTrack = Color(0xFFF3DEC0),
        switchOffThumb = Color(0xFF78522A),
        switchOffBorder = Color(0xFFD97706)
    )

    AppThemeStyle.WINTER -> lightColorScheme(
        primary = Color(0xFF0369A1),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFBAE6FD),
        onPrimaryContainer = Color(0xFF0C4A6E),
        secondary = Color(0xFF38BDF8),
        onSecondary = Color(0xFF082F49),
        secondaryContainer = Color(0xFFE0F2FE),
        onSecondaryContainer = Color(0xFF0F2942),
        tertiary = MewOnlineGreen,
        onTertiary = Color.White,
        background = Color(0xFFF0F9FF),
        onBackground = Color(0xFF0C2338),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF0C2338),
        surfaceVariant = Color(0xFFE0F2FE),
        onSurfaceVariant = Color(0xFF42637D),
        outline = Color(0xFF93C5FD),
        error = MewUrgentRed,
        onError = Color.White
    ) to MewThemeExtras(
        style = style,
        bubbleMineStart = Color(0xFF0284C7),
        bubbleMineEnd = Color(0xFF1D4ED8),
        bubbleTheirsBg = Color(0xFFFFFFFF),
        chatBgTop = Color(0xFFD6EEFF),
        chatBgBottom = Color(0xFFF0F9FF),
        switchOffTrack = Color(0xFFC8E2F4),
        switchOffThumb = Color(0xFF3B5C78),
        switchOffBorder = Color(0xFF60A5FA)
    )

    AppThemeStyle.SUMMER -> lightColorScheme(
        primary = Color(0xFF0D9488),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF99F6E4),
        onPrimaryContainer = Color(0xFF134E4A),
        secondary = Color(0xFF06B6D4),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFCCFBF1),
        onSecondaryContainer = Color(0xFF0F3B37),
        tertiary = Color(0xFFF59E0B),
        onTertiary = Color.White,
        background = Color(0xFFF0FDFA),
        onBackground = Color(0xFF0F2E2B),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF0F2E2B),
        surfaceVariant = Color(0xFFCCFBF1),
        onSurfaceVariant = Color(0xFF3F6863),
        outline = Color(0xFF5EEAD4),
        error = MewUrgentRed,
        onError = Color.White
    ) to MewThemeExtras(
        style = style,
        bubbleMineStart = Color(0xFF14B8A6),
        bubbleMineEnd = Color(0xFF0F766E),
        bubbleTheirsBg = Color(0xFFFFFFFF),
        chatBgTop = Color(0xFFCFFAFE),
        chatBgBottom = Color(0xFFF0FDFA),
        switchOffTrack = Color(0xFFC6EAE4),
        switchOffThumb = Color(0xFF2F5E59),
        switchOffBorder = Color(0xFF2DD4BF)
    )

    AppThemeStyle.SUNSET -> darkColorScheme(
        primary = Color(0xFFF43F5E),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF5C1628),
        onPrimaryContainer = Color(0xFFFECDD3),
        secondary = Color(0xFFFB923C),
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFF2F1822),
        onSecondaryContainer = Color(0xFFFFF1F2),
        tertiary = MewOnlineGreen,
        onTertiary = Color.Black,
        background = Color(0xFF160B10),
        onBackground = Color(0xFFFFF1F2),
        surface = Color(0xFF22121A),
        onSurface = Color(0xFFFFF1F2),
        surfaceVariant = Color(0xFF311A25),
        onSurfaceVariant = Color(0xFFD4A5B2),
        outline = Color(0xFF5C2D40),
        error = MewUrgentRed,
        onError = Color.White
    ) to MewThemeExtras(
        style = style,
        bubbleMineStart = Color(0xFFF43F5E),
        bubbleMineEnd = Color(0xFFBE123C),
        bubbleTheirsBg = Color(0xFF2C1821),
        chatBgTop = Color(0xFF351322),
        chatBgBottom = Color(0xFF160B10),
        switchOffTrack = Color(0xFF3D222E),
        switchOffThumb = Color(0xFFFECDD3),
        switchOffBorder = Color(0xFF88435C)
    )

    AppThemeStyle.FOREST -> darkColorScheme(
        primary = Color(0xFF22C55E),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF14532D),
        onPrimaryContainer = Color(0xFFBBF7D0),
        secondary = Color(0xFF34D399),
        onSecondary = Color(0xFF052E16),
        secondaryContainer = Color(0xFF172C22),
        onSecondaryContainer = Color(0xFFECFDF5),
        tertiary = MewOnlineGreen,
        onTertiary = Color.Black,
        background = Color(0xFF0A140F),
        onBackground = Color(0xFFECFDF5),
        surface = Color(0xFF122119),
        onSurface = Color(0xFFECFDF5),
        surfaceVariant = Color(0xFF1A3024),
        onSurfaceVariant = Color(0xFF9AC7B0),
        outline = Color(0xFF2D523E),
        error = MewUrgentRed,
        onError = Color.White
    ) to MewThemeExtras(
        style = style,
        bubbleMineStart = Color(0xFF22C55E),
        bubbleMineEnd = Color(0xFF15803D),
        bubbleTheirsBg = Color(0xFF1A2E23),
        chatBgTop = Color(0xFF132D20),
        chatBgBottom = Color(0xFF0A140F),
        switchOffTrack = Color(0xFF223C2D),
        switchOffThumb = Color(0xFFBBF7D0),
        switchOffBorder = Color(0xFF4A7C5E)
    )
}

@Composable
fun appChatBackgroundBrush(): Brush {
    val extras = LocalMewThemeExtras.current
    return Brush.verticalGradient(listOf(extras.chatBgTop, extras.chatBgBottom))
}

@Composable
fun MewChatTheme(
    appTheme: AppThemeStyle = AppThemeStyle.LIGHT,
    appLanguage: AppLanguage = AppLanguage.ENGLISH,
    content: @Composable () -> Unit
) {
    val (colorScheme, extras) = buildThemeSpec(appTheme)
    CompositionLocalProvider(
        LocalMewThemeExtras provides extras,
        LocalAppLanguage provides appLanguage
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MewTypography,
            shapes = MewShapes,
            content = content
        )
    }
}
