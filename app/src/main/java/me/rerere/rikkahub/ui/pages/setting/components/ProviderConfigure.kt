package me.rerere.rikkahub.ui.pages.setting.components

import android.content.Context
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.reflect.KClass
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.provider.ClaudePromptCacheTtl
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.OpenRouterRouting
import me.rerere.ai.provider.ProviderSetting
import me.rerere.ai.provider.ProviderQuota
import me.rerere.ai.provider.UsageWindow
import me.rerere.ai.provider.supportsQuota
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.ArrowRight01
import me.rerere.hugeicons.stroke.Cancel01
import me.rerere.hugeicons.stroke.Copy01
import me.rerere.hugeicons.stroke.DashboardSpeed02
import me.rerere.hugeicons.stroke.Delete01
import me.rerere.hugeicons.stroke.Edit01
import me.rerere.oauth.CustomTabsOAuthAuthorizationLauncher
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.ai.account.AccountLoginStatus
import me.rerere.rikkahub.data.ai.account.ChatGPTAuth
import me.rerere.rikkahub.data.ai.account.ProviderAccountManager
import me.rerere.rikkahub.data.datastore.DEFAULT_PROVIDERS
import me.rerere.hugeicons.stroke.FileImport
import me.rerere.hugeicons.stroke.Login03
import me.rerere.hugeicons.stroke.Logout03
import me.rerere.hugeicons.stroke.Refresh03
import me.rerere.hugeicons.stroke.UserCircle
import me.rerere.hugeicons.stroke.View
import me.rerere.hugeicons.stroke.ViewOff
import me.rerere.llamacpp.LlamaCppCatalog
import me.rerere.llamacpp.LlamaCppCatalogEntry
import me.rerere.locallm.LocalRuntime
import me.rerere.locallm.litert.LiteRtCatalog
import me.rerere.locallm.litert.LiteRtCatalogEntry
import me.rerere.rikkahub.data.remote.HuggingFaceModelSearch
import me.rerere.rikkahub.ui.components.ai.longLabel
import me.rerere.rikkahub.ui.components.ai.rememberProviderQuota
import me.rerere.rikkahub.ui.components.ui.CardGroup
import me.rerere.rikkahub.ui.components.ui.CardGroupIcon
import me.rerere.rikkahub.ui.components.ui.CardGroupScope
import me.rerere.rikkahub.ui.components.ui.ConnectedChoiceButtons
import me.rerere.rikkahub.ui.components.ui.ConnectedChoiceLabel
import me.rerere.rikkahub.ui.components.ui.switchItem
import me.rerere.rikkahub.ui.context.LocalToaster
import me.rerere.rikkahub.ui.pages.setting.locallm.SettingLocalLlmViewModel
import me.rerere.rikkahub.ui.theme.JetbrainsMono
import me.rerere.ui.toast.ToastType
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import androidx.compose.material3.OutlinedButton
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.time.toJavaInstant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.rerere.rikkahub.utils.toMessageTimeString
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@Composable
fun ProviderConfigure(
    provider: ProviderSetting,
    modifier: Modifier = Modifier,
    allowTypeSwitch: Boolean = false,
    // Курсор сразу в поле ключа: после выбора готового провайдера это единственное, что осталось
    keyFocusRequester: FocusRequester? = null,
    onEdit: (provider: ProviderSetting) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier
    ) {
        provider.description()

        CardGroup {
            // 提供商创建后类型就定死了，只有模型的提供商覆盖可以换类型
            if (allowTypeSwitch) {
                formItem {
                    ConnectedChoiceButtons(
                        options = ProviderSetting.Types,
                        selected = provider::class,
                        onSelect = { onEdit(provider.convertTo(it)) },
                    ) { type, selected ->
                        ConnectedChoiceLabel(text = type.simpleName ?: "", selected = selected)
                    }
                }
            }
            switchItem(
                checked = provider.enabled,
                onCheckedChange = { onEdit(provider.copyProvider(enabled = it)) },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_enable)) },
            )
        }

        when (provider) {
            is ProviderSetting.OpenAI -> {
                ProviderConfigureOpenAI(provider, onEdit, keyFocusRequester)
            }

            is ProviderSetting.Google -> {
                ProviderConfigureGoogle(provider, onEdit, keyFocusRequester)
            }

            is ProviderSetting.Claude -> {
                ProviderConfigureClaude(provider, onEdit, keyFocusRequester)
            }

            is ProviderSetting.AICore -> {
                ProviderConfigureAICore(provider, onEdit)
            }

            is ProviderSetting.LiteRtLocal -> {
                ProviderConfigureLiteRT(provider, onEdit)
            }

            is ProviderSetting.LlamaCppLocal -> {
                ProviderConfigureLlamaCpp(provider, onEdit)
            }

            // 账号类：ChatGPT 的登录/用量就在这一页，Grok/Codex/Gemini 各有自己的配置页
            is ProviderSetting.ChatGPT -> ProviderConfigureAccount(
                provider = provider,
                onEdit = onEdit,
                serviceName = "ChatGPT",
                plan = provider.credential?.plan?.let { "ChatGPT ${ChatGPTAuth.planDisplayName(it)}" },
                disclaimer = stringResource(R.string.setting_provider_page_chatgpt_disclaimer),
            )

            is ProviderSetting.Grok -> Unit
            is ProviderSetting.Codex -> Unit
            is ProviderSetting.GeminiOAuth -> Unit
        }
    }
}

fun ProviderSetting.convertTo(type: KClass<out ProviderSetting>): ProviderSetting {
    if (this::class == type) return this

    // 账号凭据不能带到可以自填地址的类型上，从账号类转过来时 key、地址和额度查询都用目标类型的默认值
    val source = this as? ProviderSetting.ApiKey
    val apiKey = source?.apiKey.orEmpty()
    val targetDefaultBaseUrl = when (type) {
        ProviderSetting.OpenAI::class -> ProviderSetting.OpenAI().baseUrl
        ProviderSetting.Google::class -> ProviderSetting.Google().baseUrl
        ProviderSetting.Claude::class -> ProviderSetting.Claude().baseUrl
        ProviderSetting.AICore::class -> ""
        else -> error("Unsupported provider type: $type")
    }
    val convertedBaseUrl = source?.baseUrl?.convertToTargetBaseUrl(targetDefaultBaseUrl) ?: targetDefaultBaseUrl

    val converted: ProviderSetting = when (type) {
        ProviderSetting.OpenAI::class -> ProviderSetting.OpenAI(
            id = this.id, enabled = this.enabled, name = this.name, models = this.models,
            customHeaders = this.customHeaders, builtIn = this.builtIn,
            description = this.description, shortDescription = this.shortDescription,
            apiKey = apiKey, baseUrl = convertedBaseUrl
        )
        ProviderSetting.Google::class -> ProviderSetting.Google(
            id = this.id, enabled = this.enabled, name = this.name, models = this.models,
            customHeaders = this.customHeaders, builtIn = this.builtIn,
            description = this.description, shortDescription = this.shortDescription,
            apiKey = apiKey, baseUrl = convertedBaseUrl
        )
        ProviderSetting.Claude::class -> ProviderSetting.Claude(
            id = this.id, enabled = this.enabled, name = this.name, models = this.models,
            customHeaders = this.customHeaders, builtIn = this.builtIn,
            description = this.description, shortDescription = this.shortDescription,
            apiKey = apiKey, baseUrl = convertedBaseUrl
        )

        // 本地推理没有 API key 和地址，只保留标识和模型
        ProviderSetting.AICore::class -> ProviderSetting.AICore(
            id = this.id,
            enabled = this.enabled,
            name = this.name,
            models = this.models,
            builtIn = this.builtIn,
            description = this.description,
            shortDescription = this.shortDescription,
        )

        else -> error("Unsupported provider type: $type")
    }
    // 沿用用户配的额度查询
    return if (converted is ProviderSetting.ApiKey && source != null) {
        converted.withQuotaQuery(source.quotaQuery)
    } else {
        converted
    }
}

