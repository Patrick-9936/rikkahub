package me.rerere.rikkahub.ui.pages.onboarding

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi

/**
 * Языки, для которых в проекте есть `values-*`.
 *
 * Метки — родные названия с флагом, как в существующих `language_*` строках: человек ищет
 * свой язык глазами, а не по коду локали.
 */
internal data class OnboardingLanguage(
    val tag: String,
    val label: String,
)

internal val ONBOARDING_LANGUAGES = listOf(
    OnboardingLanguage(tag = "en", label = "🇺🇸 English"),
    OnboardingLanguage(tag = "ru", label = "🇷🇺 Русский"),
    OnboardingLanguage(tag = "de", label = "🇩🇪 Deutsch"),
    OnboardingLanguage(tag = "zh", label = "🇨🇳 简体中文"),
    OnboardingLanguage(tag = "zh-TW", label = "🇨🇳 繁體中文"),
    OnboardingLanguage(tag = "ja", label = "🇯🇵 日本語"),
    OnboardingLanguage(tag = "ko", label = "🇰🇷 한국어"),
    OnboardingLanguage(tag = "th", label = "🇹🇭 ไทย"),
    OnboardingLanguage(tag = "ar", label = "🇸🇦 العربية"),
)

/** Переключение языка приложения через системный per-app locale живёт с Android 13 (API 33). */
internal val isPerAppLocaleSupported: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/** Текущая локаль приложения: `null` — не задана (системная) или платформа не умеет. */
internal fun currentAppLanguageTag(context: Context): String? =
    if (isPerAppLocaleSupported) readLanguageTagApi33(context) else null

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun readLanguageTagApi33(context: Context): String? =
    context.getSystemService(LocaleManager::class.java)
        ?.applicationLocales
        ?.takeIf { !it.isEmpty }
        ?.toLanguageTags()

/**
 * Применить язык. Активность пересоздаётся системой сама, мастер продолжит с сохранённого шага.
 *
 * @return `false` — платформа не умеет per-app locale (Android 12 и ниже). Тогда выбор
 * запоминается в UI, но применится только после подключения `androidx.appcompat`.
 */
internal fun applyAppLanguageTag(context: Context, tag: String): Boolean =
    if (isPerAppLocaleSupported) applyLanguageTagApi33(context, tag) else false

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun applyLanguageTagApi33(context: Context, tag: String): Boolean = runCatching {
    val manager = context.getSystemService(LocaleManager::class.java) ?: return false
    manager.applicationLocales = LocaleList.forLanguageTags(tag)
    true
}.getOrDefault(false)
