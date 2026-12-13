package me.rerere.rikkahub.ui.components.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Deferred
import me.rerere.hugeicons.HugeIcons
import me.rerere.hugeicons.stroke.Add01
import me.rerere.hugeicons.stroke.Remove01
import me.rerere.rikkahub.R
import me.rerere.rikkahub.ui.components.ui.GlassDialog
import me.rerere.rikkahub.ui.theme.scaledCornerShape

@Composable
fun CompressContextDialog(
    defaultTargetTokens: Int,
    onDismiss: () -> Unit,
    onConfirm: (additionalPrompt: String, targetTokens: Int, keepRecentMessages: Int) -> Deferred<Result<Unit>>
) {
    var additionalPrompt by remember { mutableStateOf("") }
    var targetTokensK by remember(defaultTargetTokens) { mutableStateOf("") }
    // 保留的消息不参与压缩、原样留在摘要之后；填 0 压缩全部，最能命中提示词缓存
    var keepRecentText by remember { mutableStateOf("32") }
    val keepRecentMessages = keepRecentText.toIntOrNull() ?: 0
    var currentDeferred by remember { mutableStateOf<Deferred<Result<Unit>>?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val isLoading = currentDeferred?.isActive == true

    // Monitor compression completion. Only dismiss on success -- a failed compression used to
    // complete this coroutine "normally" (Result.failure, not a thrown exception), so the
    // dialog dismissed on failure just like on success. Keep it open and show the message
    // inline instead.
    LaunchedEffect(currentDeferred) {
        val deferred = currentDeferred ?: return@LaunchedEffect
        runCatching { deferred.await() }.getOrNull()?.fold(
            onSuccess = { onDismiss() },
            onFailure = { errorMessage = it.message ?: "Unknown error" },
        )
        currentDeferred = null
    }

    GlassDialog(
        onDismissRequest = {
            if (!isLoading) {
                onDismiss()
            }
        },
        title = {
            Text(stringResource(R.string.chat_page_compress_context_title))
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (isLoading) {
                    // Loading state
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ContainedLoadingIndicator(
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(stringResource(R.string.chat_page_compressing))
                    }
                } else {
                    Text(stringResource(R.string.chat_page_compress_context_desc))

                    // Token size selector
                    Text(
                        text = stringResource(R.string.chat_page_compress_target_tokens),
                        style = MaterialTheme.typography.labelMedium
                    )
                    OutlinedTextField(
                        value = targetTokensK,
                        onValueChange = { value ->
                            targetTokensK = value.filter(Char::isDigit).take(7)
                        },
                        singleLine = true,
                        suffix = { Text("k") },
                        placeholder = { Text("${(defaultTargetTokens + 999) / 1_000}") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused) {
                                    targetTokensK = targetTokensK.toIntOrNull()
                                        ?.coerceIn(1, Int.MAX_VALUE / 1_000)
                                        ?.toString()
                                        .orEmpty()
                                }
                            },
                    )

                    // Keep recent messages input
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.chat_page_compress_keep_recent),
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalIconButton(
                                onClick = { keepRecentText = (keepRecentMessages - 1).toString() },
                                enabled = keepRecentMessages > 0,
                            ) {
                                Icon(HugeIcons.Remove01, contentDescription = "Decrease")
                            }
                            BasicTextField(
                                value = keepRecentText,
                                onValueChange = { input ->
                                    val digits = input.filter { it.isDigit() }.take(4)
                                    keepRecentText = digits.trimStart('0').ifEmpty { digits.take(1) }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = MaterialTheme.typography.titleMediumEmphasized.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier
                                    .padding(horizontal = 4.dp)
                                    .width(56.dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        shape = scaledCornerShape(12.dp),
                                    )
                                    .padding(vertical = 8.dp),
                            )
                            FilledTonalIconButton(onClick = { keepRecentText = (keepRecentMessages + 1).toString() }) {
                                Icon(HugeIcons.Add01, contentDescription = "Increase")
                            }
                        }
                        Text(
                            text = stringResource(R.string.chat_page_compress_keep_recent_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Additional context input
                    OutlinedTextField(
                        value = additionalPrompt,
                        onValueChange = { additionalPrompt = it },
                        label = {
                            Text(stringResource(R.string.chat_page_compress_additional_prompt))
                        },
                        placeholder = {
                            Text(stringResource(R.string.chat_page_compress_additional_prompt_hint))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 4,
                    )

                    // Warning text
                    Text(
                        text = stringResource(R.string.chat_page_compress_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )

                    // Failure from the previous attempt, if any
                    errorMessage?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isLoading) {
                TextButton(onClick = {
                    currentDeferred?.cancel()
                    currentDeferred = null
                }) {
                    Text(stringResource(R.string.cancel))
                }
            } else {
                TextButton(onClick = {
                    errorMessage = null
                    val targetTokens = targetTokensK.toIntOrNull()
                        ?.coerceIn(1, Int.MAX_VALUE / 1_000)
                        ?.toLong()
                        ?.times(1_000L)
                        ?.coerceAtMost(Int.MAX_VALUE.toLong())
                        ?.toInt()
                        ?: defaultTargetTokens
                    currentDeferred = onConfirm(additionalPrompt, targetTokens, keepRecentMessages)
                }) {
                    Text(stringResource(R.string.confirm))
                }
            }
        },
        dismissButton = {
            if (!isLoading) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    )
}
