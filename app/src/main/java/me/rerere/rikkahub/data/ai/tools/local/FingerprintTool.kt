package me.rerere.rikkahub.data.ai.tools.local

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.biometric.BiometricManager
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.HeadlessConversations
import me.rerere.rikkahub.data.ai.tools.ToolInvocationContext
import java.util.UUID
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val TAG = "FingerprintTool"

@OptIn(ExperimentalUuidApi::class)
private fun isHeadless(invocationContext: ToolInvocationContext): Boolean {
    if (invocationContext.isHeadless) return true
    val convId = invocationContext.callerConversationId ?: return false
    return runCatching { HeadlessConversations.isHeadless(Uuid.parse(convId)) }.getOrDefault(false)
}

fun fingerprintTool(
    context: Context,
    buffer: BiometricResultBuffer,
    invocationContext: ToolInvocationContext = ToolInvocationContext.EMPTY,
): Tool = Tool(
    name = "verify_fingerprint",
    description = """
        Show the system biometric prompt to verify the user's identity using fingerprint,
        face, or other registered biometric. The user must explicitly authenticate.
    """.trimIndent().replace("\n", " "),
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("title", buildJsonObject {
                    put("type", "string")
                    put("description", "Title shown at the top of the biometric prompt")
                })
                put("subtitle", buildJsonObject {
                    put("type", "string")
                    put("description", "Optional subtitle below the title")
                })
                put("allow_device_credential", buildJsonObject {
                    put("type", "boolean")
                    put("description", "If true, allow falling back to device PIN/pattern/password if no biometric is enrolled or after biometric attempts fail")
                })
            },
            required = listOf("title")
        )
    },
    execute = {
        if (isHeadless(invocationContext)) {
            return@Tool listOf(
                UIMessagePart.Text(
                    buildJsonObject { put("error", "feature unavailable in headless mode") }.toString()
                )
            )
        }
        val params = it.jsonObject
        val title = params["title"]?.jsonPrimitive?.contentOrNull
            ?: error("title is required")
        val subtitle = params["subtitle"]?.jsonPrimitive?.contentOrNull
        val allowDeviceCredential = params["allow_device_credential"]?.jsonPrimitive?.booleanOrNull ?: false

        val authenticators = if (allowDeviceCredential) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        }

        when (BiometricManager.from(context).canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> { /* proceed */ }
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> return@Tool listOf(
                UIMessagePart.Text(buildJsonObject { put("error", "hardware_unavailable") }.toString())
            )
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> return@Tool listOf(
                UIMessagePart.Text(buildJsonObject { put("error", "no_biometrics_enrolled") }.toString())
            )
            else -> return@Tool listOf(
                UIMessagePart.Text(buildJsonObject { put("error", "hardware_unavailable") }.toString())
            )
        }

        val requestId = UUID.randomUUID().toString()
        val deferred = buffer.register(requestId)

        val intent = Intent(context, ToolHostActivity::class.java).apply {
            putExtra(ToolHostActivity.EXTRA_MODE, ToolHostActivity.MODE_BIOMETRIC)
            putExtra(ToolHostActivity.EXTRA_REQUEST_ID, requestId)
            putExtra(ToolHostActivity.EXTRA_BIO_TITLE, title)
            putExtra(ToolHostActivity.EXTRA_BIO_SUBTITLE, subtitle)
            putExtra(ToolHostActivity.EXTRA_BIO_ALLOW_CRED, allowDeviceCredential)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // A background turn (cron / Telegram) can be refused with
        // BackgroundActivityStartNotAllowedException; report it instead of letting it crash.
        val started = runCatching { context.startActivity(intent) }
        if (started.isFailure) {
            Log.w(TAG, "startActivity blocked for biometric prompt", started.exceptionOrNull())
            buffer.cancel(requestId)
            return@Tool listOf(
                UIMessagePart.Text(buildJsonObject {
                    put("error", "background_start_blocked")
                    put(
                        "detail",
                        "Android refused to open the biometric prompt from this background turn; open the app and try again."
                    )
                }.toString())
            )
        }

        // 工具被取消（生成中断 / turn 结束）时 finally 里也要清掉登记项，否则它会一直挂着
        val result = try {
            withTimeoutOrNull(300_000L) { deferred.await() }
        } finally {
            buffer.cancel(requestId)
        }
        if (result == null) {
            buffer.complete(requestId, BiometricResult.Error("timeout"))
            return@Tool listOf(UIMessagePart.Text(buildJsonObject { put("error", "timeout") }.toString()))
        }
        val payload = when (result) {
            is BiometricResult.Success -> buildJsonObject {
                put("success", true)
                put("method", result.method)
            }
            is BiometricResult.Error -> buildJsonObject {
                put("error", result.code)
            }
        }
        listOf(UIMessagePart.Text(payload.toString()))
    }
)