internal fun ProviderSetting.ApiKey.defaultBaseUrlForReset(): String {
    val defaultProvider = DEFAULT_PROVIDERS.find { it.id == id }
    if (defaultProvider is ProviderSetting.ApiKey && defaultProvider::class == this::class) {
        return defaultProvider.baseUrl
    }
    return when (this) {
        is ProviderSetting.OpenAI -> ProviderSetting.OpenAI().baseUrl
        is ProviderSetting.Google -> ProviderSetting.Google().baseUrl
        is ProviderSetting.Claude -> ProviderSetting.Claude().baseUrl
    }
}

internal fun ProviderSetting.ApiKey.isUsingDefaultBaseUrl(): Boolean = baseUrl == defaultBaseUrlForReset()

/**
 * Провайдер заполнен достаточно, чтобы его можно было включить: есть ключ, есть аккаунт
 * или есть локальные модели. Флаг `enabled` здесь намеренно не смотрится — решают вызывающие:
 * «включить самому, если человек выключил» и «показать кнопку Настроить».
 */
internal fun ProviderSetting.isReadyToEnable(): Boolean = when (this) {
    is ProviderSetting.ApiKey -> apiKey.isNotBlank()
    is ProviderSetting.Account -> credential != null
    else -> models.isNotEmpty()
}


// 地址不是默认值时，输入框右侧出现的恢复默认按钮
private fun resetBaseUrlButton(
    provider: ProviderSetting.ApiKey,
    onReset: () -> Unit,
): (@Composable () -> Unit)? {
    if (provider.isUsingDefaultBaseUrl()) return null
    return {
        IconButton(onClick = onReset) {
            Icon(
                imageVector = HugeIcons.Refresh03,
                contentDescription = stringResource(R.string.setting_model_page_reset_to_default),
            )
        }
    }
}

private fun String.convertToTargetBaseUrl(targetDefaultBaseUrl: String): String {
    val sourceUrl = this.toHttpUrlOrNull() ?: return this
    val sourceHost = sourceUrl.host.lowercase()
    if (sourceHost in OFFICIAL_PROVIDER_HOSTS) return targetDefaultBaseUrl
    val targetUrl = targetDefaultBaseUrl.toHttpUrlOrNull() ?: return this
    val convertedPath = sourceUrl.encodedPath.convertToTargetPath(targetUrl.encodedPath)
    return sourceUrl.newBuilder().encodedPath(convertedPath).build().toString()
}

private fun String.convertToTargetPath(targetPath: String): String {
    val source = this.normalizePath()
    val target = targetPath.normalizePath()
    val replaced = when {
        source.lowercase().endsWith(V1_BETA_SUFFIX) -> source.dropLast(V1_BETA_SUFFIX.length) + target
        source.lowercase().endsWith(V1_SUFFIX) -> source.dropLast(V1_SUFFIX.length) + target
        source.isBlank() -> target
        else -> source + target
    }
    return replaced.normalizePath()
}

private fun String.normalizePath(): String {
    val value = this.trim()
    if (value.isEmpty() || value == "/") return ""
    val path = if (value.startsWith("/")) value else "/$value"
    return path.trimEnd('/')
}

private fun String.isValidBaseUrl(): Boolean = this.toHttpUrlOrNull() != null

/**
 * Обрезка краёв у текстовых полей провайдера — один раз, на сохранении.
 *
 * Раньше trim() стоял в onValueChange каждого поля: пробел, набранный в конце имени или
 * адреса, исчезал сразу после ввода, строка становилась короче, и курсор прыгал в конец —
 * набор шёл «назад». Поле теперь показывает ровно то, что набрано, а лишние края срезаются
 * здесь, когда значение уходит в настройки.
 */
internal fun ProviderSetting.trimmedForSave(): ProviderSetting =
    when (val named = copyProvider(name = name.trim())) {
        is ProviderSetting.OpenAI -> named.copy(
            apiKey = named.apiKey.trim(),
            baseUrl = named.baseUrl.trim(),
            chatCompletionsPath = named.chatCompletionsPath.trim(),
            responsesPath = named.responsesPath.trim(),
        )

        is ProviderSetting.Claude -> named.copy(
            apiKey = named.apiKey.trim(),
            baseUrl = named.baseUrl.trim(),
        )

        is ProviderSetting.Google -> named.copy(
            apiKey = named.apiKey.trim(),
            baseUrl = named.baseUrl.trim(),
            serviceAccountEmail = named.serviceAccountEmail.trim(),
            privateKey = named.privateKey.trim(),
            location = named.location.trim(),
            projectId = named.projectId.trim(),
        )

        else -> named
    }

private const val OPENAI_OFFICIAL_HOST = "api.openai.com"
private const val GOOGLE_OFFICIAL_HOST = "generativelanguage.googleapis.com"
private const val CLAUDE_OFFICIAL_HOST = "api.anthropic.com"
private const val V1_SUFFIX = "/v1"
private const val V1_BETA_SUFFIX = "/v1beta"
private val OFFICIAL_PROVIDER_HOSTS = setOf(
    OPENAI_OFFICIAL_HOST,
    GOOGLE_OFFICIAL_HOST,
    CLAUDE_OFFICIAL_HOST
)

// 标题在上、输入框在下的表单项；secret 为 true 时默认遮住内容，右侧是显示/隐藏按钮
private fun CardGroupScope.textFieldItem(
    @StringRes label: Int,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean = true,
    isError: Boolean = false,
    secret: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    monospace: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    // Поле можно сфокусировать снаружи — короткий путь «выбрал провайдера → вставил ключ»
    focusRequester: FocusRequester? = null,
    // Плашка над полем (например «Вставить из буфера»)
    aboveField: (@Composable () -> Unit)? = null,
) = formItem(
    headlineContent = { Text(stringResource(label)) },
) {
    var visible by remember { mutableStateOf(false) }
    if (focusRequester != null) {
        LaunchedEffect(focusRequester) {
            // Шит выезжает анимацией: запрос фокуса до первого кадра теряется
            delay(180)
            runCatching { focusRequester.requestFocus() }
        }
    }
    aboveField?.invoke()
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            // Края подрезаем на выходе из поля, а не на каждом символе: trim() в
            // onValueChange съедал только что набранный пробел, строка становилась короче
            // и курсор прыгал в конец — набор «шёл назад»
            .onFocusChanged { focus ->
                if (!focus.isFocused) {
                    val trimmed = value.trim()
                    if (trimmed != value) onValueChange(trimmed)
                }
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        enabled = enabled,
        isError = isError,
        minLines = minLines,
        maxLines = maxLines,
        shape = MaterialTheme.shapes.medium,
        // Карточка группы уже рисует рамку: вторая рамка у самого поля давала
        // «карточку в карточке». Поле — заливка внутри карточки, обводка только по фокусу.
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = Color.Transparent,
            disabledBorderColor = Color.Transparent,
        ),
        textStyle = if (monospace) {
            MaterialTheme.typography.bodySmall.copy(fontFamily = JetbrainsMono)
        } else LocalTextStyle.current,
        supportingText = supportingText,
        visualTransformation = if (secret && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (secret) {
            {
                IconButton(onClick = { visible = !visible }) {
                    Icon(if (visible) HugeIcons.ViewOff else HugeIcons.View, contentDescription = null)
                }
            }
        } else trailingIcon,
    )
}

private fun CardGroupScope.nameItem(
    provider: ProviderSetting,
    onEdit: (ProviderSetting) -> Unit,
) = textFieldItem(
    label = R.string.setting_provider_page_name,
    value = provider.name,
    onValueChange = { onEdit(provider.copyProvider(name = it)) },
)

