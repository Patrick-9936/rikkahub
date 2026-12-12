package me.rerere.rikkahub.data.ai.tools.local

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.ConcurrentHashMap

class CameraResultBuffer {
    private val pending = ConcurrentHashMap<String, CompletableDeferred<Uri?>>()

    fun register(requestId: String): CompletableDeferred<Uri?> {
        val deferred = CompletableDeferred<Uri?>()
        pending[requestId] = deferred
        return deferred
    }

    fun complete(requestId: String, result: Uri?) {
        pending.remove(requestId)?.complete(result)
    }

    /**
     * 请求被放弃时清掉登记项：工具协程被取消、或宿主页 [ToolHostActivity] 结束。
     * 不清理的话 deferred 会一直挂在 map 里，调用方只能等超时。
     * null 在工具侧已经表示“用户取消”。
     */
    fun cancel(requestId: String) {
        pending.remove(requestId)?.complete(null)
    }
}
