package com.lennylxx.iptv.tv.core.i18n

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

data class SupportedLocaleOption(
    val code: String,
    val displayName: String,
)

/**
 * Runtime locale registry matching `src/i18n/index.ts`.
 * `"system"` follows the TV system language; explicit codes apply via AppCompatDelegate.
 */
object LocaleManager {
    const val SYSTEM_LOCALE = "system"
    const val DEFAULT_LOCALE = "en"

    val supportedLocales: List<SupportedLocaleOption> = listOf(
        SupportedLocaleOption("en", "English"),
        SupportedLocaleOption("de", "Deutsch"),
        SupportedLocaleOption("es", "Español"),
        SupportedLocaleOption("fr", "Français"),
        SupportedLocaleOption("it", "Italiano"),
        SupportedLocaleOption("pl", "Polski"),
        SupportedLocaleOption("pt-BR", "Português (Brasil)"),
        SupportedLocaleOption("ru", "Русский"),
        SupportedLocaleOption("tr", "Türkçe"),
        SupportedLocaleOption("uk", "Українська"),
        SupportedLocaleOption("zh-CN", "简体中文"),
    )

    private val supportedCodes: Set<String> = supportedLocales.map { it.code }.toSet()

    fun isValidPreference(value: String?): Boolean =
        value == SYSTEM_LOCALE || (value != null && value in supportedCodes)

    fun normalizePreference(value: String?): String =
        if (isValidPreference(value)) value!! else SYSTEM_LOCALE

    fun applyLocale(preference: String) {
        val normalized = normalizePreference(preference)
        val localeList = if (normalized == SYSTEM_LOCALE) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(normalized)
        }
        AppCompatDelegate.setApplicationLocales(localeList)
    }
}
