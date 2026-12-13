package me.rerere.rikkahub.data.keyboard

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import dev.patrickgold.florisboard.api.EditorInfoBundle
import dev.patrickgold.florisboard.api.IKeyboardApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Binds RikkaHub to the co-signed agent-keyboard ([KEYBOARD_PACKAGE]) AIDL service and
 * drives the active text field through it.
 *
 * Lifecycle the client manages for the caller:
 *  - **Bind**: lazily binds [BIND_ACTION] on first use, blocking up to [BIND_TIMEOUT_MS].
 *  - **Handshake**: calls [IKeyboardApi.connect] once per bind, caches the returned session
 *    token, and reuses it on every later call.
 *  - **Recovery**: if the binding drops (OEM kill, keyboard process death) the cached binder
 *    and token are cleared; the next call re-binds + re-handshakes. A boolean call returning
 *    `false`, or a text read returning `null`, is retried exactly once against a fresh
 *    handshake, because a stale token after an unbind/rebind race looks identical to an
 *    operational failure at the AIDL boundary. A `null` that survives the retry is reported
 *    as an empty read (`Ok(null)`), never as a marker string.
 *
 * Every public method is time-bounded ([CALL_TIMEOUT_MS]) so a hung binder transaction can
 * never stall a tool call (and, through it, the Telegram bot's generation wait).
 */
class KeyboardApiClient(private val context: Context) {

    /** Why a call could not be completed — surfaced to the tool layer as a recovery hint. */
    enum class Failure {
        /** agent-keyboard is not installed on the device. */
        NOT_INSTALLED,

        /** bindService returned false or never connected — usually missing co-signing. */
        BIND_REFUSED,

        /** Bound, handshake done, but the operation itself failed (no focused field,
         *  password field, rate-limited, or the IME is not the active keyboard). */
        OPERATION_FAILED,
    }

    /** A successful value [T], or a [Failure] describing why the call could not complete. */
    sealed interface Result<out T> {
        data class Ok<T>(val value: T) : Result<T>
        data class Err(val failure: Failure) : Result<Nothing>
    }

    // 绑定状态只在 [stateLock] 同步块里改：ServiceConnection 的回调跑在主线程，那里不能去等
    // 挂起锁（[handshakeLock] 会被最长 5 秒的 AIDL connect() 持有），否则就是一次 ANR。
    private val stateLock = Any()
    private val handshakeLock = Mutex()

    @Volatile
    private var binder: IKeyboardApi? = null

    @Volatile
    private var token: String? = null

    @Volatile
    private var connection: ServiceConnection? = null

    @Volatile
    private var bindWaiter: CompletableDeferred<IKeyboardApi?>? = null

    /** True if agent-keyboard is installed (does not prove it is the active IME). */
    fun isKeyboardInstalled(): Boolean = runCatching {
        context.packageManager.getPackageInfo(KEYBOARD_PACKAGE, 0)
        true
    }.getOrDefault(false)

    // -- public AIDL wrappers -----------------------------------------------------------

    suspend fun typeText(text: String): Result<Unit> =
        boolCall { api, t -> api.typeText(t, text) }

    suspend fun pressKey(keyCode: Int): Result<Unit> =
        boolCall { api, t -> api.pressKey(t, keyCode) }

    suspend fun deleteChars(count: Int): Result<Unit> =
        boolCall { api, t -> api.deleteChars(t, count) }

    suspend fun clearField(): Result<Unit> =
        boolCall { api, t -> api.clearField(t) }

    suspend fun setCursorPosition(pos: Int): Result<Unit> =
        boolCall { api, t -> api.setCursorPosition(t, pos) }

    suspend fun selectRange(start: Int, end: Int): Result<Unit> =
        boolCall { api, t -> api.selectRange(t, start, end) }

    suspend fun getCurrentText(): Result<String?> =
        stringCall { api, t -> api.getCurrentText(t) }

    suspend fun getSelectedText(): Result<String?> =
        stringCall { api, t -> api.getSelectedText(t) }

    suspend fun getEditorInfo(): Result<EditorInfoBundle?> =
        nullableCall { api, t -> api.getEditorInfo(t) }

    // -- call machinery -----------------------------------------------------------------

    /**
     * Boolean-returning AIDL calls: `false` is the failure sentinel. Retries once against a
     * fresh handshake before reporting [Failure.OPERATION_FAILED].
     */
    private suspend fun boolCall(block: (IKeyboardApi, String) -> Boolean): Result<Unit> {
        val first = invoke { api, t -> if (block(api, t)) true else null }
        if (first is Result.Ok) return Result.Ok(Unit)
        if (first is Result.Err && first.failure != Failure.OPERATION_FAILED) return first
        // Stale token looks like an operational fail at the boundary — retry once fresh.
        val retry = invoke(forceHandshake = true) { api, t -> if (block(api, t)) true else null }
        return if (retry is Result.Ok) Result.Ok(Unit) else Result.Err(Failure.OPERATION_FAILED)
    }

    /**
     * String-returning AIDL calls. A `null` from the API is a legitimate "no readable text"
     * answer (no focused field, password field, IME not active); it is passed through as
     * `Ok(null)` rather than encoded as a marker string, so a field whose text equals any
     * marker reads back unchanged. An empty read is retried once against a fresh handshake
     * because a stale token looks identical at the boundary.
     */
    private suspend fun stringCall(block: (IKeyboardApi, String) -> String?): Result<String?> {
        val first = invokeNullable { api, t -> block(api, t) }
        if (first is Result.Ok) {
            if (first.value != null) return Result.Ok(first.value)
        } else if (first is Result.Err && first.failure != Failure.OPERATION_FAILED) {
            return first
        }
        val retry = invokeNullable(forceHandshake = true) { api, t -> block(api, t) }
        return if (retry is Result.Ok) Result.Ok(retry.value) else Result.Err(Failure.OPERATION_FAILED)
    }

    private suspend fun nullableCall(
        block: (IKeyboardApi, String) -> EditorInfoBundle?,
    ): Result<EditorInfoBundle?> {
        val first = invoke { api, t -> block(api, t) }
        if (first is Result.Ok) return Result.Ok(first.value)
        if (first is Result.Err && first.failure != Failure.OPERATION_FAILED) return first
        val retry = invoke(forceHandshake = true) { api, t -> block(api, t) }
        return if (retry is Result.Ok) retry else Result.Err(Failure.OPERATION_FAILED)
    }

    /**
     * Ensures a live binding + valid token, then runs [block]. A `null` return from [block]
     * is the AIDL failure sentinel and maps to [Failure.OPERATION_FAILED].
     */
    private suspend fun <T : Any> invoke(
        forceHandshake: Boolean = false,
        block: (IKeyboardApi, String) -> T?,
    ): Result<T> = when (val raw = invokeNullable(forceHandshake, block)) {
        is Result.Ok -> raw.value?.let { Result.Ok(it) } ?: Result.Err(Failure.OPERATION_FAILED)
        is Result.Err -> Result.Err(raw.failure)
    }

    /**
     * [invoke] without the "null is failure" rule: here a `null` from [block] is a real
     * "no value" answer (used by the text reads, where an empty field is legitimate).
     */
    private suspend fun <T : Any> invokeNullable(
        forceHandshake: Boolean = false,
        block: (IKeyboardApi, String) -> T?,
    ): Result<T?> {
        if (!isKeyboardInstalled()) return Result.Err(Failure.NOT_INSTALLED)
        val api = ensureBound() ?: return Result.Err(Failure.BIND_REFUSED)
        val sessionToken = ensureToken(api, forceHandshake)
            ?: return Result.Err(Failure.BIND_REFUSED)
        // The box keeps a legitimately-null block result distinguishable from a call timeout
        // or a thrown transaction (both of which must still surface as failures).
        val boxed = withTimeoutOrNull(CALL_TIMEOUT_MS) {
            runCatching { AidlValue(block(api, sessionToken)) }.getOrElse { t ->
                Log.w(TAG, "AIDL call threw — dropping binding", t)
                resetBinding()
                null
            }
        }
        return boxed?.let { Result.Ok(it.value) } ?: Result.Err(Failure.OPERATION_FAILED)
    }

    /** Wraps a possibly-null AIDL result so `null` is not confused with a timeout. */
    private class AidlValue<T>(val value: T)

    private suspend fun ensureToken(api: IKeyboardApi, force: Boolean): String? = handshakeLock.withLock {
        if (!force) token?.let { return it }
        val fresh = withTimeoutOrNull(CALL_TIMEOUT_MS) {
            runCatching { api.connect() }.getOrNull()
        }
        // 握手期间绑定可能已经被回调换掉了，别把 token 记到另一条连接上
        synchronized(stateLock) { if (binder === api) token = fresh }
        fresh
    }

    private suspend fun ensureBound(): IKeyboardApi? {
        binder?.let { return it }
        // 只在同步块里挑一个 waiter，挂起（bindService + await）放在块外
        val (deferred, needBind) = synchronized(stateLock) {
            binder?.let { return it }
            val existing = bindWaiter
            if (existing == null) {
                CompletableDeferred<IKeyboardApi?>().also { bindWaiter = it } to true
            } else {
                existing to false
            }
        }
        if (needBind) startBind(deferred)
        return withTimeoutOrNull(BIND_TIMEOUT_MS) { deferred.await() }
    }

    private suspend fun startBind(deferred: CompletableDeferred<IKeyboardApi?>) {
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                val api = service?.let { IKeyboardApi.Stub.asInterface(it) }
                synchronized(stateLock) {
                    binder = api
                    token = null
                    bindWaiter = null
                }
                deferred.complete(api)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                Log.w(TAG, "agent-keyboard service disconnected")
                resetBinding()
            }

            override fun onBindingDied(name: ComponentName?) {
                Log.w(TAG, "agent-keyboard binding died")
                resetBinding()
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }
        val intent = Intent(BIND_ACTION).setPackage(KEYBOARD_PACKAGE)
        val ok = runCatching {
            context.bindService(intent, conn, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
        if (ok) {
            synchronized(stateLock) { connection = conn }
        } else {
            Log.w(TAG, "bindService refused for agent-keyboard (co-signing / permission?)")
            runCatching { context.unbindService(conn) }
            synchronized(stateLock) { bindWaiter = null }
            deferred.complete(null)
        }
    }

    /** 任意线程可调用，不挂起：只在同步块里改字段，解绑放在块外。 */
    private fun resetBinding() {
        val old = synchronized(stateLock) {
            binder = null
            token = null
            bindWaiter = null
            connection.also { connection = null }
        }
        old?.let { runCatching { context.unbindService(it) } }
    }

    companion object {
        private const val TAG = "KeyboardApiClient"
        const val KEYBOARD_PACKAGE = "dev.patrickgold.florisboard"
        const val BIND_ACTION = "dev.patrickgold.florisboard.api.action.BIND"
        private const val BIND_TIMEOUT_MS = 5_000L
        private const val CALL_TIMEOUT_MS = 5_000L

        /** True if agent-keyboard is enabled in the system IME list (not necessarily selected). */
        fun isEnabledAsIme(context: Context): Boolean = runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.enabledInputMethodList.any { it.packageName == KEYBOARD_PACKAGE }
        }.getOrDefault(false)
    }
}
