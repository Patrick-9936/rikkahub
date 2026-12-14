package me.rerere.rikkahub.data.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import me.rerere.rikkahub.AppScope

/**
 * Прогресс «Помощник Рикка» (онбординг).
 *
 * Отдельный файл, а не поле в настройках: флаг проходимости — это не пользовательская
 * настройка, его нельзя потерять при сбросе настроек и не нужно гонять через нормализацию
 * `Settings`. Отдельный DataStore ещё и переживает «сбросить настройки к дефолту».
 *
 * [version] — версия сценария. Крупное обновление поднимает [CURRENT_VERSION], и мастер
 * показывается заново ровно один раз: старый `completed = true` без новой версии не считается.
 */
data class OnboardingState(
    val completed: Boolean = false,
    /** Версия сценария, на которой пользователь нажал «Готово» (0 — не проходил) */
    val version: Int = 0,
    /** Последний открытый шаг: мастер продолжается с него после смены языка/перезапуска */
    val lastStep: Int = 0,
) {
    /** Показывать ли мастер автоматически при запуске */
    val shouldAutoShow: Boolean
        get() = !completed || version < OnboardingStore.CURRENT_VERSION
}

private const val ONBOARDING_STORE_NAME = "onboarding"

@Volatile
private var onboardingDataStore: DataStore<Preferences>? = null

// Один процесс — один экземпляр на файл, иначе DataStore падает на блокировке
private val Context.onboardingStore: DataStore<Preferences>
    get() = onboardingDataStore ?: synchronized(OnboardingStore::class) {
        onboardingDataStore ?: createOnboardingDataStore(applicationContext).also { onboardingDataStore = it }
    }

private fun createOnboardingDataStore(context: Context): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        // Битый файл мастера не повод падать: пустые преференсы = «не проходил»
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        produceFile = { context.preferencesDataStoreFile(ONBOARDING_STORE_NAME) },
    )

class OnboardingStore internal constructor(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope,
) {
    constructor(context: Context, scope: AppScope) : this(context.onboardingStore, scope)

    companion object {
        /**
         * Версия сценария. Поднимай при крупном обновлении, чтобы мастер показался заново
         * (один раз) — история шагов при этом не сбрасывается.
         */
        const val CURRENT_VERSION = 1

        val COMPLETED = booleanPreferencesKey("completed")
        val VERSION = intPreferencesKey("version")
        val LAST_STEP = intPreferencesKey("last_step")
    }

    /**
     * `null` до первой читки с диска — по нему видно «ещё не знаем», и мастер не мигает
     * на холодном старте у тех, кто его уже прошёл.
     */
    val state: StateFlow<OnboardingState?> = dataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { preferences ->
            OnboardingState(
                completed = preferences[COMPLETED] ?: false,
                version = preferences[VERSION] ?: 0,
                lastStep = preferences[LAST_STEP] ?: 0,
            )
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** Записать «Готово»: мастер больше не всплывёт сам до следующей крупной версии. */
    suspend fun markCompleted() {
        dataStore.edit { preferences ->
            preferences[COMPLETED] = true
            preferences[VERSION] = CURRENT_VERSION
        }
    }

    /** @see markCompleted — версия для вызова из UI: переживает уход композиции */
    fun recordCompleted() {
        scope.launch { markCompleted() }
    }

    /** Запомнить шаг, чтобы вернуться на него после смены языка (активность пересоздаётся). */
    suspend fun recordStep(step: Int) {
        dataStore.edit { preferences -> preferences[LAST_STEP] = step.coerceAtLeast(0) }
    }

    /** @see recordStep */
    fun updateStep(step: Int) {
        scope.launch { recordStep(step) }
    }

    /** Начать заново — кнопка «пройти ещё раз» в настройках. */
    suspend fun reset() {
        dataStore.edit { preferences ->
            preferences[COMPLETED] = false
            preferences[VERSION] = 0
            preferences[LAST_STEP] = 0
        }
    }

    fun resetInBackground() {
        scope.launch { reset() }
    }

    /** Удобно для проверок «первый запуск вообще, а не после обновления». */
    suspend fun firstValue(): OnboardingState? = state.first()
}