// Поле ключа — самая частая остановка при настройке. Кроме самого поля:
// • плашка «Вставить из буфера», если в буфере уже лежит ключ (его только что скопировали);
// • возможность сфокусировать поле снаружи, чтобы не искать его после выбора провайдера.
//
// ВАЖНО: не @Composable. `CardGroup(content)` принимает обычную лямбду
// `CardGroupScope.() -> Unit`, поэтому композаблы внутри неё вызывать нельзя.
// Буфер читается снаружи, через [rememberClipboardApiKey], и приходит готовым.
private fun CardGroupScope.apiKeyItem(
    apiKey: String,
    onValueChange: (String) -> Unit,
    focusRequester: FocusRequester? = null,
    clipboardKey: String? = null,
) {
    // Поле уже заполнено — плашка только мешает: ключ, который в нём лежит, и есть этот ключ
    val suggestion = clipboardKey?.takeIf { apiKey.isBlank() }
    val aboveField: (@Composable () -> Unit)? = if (suggestion != null) {
        {
            PasteApiKeyBanner(
                key = suggestion,
                onPaste = { onValueChange(suggestion) },
            )
        }
    } else {
        null
    }
    textFieldItem(
        label = R.string.setting_provider_page_api_key,
        value = apiKey,
        // Без trim(): ключ, вставленный с переводом строки в конце, подрежется при уходе из поля
        onValueChange = onValueChange,
        secret = true,
        maxLines = 3,
        focusRequester = focusRequester,
        aboveField = aboveField,
    )
}

/** Ключ из буфера, прочитанный один раз при появлении формы. */
@Composable
private fun rememberClipboardApiKey(): String? {
    val context = LocalContext.current
    var clipboardKey by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { clipboardKey = readClipboardApiKey(context) }
    return clipboardKey
}

@Composable
private fun PasteApiKeyBanner(
    key: String,
    onPaste: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onPaste,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = HugeIcons.Copy01,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(R.string.setting_provider_page_paste_from_clipboard, key.maskApiKey()),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// Ключи разных вендоров: sk-…, AIza…, gsk_…, xai-…, hf_… Плюс запасной вариант —
// длинный токен без пробелов, который вендор никак не пометил.
private val API_KEY_PREFIXES = listOf("sk-", "sk_", "AIza", "gsk_", "xai-", "hf_", "or-", "r8_", "ak-")

internal fun looksLikeApiKey(raw: String): Boolean {
    val text = raw.trim()
    if (text.isEmpty() || text.length > 512) return false
    if (text.any { it.isWhitespace() } || text.contains('\n')) return false
    val tokenChars = text.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }
    if (!tokenChars) return false
    return (API_KEY_PREFIXES.any { text.startsWith(it) } && text.length >= 12) || text.length >= 24
}

// В плашке не нужен весь ключ: хватает узнаваемого начала и хвоста
internal fun String.maskApiKey(): String =
    if (length <= 12) "…" else "${take(6)}…${takeLast(4)}"

private fun readClipboardApiKey(context: Context): String? = runCatching {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        ?: return null
    val clip = clipboard.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    val text = clip.getItemAt(0).coerceToText(context)?.toString()?.trim().orEmpty()
    text.takeIf { looksLikeApiKey(it) }
}.getOrNull()

/**
 * Что делать с ошибкой проверки соединения.
 *
 * Голый `401` человеку ничего не говорит: он видит код и не знает, ключ не тот, аккаунт пустой
 * или модель не та. Возвращаем понятное действие; `null` — ошибка не опознана, показываем
 * исходный текст как есть.
 */
@Composable
internal fun providerErrorAdvice(message: String?, modelName: String?): String? {
    val text = message?.lowercase() ?: return null
    val model = modelName?.takeIf { it.isNotBlank() }
    val keyRejected = listOf(
        "401", "403", "unauthorized", "invalid api key", "invalid_api_key",
        "api key not valid", "api_key_invalid", "permission_denied", "authentication",
    ).any { text.contains(it) }
    return when {
        keyRejected -> if (model != null) {
            stringResource(R.string.setting_provider_page_error_invalid_key, model)
        } else {
            stringResource(R.string.setting_provider_page_error_invalid_key_noname)
        }

        listOf("429", "quota", "rate limit", "insufficient balance").any { text.contains(it) } ->
            stringResource(R.string.setting_provider_page_error_quota)

        listOf("404", "not found", "not_found", "does not exist", "no such model").any { text.contains(it) } ->
            model?.let { stringResource(R.string.setting_provider_page_error_model_missing, it) }

        listOf(
            "timeout", "timed out", "failed to connect", "unable to resolve host",
            "unknownhost", "ssl", "unexpected end of stream",
        ).any { text.contains(it) } -> stringResource(R.string.setting_provider_page_error_network)

        else -> null
    }
}


@Composable
private fun ProviderConfigureOpenAI(
    provider: ProviderSetting.OpenAI,
    onEdit: (provider: ProviderSetting) -> Unit,
    keyFocusRequester: FocusRequester? = null,
) {
    val toaster = LocalToaster.current
    val responseAPIWarning = stringResource(R.string.setting_provider_page_response_api_warning)

    val clipboardKey = rememberClipboardApiKey()

    CardGroup {
        nameItem(provider, onEdit)
        apiKeyItem(provider.apiKey, { onEdit(provider.copy(apiKey = it)) }, keyFocusRequester, clipboardKey)
        textFieldItem(
            label = R.string.setting_provider_page_api_base_url,
            value = provider.baseUrl,
            onValueChange = { onEdit(provider.copy(baseUrl = it)) },
            isError = provider.baseUrl.isNotBlank() && !provider.baseUrl.isValidBaseUrl(),
            trailingIcon = resetBaseUrlButton(provider) {
                onEdit(provider.copy(baseUrl = provider.defaultBaseUrlForReset()))
            },
        )
        textFieldItem(
            label = R.string.setting_provider_page_api_path,
            value = if (provider.useResponseApi) provider.responsesPath else provider.chatCompletionsPath,
            onValueChange = {
                onEdit(
                    if (provider.useResponseApi) {
                        provider.copy(responsesPath = it)
                    } else {
                        provider.copy(chatCompletionsPath = it)
                    }
                )
            },
            enabled = !provider.builtIn,
        )
    }

    CardGroup {
        switchItem(
            checked = provider.useResponseApi,
            onCheckedChange = {
                onEdit(provider.copy(useResponseApi = it))
                if (it && provider.baseUrl.toHttpUrlOrNull()?.host != "api.openai.com") {
                    toaster.show(message = responseAPIWarning, type = ToastType.Warning)
                }
            },
            headlineContent = { Text(stringResource(R.string.setting_provider_page_response_api)) },
        )
        switchItem(
            checked = provider.includeHistoryReasoning,
            onCheckedChange = { onEdit(provider.copy(includeHistoryReasoning = it)) },
            headlineContent = { Text(stringResource(R.string.setting_provider_page_include_history_reasoning)) },
        )
    }

    // OpenRouter is the only OpenAI-compatible host where this does anything: it gates the
    // cache_control breakpoints required by Anthropic/Gemini/Qwen models routed through it.
    // Other models on OpenRouter cache automatically regardless.
    if (provider.baseUrl.toHttpUrlOrNull()?.host == "openrouter.ai") {
        CardGroup {
            switchItem(
                checked = provider.promptCaching,
                onCheckedChange = { onEdit(provider.copy(promptCaching = it)) },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_claude_prompt_caching)) },
            )
        }
        OpenRouterRoutingSection(
            routing = provider.routing,
            onChange = { onEdit(provider.copy(routing = it)) },
        )
    }
}

