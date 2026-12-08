package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Shared semantic & theme tokens
val MewVioletPrimary = Color(0xFF7C3AED)
val MewVioletBright = Color(0xFF8B5CF6)
val MewLavenderLight = Color(0xFFC4B5FD)

val MewOnlineGreen = Color(0xFF22C55E)
val MewUrgentRed = Color(0xFFEF4444)
val MewQuestionAmber = Color(0xFFF59E0B)
val MewReadTickBlue = Color(0xFF38BDF8)

enum class AppThemeStyle(
    val key: String,
    val label: String,
    val isDark: Boolean,
    val swatchPrimary: Color,
    val swatchSecondary: Color
) {
    LIGHT("light", "Light", false, Color(0xFF0284C7), Color(0xFFF8FAFC)),
    DARK("dark", "Dark", true, Color(0xFF10B981), Color(0xFF0F1419)),
    PURPLE("purple", "Purple", true, Color(0xFF8B5CF6), Color(0xFF1A142D)),
    SUNNY("sunny", "Sunny", false, Color(0xFFEA580C), Color(0xFFFFF7ED)),
    WINTER("winter", "Winter", false, Color(0xFF0369A1), Color(0xFFE0F2FE)),
    SUMMER("summer", "Summer", false, Color(0xFF0D9488), Color(0xFFCCFBF1)),
    SUNSET("sunset", "Sunset", true, Color(0xFFF43F5E), Color(0xFF25121B)),
    FOREST("forest", "Forest", true, Color(0xFF22C55E), Color(0xFF0E1D16));

    companion object {
        fun fromKey(key: String?): AppThemeStyle =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: LIGHT
    }
}
