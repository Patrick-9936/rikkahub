package me.rerere.rikkahub.data.event

import me.rerere.ai.ui.UIMessage
import kotlin.uuid.Uuid

sealed class AppEvent {
    data class Speak(val text: String) : AppEvent()
    data object OpenUsageAccessSettings : AppEvent()

    /**
     * 聊天生成过程中的流式更新。
     * 本 fork 的前台通知由 [me.rerere.rikkahub.service.ChatGenerationForegroundService]
     * 直接维护，不经过事件总线；[me.rerere.rikkahub.RouteActivity] 的 collector 对该事件是 no-op。
     */
    data class ChatGenerationUpdate(
        val conversationId: Uuid,
        val lastMessage: UIMessage,
        val senderName: String,
    ) : AppEvent()

    /**
     * 聊天生成结束（完成、失败或取消）。
     * [contentPreview] 为 null 时仅取消 Live Update 通知，不发送完成通知。
     * 消费方与 [ChatGenerationUpdate] 相同：前台服务通知，不经事件总线。
     */
    data class ChatGenerationEnded(
        val conversationId: Uuid,
        val senderName: String,
        val contentPreview: String?,
    ) : AppEvent()
}
