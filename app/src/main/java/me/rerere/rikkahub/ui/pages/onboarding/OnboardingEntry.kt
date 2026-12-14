package me.rerere.rikkahub.ui.pages.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.Screen
import me.rerere.rikkahub.data.datastore.OnboardingStore
import me.rerere.rikkahub.ui.context.LocalNavController
import org.koin.compose.koinInject

/**
 * Вход в мастер «Помощник Рикка» из настроек.
 *
 * Самодостаточная строка: открывает мастер в полноэкранном диалоге. Родителю не нужно ни
 * навигации, ни своего состояния — достаточно вставить `OnboardingEntry()` в список настроек
 * (например, в `SettingPreferencesUIPage`, первой карточкой).
 *
 * Переход в настройки провайдеров из шага 4 закрывает диалог и навигирует штатным путём,
 * поэтому чужой экран провайдеров править не пришлось.
 */
@Composable
fun OnboardingEntry(modifier: Modifier = Modifier) {
    val navController = LocalNavController.current
    val onboardingStore = koinInject<OnboardingStore>()
    val progress by onboardingStore.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }

    Surface(
        onClick = { open = true },
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.size(52.dp)) {
                MascotGlow(modifier = Modifier.fillMaxSize())
                RikkaMascot(state = MascotState.Idle, modifier = Modifier.fillMaxSize())
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.onboarding_entry_title),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(
                        if (progress?.completed == true) {
                            R.string.onboarding_entry_subtitle_done
                        } else {
                            R.string.onboarding_entry_subtitle
                        }
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = HugeIcons.ArrowRight01,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (open) {
        Dialog(
            onDismissRequest = { open = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            OnboardingScreen(
                modifier = Modifier.fillMaxSize(),
                startStep = if (progress?.completed == true) 0 else progress?.lastStep ?: 0,
                onOpenProviders = {
                    open = false
                    navController.navigate(Screen.SettingProvider)
                },
                onFinished = { open = false },
            )
        }
    }
}