@Composable
private fun OpenRouterRoutingSection(
    routing: OpenRouterRouting,
    onChange: (OpenRouterRouting) -> Unit,
) {
    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
    Text("OpenRouter routing", style = MaterialTheme.typography.titleSmall)

    // Sort
    val sortOptions = listOf(null, "price", "throughput", "latency")
    val sortLabels = listOf("Auto", "Price", "Throughput", "Latency")
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        sortOptions.forEachIndexed { index, option ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = index, count = sortOptions.size),
                selected = routing.sort == option,
                onClick = { onChange(routing.copy(sort = option)) },
                label = {
                    // Equal-width segments are ~1/4 of the row, so the longest label
                    // ("Throughput") would wrap to two lines and break the pill on
                    // narrow screens. Keep it single-line and shrink to fit instead.
                    Text(
                        sortLabels[index],
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        autoSize = TextAutoSize.StepBased(
                            minFontSize = 9.sp,
                            maxFontSize = 14.sp,
                            stepSize = 1.sp,
                        ),
                    )
                },
            )
        }
    }

    CommaListField(
        items = routing.order,
        onItemsChange = { onChange(routing.copy(order = it)) },
        label = "Provider order (slugs, comma-separated)",
        placeholder = { Text("anthropic, google-vertex") },
    )
    CommaListField(
        items = routing.only,
        onItemsChange = { onChange(routing.copy(only = it)) },
        label = "Only these providers",
    )
    CommaListField(
        items = routing.ignore,
        onItemsChange = { onChange(routing.copy(ignore = it)) },
        label = "Ignore these providers",
    )
    CommaListField(
        items = routing.fallbackModels,
        onItemsChange = { onChange(routing.copy(fallbackModels = it)) },
        label = "Fallback models (ids, comma-separated)",
        placeholder = { Text("anthropic/claude-sonnet-4.5, deepseek/deepseek-chat") },
        supportingText = { Text("Tried in order when the primary model is down, rate-limited, or refuses") },
    )

    RoutingToggle("Allow fallbacks beyond the list", routing.allowFallbacks) {
        onChange(routing.copy(allowFallbacks = it))
    }
    RoutingToggle("Require providers to support all parameters", routing.requireParameters) {
        onChange(routing.copy(requireParameters = it))
    }
    RoutingToggle("Block data-collecting providers", routing.dataCollection == "deny") {
        onChange(routing.copy(dataCollection = if (it) "deny" else null))
    }
    RoutingToggle("Zero Data Retention only", routing.zdr) {
        onChange(routing.copy(zdr = it))
    }

    Text(
        "Max price (USD per 1M tokens). Leave empty or tap the clear icon for no price limit.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // Local edit buffers so a partial decimal entry ("0.") isn't snapped away while typing:
    // the parsed Double drives routing, the raw text drives the field.
    var promptPriceText by remember { mutableStateOf(routing.maxPricePrompt?.toString() ?: "") }
    var completionPriceText by remember { mutableStateOf(routing.maxPriceCompletion?.toString() ?: "") }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = promptPriceText,
            onValueChange = {
                promptPriceText = it
                onChange(routing.copy(maxPricePrompt = it.toDoubleOrNull()))
            },
            label = { Text("Max $/1M prompt") },
            singleLine = true,
            trailingIcon = {
                if (promptPriceText.isNotEmpty()) {
                    IconButton(onClick = {
                        promptPriceText = ""
                        onChange(routing.copy(maxPricePrompt = null))
                    }) {
                        Icon(HugeIcons.Cancel01, contentDescription = stringResource(R.string.accessibility_clear_text))
                    }
                }
            },
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = completionPriceText,
            onValueChange = {
                completionPriceText = it
                onChange(routing.copy(maxPriceCompletion = it.toDoubleOrNull()))
            },
            label = { Text("Max $/1M completion") },
            singleLine = true,
            trailingIcon = {
                if (completionPriceText.isNotEmpty()) {
                    IconButton(onClick = {
                        completionPriceText = ""
                        onChange(routing.copy(maxPriceCompletion = null))
                    }) {
                        Icon(HugeIcons.Cancel01, contentDescription = stringResource(R.string.accessibility_clear_text))
                    }
                }
            },
            modifier = Modifier.weight(1f),
        )
    }

    CommaListField(
        items = routing.quantizations,
        onItemsChange = { onChange(routing.copy(quantizations = it)) },
        label = "Quantizations (e.g. fp8, fp16)",
    )
}

// Список строк, набранный через запятую.
//
// Поле показывает ровно набранный текст, наружу уходит разобранный список. Раньше значение
// шло в обе стороны сразу (value = listToText(list), onValueChange = list -> textToList(it)):
// хвостовая запятая разбиралась в пустой элемент, отфильтровывалась, и символ исчезал из
// поля вместе с позицией курсора — запятую было не набрать.
@Composable
private fun CommaListField(
    items: List<String>,
    onItemsChange: (List<String>) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
) {
    var text by remember { mutableStateOf(items.toCommaText()) }
    // Снаружи пришло другое значение (сброс, смена провайдера) — подхватываем. Своё эхо
    // после разбора списка не возвращаем: пока идёт набор, источник правды — текст в поле.
    LaunchedEffect(items) {
        val external = items.toCommaText()
        if (external != text.toCommaList().toCommaText()) text = external
    }
    OutlinedTextField(
        value = text,
        onValueChange = { typed ->
            text = typed
            onItemsChange(typed.toCommaList())
        },
        label = { Text(label) },
        placeholder = placeholder,
        supportingText = supportingText,
        // Канонический вид («a, b» вместо «a ,b») — когда поле отпустили
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focus ->
                if (!focus.isFocused) {
                    val canonical = text.toCommaList().toCommaText()
                    if (canonical != text) text = canonical
                }
            },
    )
}

private fun List<String>.toCommaText(): String = joinToString(", ")

private fun String.toCommaList(): List<String> =
    split(",").map { it.trim() }.filter { it.isNotEmpty() }

