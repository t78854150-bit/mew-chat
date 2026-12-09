package com.example.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

enum class AppLanguage(
    val code: String,
    val nativeName: String,
    val subtitleName: String
) {
    BENGALI(
        code = "bn",
        nativeName = "বাংলা",
        subtitleName = "Bengali"
    ),
    ENGLISH(
        code = "en",
        nativeName = "English",
        subtitleName = "ইংরেজি"
    );

    companion object {
        fun fromCode(code: String?): AppLanguage? =
            entries.firstOrNull { it.code == code }
    }
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }

@Composable
fun str(en: String, bn: String): String {
    return if (LocalAppLanguage.current == AppLanguage.BENGALI) bn else en
}

object L10n {
    fun t(lang: AppLanguage?, en: String, bn: String): String {
        return if (lang == AppLanguage.BENGALI) bn else en
    }
}
