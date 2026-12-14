package me.rerere.rikkahub.ui.pages.onboarding

import android.Manifest
import android.content.Context
import android.os.Build
import me.rerere.ai.provider.ProviderSetting
import me.rerere.rikkahub.data.ai.tools.local.PermissionHelper
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getCurrentChatModel

/**
 * Пункт чек-листа на шаге «Проверка».
 *
 * Проверки намеренно лёгкие и синхронные: экран доктора собирает полный отчёт (~1900 строк
 * проверок, IO, сеть, Termux, Shizuku), а мастеру нужно четыре ответа за один кадр. Логика
 * «настроен ли провайдер» взята из `DoctorChecks.networkChecks`, чтобы два экрана не начали
 * врать друг другу.
 */
internal enum class OnboardingCheckId {
    /** Выбрана модель для чата */
    Model,

    /** Хотя бы один провайдер готов к работе */
    Provider,

    /** Разрешение на уведомления (API 33+), на старых версиях — не требуется */
    Permissions,

    /** Приложение исключено из оптимизации батареи */
    Battery,
}

internal data class OnboardingCheck(
    val id: OnboardingCheckId,
    val ok: Boolean,
)

internal fun evaluateOnboardingChecks(context: Context, settings: Settings): List<OnboardingCheck> =
    listOf(
        OnboardingCheck(
            id = OnboardingCheckId.Model,
            ok = settings.getCurrentChatModel() != null,
        ),
        OnboardingCheck(
            id = OnboardingCheckId.Provider,
            ok = settings.providers.any { it.isConfigured() },
        ),
        OnboardingCheck(
            id = OnboardingCheckId.Permissions,
            ok = hasNotificationPermission(context),
        ),
        OnboardingCheck(
            id = OnboardingCheckId.Battery,
            ok = PermissionHelper.ignoresBatteryOptimizations(context),
        ),
    )

/** Провайдер готов принимать запросы — та же трактовка, что в докторе. */
internal fun ProviderSetting.isConfigured(): Boolean = when (this) {
    is ProviderSetting.ApiKey -> enabled && apiKey.isNotBlank()
    is ProviderSetting.Account -> enabled && credential != null
    else -> enabled && models.isNotEmpty()
}

internal fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        PermissionHelper.hasRuntime(context, listOf(Manifest.permission.POST_NOTIFICATIONS))