@Composable
private fun RoutingToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// 账号类提供商：登录状态、用量和说明
@Composable
private fun ProviderConfigureAccount(
    provider: ProviderSetting.Account,
    onEdit: (provider: ProviderSetting) -> Unit,
    serviceName: String,
    plan: String?,
    disclaimer: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accountManager = koinInject<ProviderAccountManager>()
    val loginStatus by accountManager.loginStatus.collectAsStateWithLifecycle()
    val status = loginStatus[provider.id]
    val credential = provider.credential

    CardGroup {
        nameItem(provider, onEdit)
    }

    CardGroup(title = { Text(stringResource(R.string.setting_provider_page_account)) }) {
        if (credential != null) {
            item(
                leadingContent = { CardGroupIcon(HugeIcons.UserCircle) },
                supportingContent = plan?.let { { Text(it) } },
                headlineContent = { Text(credential.email ?: stringResource(R.string.setting_provider_page_signed_in)) },
            )
            item(
                onClick = { scope.launch { accountManager.logout(provider.id) } },
                leadingContent = {
                    CardGroupIcon(
                        icon = HugeIcons.Logout03,
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    )
                },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_sign_out)) },
            )
        } else if (status is AccountLoginStatus.DeviceCode) {
            item(
                onClick = { CustomTabsOAuthAuthorizationLauncher.launch(context, status.verificationUrl) },
                leadingContent = { ContainedLoadingIndicator(modifier = Modifier.size(40.dp)) },
                overlineContent = { Text(stringResource(R.string.setting_provider_page_device_code_hint)) },
                supportingContent = { Text(stringResource(R.string.setting_provider_page_device_code_reopen)) },
                headlineContent = {
                    Text(
                        text = status.userCode,
                        style = MaterialTheme.typography.headlineSmallEmphasized,
                        fontFamily = JetbrainsMono,
                    )
                },
            )
            item(
                onClick = { accountManager.cancelLogin(provider.id) },
                leadingContent = { CardGroupIcon(HugeIcons.Cancel01) },
                headlineContent = { Text(stringResource(R.string.cancel)) },
            )
        } else if (status == AccountLoginStatus.Authorizing) {
            item(
                onClick = { accountManager.cancelLogin(provider.id) },
                leadingContent = { ContainedLoadingIndicator(modifier = Modifier.size(40.dp)) },
                supportingContent = { Text(stringResource(R.string.setting_provider_page_waiting_authorization_desc)) },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_waiting_authorization)) },
            )
        } else {
            item(
                onClick = { accountManager.startLogin(provider.id, context) },
                leadingContent = { CardGroupIcon(HugeIcons.Login03) },
                supportingContent = (status as? AccountLoginStatus.Failed)?.let { failed ->
                    { Text(failed.message, color = MaterialTheme.colorScheme.error) }
                },
                trailingContent = { Icon(HugeIcons.ArrowRight01, contentDescription = null) },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_sign_in_with, serviceName)) },
            )
        }
    }

    if (provider.supportsQuota) {
        AccountUsage(provider)
    }

    Text(
        text = disclaimer,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

// 订阅用量：每个窗口一条进度和重置时间
@Composable
private fun AccountUsage(provider: ProviderSetting.Account) {
    val result = rememberProviderQuota(provider)
    val limits = result?.getOrNull() as? ProviderQuota.UsageLimits
    CardGroup(title = { Text(stringResource(R.string.setting_provider_page_usage)) }) {
        when {
            result == null -> item(
                leadingContent = { ContainedLoadingIndicator(modifier = Modifier.size(40.dp)) },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_usage_loading)) },
            )

            limits == null -> item(
                leadingContent = { CardGroupIcon(HugeIcons.DashboardSpeed02) },
                supportingContent = {
                    Text(
                        text = result.exceptionOrNull()?.message.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_usage_failed)) },
            )

            limits.windows.isEmpty() -> item(
                leadingContent = { CardGroupIcon(HugeIcons.DashboardSpeed02) },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_usage_none)) },
            )

            else -> limits.windows.forEach { window ->
                val reached = limits.limitReached || window.usedPercent >= 100
                formItem(
                    headlineContent = { Text(window.longLabel()) },
                    supportingContent = window.resetsAt?.let { resetsAt ->
                        {
                            val time = LocalDateTime.ofInstant(resetsAt.toJavaInstant(), ZoneId.systemDefault())
                            Text(stringResource(R.string.setting_provider_page_usage_resets, time.toMessageTimeString()))
                        }
                    },
                    trailingContent = {
                        Text(
                            text = "${window.usedPercent.roundToInt()}%",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = if (reached) MaterialTheme.colorScheme.error else Color.Unspecified,
                        )
                    },
                ) {
                    LinearWavyProgressIndicator(
                        progress = { (window.usedPercent / 100).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (reached) MaterialTheme.colorScheme.error else ProgressIndicatorDefaults.linearColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderConfigureClaude(
    provider: ProviderSetting.Claude,
    onEdit: (provider: ProviderSetting) -> Unit,
    keyFocusRequester: FocusRequester? = null,
) {
    val clipboardKey = rememberClipboardApiKey()

    CardGroup {
        nameItem(provider, onEdit)
        apiKeyItem(provider.apiKey, { onEdit(provider.copy(apiKey = it)) }, keyFocusRequester, clipboardKey)
        textFieldItem(
            label = R.string.setting_provider_page_api_base_url,
            value = provider.baseUrl,
            onValueChange = { onEdit(provider.copy(baseUrl = it)) },
            isError = provider.baseUrl.isNotBlank() && !provider.baseUrl.isValidBaseUrl(),
            trailingIcon = resetBaseUrlButton(provider) {
                onEdit(provider.copy(baseUrl = provider.defaultBaseUrlForReset()))
            },
        )
    }

    CardGroup {
        switchItem(
            checked = provider.promptCaching,
            onCheckedChange = { onEdit(provider.copy(promptCaching = it)) },
            headlineContent = { Text(stringResource(R.string.setting_provider_page_claude_prompt_caching)) },
        )
        if (provider.promptCaching) {
            formItem(
                headlineContent = { Text(stringResource(R.string.setting_provider_page_claude_prompt_cache_ttl)) },
            ) {
                ConnectedChoiceButtons(
                    options = ClaudePromptCacheTtl.entries,
                    selected = provider.promptCacheTtl,
                    onSelect = { onEdit(provider.copy(promptCacheTtl = it)) },
                ) { ttl, selected ->
                    ConnectedChoiceLabel(
                        text = when (ttl) {
                            ClaudePromptCacheTtl.FIVE_MINUTES -> stringResource(R.string.setting_provider_page_claude_prompt_cache_ttl_5m)
                            ClaudePromptCacheTtl.ONE_HOUR -> stringResource(R.string.setting_provider_page_claude_prompt_cache_ttl_1h)
                        },
                        selected = selected,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProviderConfigureGoogle(
    provider: ProviderSetting.Google,
    onEdit: (provider: ProviderSetting) -> Unit,
    keyFocusRequester: FocusRequester? = null,
) {
    val context = LocalContext.current
    val toaster = LocalToaster.current
    val serviceAccountJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        try {
            val content = context.contentResolver.openInputStream(uri)
                ?.bufferedReader()
                ?.readText()
                ?: return@rememberLauncherForActivityResult
            val json = Json.parseToJsonElement(content).jsonObject
            onEdit(
                provider.copy(
                    projectId = json["project_id"]?.jsonPrimitive?.contentOrNull?.ifEmpty { null } ?: provider.projectId,
                    serviceAccountEmail = json["client_email"]?.jsonPrimitive?.contentOrNull?.ifEmpty { null } ?: provider.serviceAccountEmail,
                    privateKey = json["private_key"]?.jsonPrimitive?.contentOrNull?.ifEmpty { null } ?: provider.privateKey,
                )
            )
            toaster.show(context.getString(R.string.provider_account_imported), type = ToastType.Success)
        } catch (e: Exception) {
            toaster.show(
                context.getString(R.string.provider_account_import_failed, e.message ?: e.toString()),
                type = ToastType.Error,
            )
        }
    }
    val useServiceAccount = provider.vertexAI && provider.useServiceAccount

    val clipboardKey = rememberClipboardApiKey()

    CardGroup {
        nameItem(provider, onEdit)
        if (!useServiceAccount) {
            apiKeyItem(provider.apiKey, { onEdit(provider.copy(apiKey = it)) }, keyFocusRequester, clipboardKey)
        }
        if (!provider.vertexAI) {
            textFieldItem(
                label = R.string.setting_provider_page_api_base_url,
                value = provider.baseUrl,
                onValueChange = { onEdit(provider.copy(baseUrl = it)) },
                isError = provider.baseUrl.isNotBlank() && (
                    !provider.baseUrl.isValidBaseUrl() || !provider.baseUrl.endsWith("/v1beta")
                    ),
                supportingText = if (!provider.baseUrl.endsWith("/v1beta")) {
                    { Text("The base URL usually ends with `/v1beta`") }
                } else null,
                trailingIcon = resetBaseUrlButton(provider) {
                    onEdit(provider.copy(baseUrl = provider.defaultBaseUrlForReset()))
                },
            )
        }
    }

    CardGroup {
        switchItem(
            checked = provider.vertexAI,
            onCheckedChange = { onEdit(provider.copy(vertexAI = it)) },
            headlineContent = { Text(stringResource(R.string.setting_provider_page_vertex_ai)) },
        )
        if (provider.vertexAI) {
            switchItem(
                checked = provider.useServiceAccount,
                onCheckedChange = { onEdit(provider.copy(useServiceAccount = it)) },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_use_service_account)) },
            )
        }
        if (!provider.vertexAI || useServiceAccount) {
            switchItem(
                checked = provider.useInteractionsApi,
                onCheckedChange = { onEdit(provider.copy(useInteractionsApi = it)) },
                headlineContent = { Text("Interactions API (Beta)") },
                supportingContent = if (useServiceAccount) {
                    { Text("Vertex AI only supports the global, us and eu locations; other locations use generateContent") }
                } else null,
            )
        }
    }

    if (useServiceAccount) {
        CardGroup {
            item(
                onClick = { serviceAccountJsonLauncher.launch(arrayOf("application/json", "*/*")) },
                headlineContent = { Text(stringResource(R.string.setting_provider_page_import_service_account_json)) },
                trailingContent = { Icon(HugeIcons.FileImport, contentDescription = null) },
            )
            textFieldItem(
                label = R.string.setting_provider_page_service_account_email,
                value = provider.serviceAccountEmail,
                onValueChange = { onEdit(provider.copy(serviceAccountEmail = it)) },
            )
            textFieldItem(
                label = R.string.setting_provider_page_private_key,
                value = provider.privateKey,
                onValueChange = { onEdit(provider.copy(privateKey = it)) },
                secret = true,
                minLines = 3,
                maxLines = 6,
                monospace = true,
            )
            textFieldItem(
                label = R.string.setting_provider_page_location,
                value = provider.location,
                onValueChange = { onEdit(provider.copy(location = it)) },
            )
            textFieldItem(
                label = R.string.setting_provider_page_project_id,
                value = provider.projectId,
                onValueChange = { onEdit(provider.copy(projectId = it)) },
            )
        }
    }
}

@Composable
private fun ColumnScope.ProviderConfigureAICore(
    provider: ProviderSetting.AICore,
    onEdit: (provider: ProviderSetting.AICore) -> Unit,
) {
    provider.description()

    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(id = R.string.setting_provider_page_enable), modifier = Modifier.weight(1f))
        Checkbox(
            checked = provider.enabled,
            onCheckedChange = { onEdit(provider.copy(enabled = it)) },
        )
    }

    OutlinedTextField(
        value = provider.name,
        onValueChange = { onEdit(provider.copy(name = it)) },
        label = { Text(stringResource(id = R.string.setting_provider_page_name)) },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 3,
    )

    // Release-stage radio. PREVIEW pulls a higher-quality but more flappy build of Gemini
    // Nano; STABLE is the default. Spec details in
    // docs/superpowers/specs/2026-05-04-aicore-provider-design.md.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.setting_provider_aicore_release_stage), modifier = Modifier.weight(1f))
        SingleChoiceSegmentedButtonRow {
            val stages = me.rerere.ai.provider.AICoreReleaseStage.entries
            stages.forEachIndexed { index, stage ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = stages.size),
                    label = { Text(stage.name) },
                    selected = provider.releaseStage == stage,
                    onClick = { onEdit(provider.copy(releaseStage = stage)) },
                )
            }
        }
    }

    Text(
        text = stringResource(R.string.setting_provider_aicore_status_help),
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ColumnScope.ProviderConfigureLiteRT(
    provider: ProviderSetting.LiteRtLocal,
    onEdit: (ProviderSetting.LiteRtLocal) -> Unit,
) {
    val vm = koinViewModel<SettingLocalLlmViewModel>(
        key = "configure-${LocalRuntime.LiteRT.displayName}",
        parameters = { parametersOf(LocalRuntime.LiteRT) },
    )
    val downloadProgress by vm.downloadProgress.collectAsStateWithLifecycle()
    val errorMessage by vm.errorMessage.collectAsStateWithLifecycle()
    val accelerator by vm.accelerator.collectAsStateWithLifecycle()
    val forceCpu by vm.forceCpu.collectAsStateWithLifecycle()
    val maxNumTokensOverride by vm.maxNumTokensOverride.collectAsStateWithLifecycle()
    val crashRecoveryAccel by vm.crashRecoveryAccelerator.collectAsStateWithLifecycle()
    val installedModelFiles by vm.installedModelFiles.collectAsStateWithLifecycle()
    val visionUnavailableSet by vm.visionUnavailableSet.collectAsStateWithLifecycle()
    val perfTelemetry by vm.perfTelemetry.collectAsStateWithLifecycle()

    provider.description()

    // Friendly post-crash banner. Default tone is "we handled it", not "panic".
    crashRecoveryAccel?.let { accel ->
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { vm.dismissCrashRecovery() },
        ) {
            Text(
                text = stringResource(R.string.local_llm_crash_recovery_format, accel),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(12.dp),
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(id = R.string.setting_provider_page_enable), modifier = Modifier.weight(1f))
        Checkbox(
            checked = provider.enabled,
            onCheckedChange = { onEdit(provider.copy(enabled = it)) },
        )
    }

    OutlinedTextField(
        value = provider.name,
        onValueChange = { onEdit(provider.copy(name = it)) },
        label = { Text(stringResource(id = R.string.setting_provider_page_name)) },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 3,
    )

    // Installed model count — model management is on the Models tab (page 1).
    Text(
        text = stringResource(R.string.local_llm_installed_models_count, provider.models.size),
        style = MaterialTheme.typography.bodySmall,
    )

    // URL install field — paste an HF URL, hit Install.
    var manualUrl by remember { mutableStateOf("") }
    OutlinedTextField(
        value = manualUrl,
        onValueChange = { manualUrl = it },
        label = { Text(stringResource(R.string.local_llm_install_url_label)) },
        supportingText = { Text(stringResource(R.string.local_llm_install_url_hint)) },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(
            onClick = {
                vm.startManualDownload(manualUrl)
                manualUrl = ""
            },
            enabled = manualUrl.isNotBlank() && downloadProgress == null,
        ) {
            Text(stringResource(R.string.local_llm_install_url_action))
        }
        OutlinedButton(
            onClick = { vm.startDefaultDownload() },
            enabled = downloadProgress == null,
        ) {
            Text(stringResource(R.string.local_llm_download_default))
        }
    }

    // Manage installed files — rename or delete each downloaded .litertlm.
    if (provider.models.isNotEmpty()) {
        Text(
            stringResource(R.string.local_llm_manage_files_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp),
        )
        provider.models.forEach { model ->
            InstalledModelRow(
                model = model,
                visionUnavailable = model.modelId in visionUnavailableSet,
                // After a native crash inside liblitertlm we suppress the Re-try
                // vision button: re-trying immediately is what just crashed the app.
                // The user dismisses the crash banner (above) when they want to opt
                // back in to taking that risk; the button reappears.
                allowVisionRetry = crashRecoveryAccel == null,
                perfSample = perfTelemetry[model.modelId],
                onRename = { newName -> vm.renameModel(model.modelId, newName) },
                onDelete = { vm.deleteModel(model.modelId) },
                onRetryVision = { vm.retryVisionEncoder(model.modelId) },
            )
        }
    }

    // Recommended-models curated picker. Sourced from Google AI Edge Gallery's allowlist
    // (LiteRtCatalog.ENTRIES). Per-entry Install button calls the same startManualDownload
    // path the URL-paste field uses, so the install flow is identical.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(R.string.local_llm_catalog_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(R.string.local_llm_catalog_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LiteRtCatalog.ENTRIES.forEach { entry ->
            LiteRtCatalogEntryCard(
                entry = entry,
                installed = entry.modelFile in installedModelFiles,
                downloadInProgress = downloadProgress != null,
                onInstall = { vm.startManualDownload(entry.resolveUrl()) },
            )
        }
    }

    // Accelerator row with re-detect button.
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.local_llm_accelerator_label, accelerator ?: "auto"),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = { vm.reDetectAccelerator() }) {
            Text(stringResource(R.string.local_llm_re_detect))
        }
    }

    // GPU acceleration toggle. The default is now device-dependent (see
    // LocalRuntimePreferences.defaultForceCpu): ON for capable devices, OFF only for the
    // Google Tensor crash class where LiteRT-LM 0.11.0's GPU/NNAPI backend SIGSEGVs during
    // inference. The toggle still lets the user override either way; the crash sweep and
    // the runtime's GPU->CPU fallback backstop a wrong default.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.local_llm_try_gpu_label),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.local_llm_try_gpu_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = !forceCpu,
            onCheckedChange = { wantGpu -> vm.setForceCpu(!wantGpu) },
        )
    }

    // Max-context override. Lets users push capable models (Gemma 4 E2B = 32k) past
    // Gallery's curated defaults — the model's underlying KV cache size is still the
    // hard ceiling (Qwen `ekv4096` rejects values above 4096 regardless of this).
    var maxTokensInput by remember(maxNumTokensOverride) {
        mutableStateOf(maxNumTokensOverride?.toString() ?: "")
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.local_llm_max_tokens_label),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            stringResource(R.string.local_llm_max_tokens_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = maxTokensInput,
                onValueChange = { newValue ->
                    // Accept digits-only input; empty string = use curated default.
                    if (newValue.isEmpty() || newValue.all { it.isDigit() }) {
                        maxTokensInput = newValue
                        val parsed = newValue.toIntOrNull()?.takeIf { it in 1..131072 }
                        vm.setMaxNumTokensOverride(parsed)
                    }
                },
                placeholder = {
                    Text(stringResource(R.string.local_llm_max_tokens_placeholder))
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
            )
            OutlinedButton(
                onClick = {
                    maxTokensInput = ""
                    vm.setMaxNumTokensOverride(null)
                },
                enabled = maxNumTokensOverride != null,
            ) {
                Text(stringResource(R.string.local_llm_max_tokens_reset))
            }
        }
    }

    // Download progress indicator.
    downloadProgress?.let { progress ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (progress.totalBytes != null && progress.totalBytes > 0) {
                LinearProgressIndicator(
                    progress = { progress.percent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = stringResource(R.string.local_llm_download_progress, progress.percent),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }

    // Error text + optional "Delete model" action when a model file is the likely culprit.
    errorMessage?.let { msg ->
        Text(
            text = stringResource(R.string.local_llm_status_error_format, msg),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        // If there are installed models, offer to delete them so the user can clear a
        // broken file (e.g. wrong runtime version) without navigating away.
        if (provider.models.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                provider.models.forEach { model ->
                    OutlinedButton(onClick = { vm.deleteModel(model.modelId) }) {
                        Text(
                            text = stringResource(R.string.local_llm_delete_model) +
                                if (provider.models.size > 1) " ${model.modelId}" else "",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ProviderConfigureLlamaCpp(
    provider: ProviderSetting.LlamaCppLocal,
    onEdit: (ProviderSetting.LlamaCppLocal) -> Unit,
) {
    val vm = koinViewModel<SettingLocalLlmViewModel>(
        key = "configure-${LocalRuntime.LlamaCpp.displayName}",
        parameters = { parametersOf(LocalRuntime.LlamaCpp) },
    )
    val downloadProgress by vm.downloadProgress.collectAsStateWithLifecycle()
    val errorMessage by vm.errorMessage.collectAsStateWithLifecycle()
    val installedModelFiles by vm.installedModelFiles.collectAsStateWithLifecycle()
    val perfTelemetry by vm.perfTelemetry.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val fileName = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) cursor.getString(nameIndex) else null
            } else null
        } ?: uri.lastPathSegment ?: "model.gguf"
        val inputStream = context.contentResolver.openInputStream(uri) ?: return@rememberLauncherForActivityResult
        vm.installPickedFile(inputStream, fileName)
    }

    provider.description()

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(id = R.string.setting_provider_page_enable), modifier = Modifier.weight(1f))
        Checkbox(
            checked = provider.enabled,
            onCheckedChange = { onEdit(provider.copy(enabled = it)) },
        )
    }

    OutlinedTextField(
        value = provider.name,
        onValueChange = { onEdit(provider.copy(name = it)) },
        label = { Text(stringResource(id = R.string.setting_provider_page_name)) },
        modifier = Modifier.fillMaxWidth(),
        maxLines = 3,
    )

    // Installed model count — model management is on the Models tab (page 1).
    Text(
        text = stringResource(R.string.local_llm_installed_models_count, provider.models.size),
        style = MaterialTheme.typography.bodySmall,
    )

    // Install a GGUF the user already has on-device, via the storage file picker.
    OutlinedButton(
        onClick = { filePicker.launch(arrayOf("application/octet-stream")) },
        enabled = downloadProgress == null,
    ) {
        Text(stringResource(R.string.local_llm_llamacpp_import_action))
    }

    // Manage installed files — rename or delete each downloaded GGUF.
    if (provider.models.isNotEmpty()) {
        Text(
            stringResource(R.string.local_llm_manage_files_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp),
        )
        provider.models.forEach { model ->
            InstalledModelRow(
                model = model,
                // llama.cpp is CPU-only with no vision support in this build (vision and
                // mmproj are a spec non-goal) — there is no vision encoder that could
                // fail, so this row never shows the vision caption or retry button.
                visionUnavailable = false,
                allowVisionRetry = false,
                perfSample = perfTelemetry[model.modelId],
                onRename = { newName -> vm.renameModel(model.modelId, newName) },
                onDelete = { vm.deleteModel(model.modelId) },
                onRetryVision = {},
            )
        }
    }

    // Curated GGUF picker (LlamaCppCatalog.ENTRIES). Per-entry Install button calls the
    // same startManualDownload path the LiteRT catalog uses below, so the install flow
    // (and the progress/error reporting at the bottom of this tile) is identical.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(R.string.local_llm_llamacpp_catalog_title),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(R.string.local_llm_llamacpp_catalog_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LlamaCppCatalog.ENTRIES.forEach { entry ->
            LlamaCppCatalogEntryCard(
                entry = entry,
                installed = entry.file in installedModelFiles,
                downloadInProgress = downloadProgress != null,
                onInstall = { vm.startManualDownload(entry.resolveUrl()) },
            )
        }
    }

    // HuggingFace search: the public, unauthenticated model API filtered to GGUF repos. A
    // chosen file installs through the same startManualDownload path as the URL field and
    // the curated catalog above, so download/resume/magic-byte behaviour is identical.
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Text(
            stringResource(R.string.local_llm_hf_search_title),
            style = MaterialTheme.typography.titleSmall,
        )

        var hfQuery by remember { mutableStateOf("") }
        val hfSearchResults by vm.hfSearchResults.collectAsStateWithLifecycle()
        val hfSearchInProgress by vm.hfSearchInProgress.collectAsStateWithLifecycle()
        val hfSelectedRepoId by vm.hfSelectedRepoId.collectAsStateWithLifecycle()
        val hfSelectedRepoFiles by vm.hfSelectedRepoFiles.collectAsStateWithLifecycle()

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = hfQuery,
                onValueChange = { hfQuery = it },
                label = { Text(stringResource(R.string.local_llm_hf_search_placeholder)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = { vm.searchHuggingFace(hfQuery) },
                enabled = !hfSearchInProgress && hfQuery.isNotBlank(),
            ) {
                Text(stringResource(R.string.local_llm_hf_search_action))
            }
        }

        if (hfSearchInProgress) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        val selectedRepoId = hfSelectedRepoId
        if (selectedRepoId == null) {
            if (!hfSearchInProgress && hfQuery.isNotBlank() && hfSearchResults.isEmpty()) {
                Text(
                    stringResource(R.string.local_llm_hf_search_no_results),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            hfSearchResults.forEach { repo ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { vm.selectHuggingFaceRepo(repo.id) },
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(repo.id, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.local_llm_hf_downloads_format, repo.downloads),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            TextButton(onClick = { vm.clearHuggingFaceSelection() }) {
                Text(stringResource(R.string.local_llm_hf_back_to_results))
            }
            when (val filesResult = hfSelectedRepoFiles) {
                null -> Text(
                    stringResource(R.string.local_llm_hf_loading_files),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                is HuggingFaceModelSearch.FilesResult.RequiresAccess -> Text(
                    stringResource(R.string.local_llm_hf_requires_access),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )

                is HuggingFaceModelSearch.FilesResult.Error -> Text(
                    stringResource(R.string.local_llm_hf_files_error_format, filesResult.message),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )

                is HuggingFaceModelSearch.FilesResult.Files -> if (filesResult.entries.isEmpty()) {
                    Text(
                        stringResource(R.string.local_llm_hf_no_gguf_files),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    filesResult.entries.forEach { file ->
                        HuggingFaceFileRow(
                            fileName = file.fileName,
                            sizeBytes = file.sizeBytes,
                            installed = file.fileName in installedModelFiles,
                            downloadInProgress = downloadProgress != null,
                            onInstall = { vm.installFromHuggingFace(selectedRepoId, file.fileName) },
                        )
                    }
                }
            }
        }
    }

    // Download progress indicator.
    downloadProgress?.let { progress ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (progress.totalBytes != null && progress.totalBytes > 0) {
                LinearProgressIndicator(
                    progress = { progress.percent / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(
                text = stringResource(R.string.local_llm_download_progress, progress.percent),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }

    // Error text.
    errorMessage?.let { msg ->
        Text(
            text = stringResource(R.string.local_llm_status_error_format, msg),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun HuggingFaceFileRow(
    fileName: String,
    sizeBytes: Long,
    installed: Boolean,
    downloadInProgress: Boolean,
    onInstall: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(fileName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = String.format(
                        // Display-only size readout: use the app locale so ru shows "4,2" not "4.2".
                        java.util.Locale.getDefault(),
                        stringResource(R.string.local_llm_hf_file_size_gb_format),
                        sizeBytes / 1_000_000_000.0,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (installed) {
                Text(
                    text = stringResource(R.string.local_llm_catalog_installed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Button(
                    onClick = onInstall,
                    enabled = !downloadInProgress,
                ) {
                    Text(stringResource(R.string.local_llm_catalog_install))
                }
            }
        }
    }
}

@Composable
private fun LlamaCppCatalogEntryCard(
    entry: LlamaCppCatalogEntry,
    installed: Boolean,
    downloadInProgress: Boolean,
    onInstall: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Text(
                entry.displayName,
                style = MaterialTheme.typography.titleSmall,
            )

            Text(
                entry.repo,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (entry.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    entry.tags.forEach { tag ->
                        val labelRes = when (tag) {
                            "thinking" -> R.string.local_llm_catalog_tag_thinking
                            "tools" -> R.string.local_llm_catalog_tag_tools
                            else -> null
                        }
                        val label = labelRes?.let { stringResource(it) } ?: tag
                        SuggestionChip(
                            onClick = {},
                            enabled = false,
                            label = {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = SuggestionChipDefaults.suggestionChipColors(
                                disabledContainerColor = MaterialTheme.colorScheme.surface,
                                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }

            Text(
                text = String.format(
                    java.util.Locale.getDefault(),
                    stringResource(R.string.local_llm_catalog_size_format),
                    entry.sizeBytes / 1_000_000_000.0,
                    entry.minMemGb,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (installed) {
                    Text(
                        text = stringResource(R.string.local_llm_catalog_installed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Button(
                        onClick = onInstall,
                        enabled = !downloadInProgress,
                    ) {
                        Text(stringResource(R.string.local_llm_catalog_install))
                    }
                }
            }
        }
    }
}

@Composable
private fun LiteRtCatalogEntryCard(
    entry: LiteRtCatalogEntry,
    installed: Boolean,
    downloadInProgress: Boolean,
    onInstall: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    entry.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                if (entry.recommended) {
                    Text(
                        text = stringResource(R.string.local_llm_catalog_recommended),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }

            Text(
                entry.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (entry.tags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    entry.tags.forEach { tag ->
                        val labelRes = when (tag) {
                            "multimodal" -> R.string.local_llm_catalog_tag_multimodal
                            "thinking" -> R.string.local_llm_catalog_tag_thinking
                            "speculative-decoding" -> R.string.local_llm_catalog_tag_speculative
                            else -> null
                        }
                        val label = labelRes?.let { stringResource(it) } ?: tag
                        SuggestionChip(
                            onClick = {},
                            enabled = false,
                            label = {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = SuggestionChipDefaults.suggestionChipColors(
                                disabledContainerColor = MaterialTheme.colorScheme.surface,
                                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }
                }
            }

            Text(
                text = String.format(
                    java.util.Locale.getDefault(),
                    stringResource(R.string.local_llm_catalog_size_format),
                    entry.sizeBytes / 1_000_000_000.0,
                    entry.minDeviceMemoryGb,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (installed) {
                    Text(
                        text = stringResource(R.string.local_llm_catalog_installed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Button(
                        onClick = onInstall,
                        enabled = !downloadInProgress,
                    ) {
                        Text(stringResource(R.string.local_llm_catalog_install))
                    }
                }
            }
        }
    }
}

@Composable
private fun InstalledModelRow(
    model: Model,
    visionUnavailable: Boolean,
    allowVisionRetry: Boolean,
    perfSample: me.rerere.locallm.LocalRuntimePreferences.PerfSample?,
    onRename: (String) -> Unit,
    onDelete: () -> Unit,
    onRetryVision: () -> Unit,
) {
    var renaming by remember { mutableStateOf(false) }
    var renameText by remember(model.id) { mutableStateOf(model.displayName) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (renaming) {
        OutlinedTextField(
            value = renameText,
            onValueChange = { renameText = it },
            label = { Text(stringResource(R.string.local_llm_rename_label)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = { renaming = false }) {
                Text(stringResource(R.string.cancel))
            }
            Spacer(Modifier.weight(1f))
            Button(
                onClick = {
                    onRename(renameText)
                    renaming = false
                },
                enabled = renameText.isNotBlank() && renameText != model.displayName,
            ) {
                Text(stringResource(R.string.local_llm_rename_save))
            }
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(model.displayName, style = MaterialTheme.typography.bodyMedium)
                Text(
                    model.modelId,
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalContentColor.current.copy(alpha = 0.6f),
                )
                if (visionUnavailable) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.local_llm_vision_unavailable_caption),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        if (allowVisionRetry) {
                            TextButton(
                                onClick = onRetryVision,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            ) {
                                Text(
                                    stringResource(R.string.local_llm_vision_retry),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
                perfSample?.let { sample ->
                    Text(
                        text = stringResource(
                            R.string.local_llm_perf_telemetry_format,
                            sample.prefillTps,
                            sample.decodeTps,
                        ) + if (sample.specDecodingEngaged) " · " +
                            stringResource(R.string.local_llm_spec_decoding_engaged_short)
                        else "",
                        style = MaterialTheme.typography.labelSmall,
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                    )
                }
            }
            IconButton(onClick = { renaming = true }) {
                Icon(HugeIcons.Edit01, stringResource(R.string.local_llm_rename))
            }
            IconButton(onClick = { confirmDelete = true }) {
                Icon(HugeIcons.Delete01, stringResource(R.string.local_llm_delete))
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.local_llm_delete_confirm_title)) },
            text = { Text(stringResource(R.string.local_llm_delete_confirm_message, model.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) {
                    Text(stringResource(R.string.local_llm_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
