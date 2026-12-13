package me.rerere.rikkahub.data.ai

import java.time.Instant
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.ConversationCompaction
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

/**
 * R3: компакция, созданная в середине хода.
 *
 * `GenerationLoop.prepareStep` подменяет `requestPrefix` на `compacted.messages` уже после
 * того, как ассистентская мессага появилась в беседе и получила результаты тулов. Каждый
 * следующий чанк уходит в `ChatService` как `requestPrefix + message`, а тот мержит его через
 * `ContextCompactionView.mergeGeneratedMessages`, где «новое» сообщение определяется по
 * позиции `index >= inputSize`, а уже известное — по id.
 *
 * Тесты фиксируют, что при таком сдвиге (view построен по снимку беседы, а сообщение
 * продолжает дописываться) ассистентская мессага попадает в свой узел, а не создаёт дубль,
 * не уезжает в чужой узел и не роняет в беседу синтетическую сводку.
 */
class ContextCompactionMidTurnTest {

    @Test
    fun `a compaction created mid-turn updates the streaming assistant message in place`() {
        val request = node(UIMessage.user("task"))
        val toolCall = assistantNode("call-1", "tool result")
        val conversation = conversationOf(request, toolCall)
        val compaction = compaction(
            conversation = conversation,
            sourceEnd = request.id,
            tailStart = toolCall.id,
        )

        val view = ContextCompactionView.build(conversation, compaction)
        assertEquals(listOf("summary"), view.messages.first().texts())
        assertEquals("tool result", view.messages[1].toolOutput("call-1"))

        // GenerationLoop.prepareStep: префикс — сжатая история без текущей мессаги, чанк — префикс + она.
        val streaming = toolCall.currentMessage.copy(
            parts = toolCall.currentMessage.parts + UIMessagePart.Text("answer"),
        )
        val prefix = view.messages.filterNot { it.id == streaming.id }
        assertEquals(1, prefix.size) // только сводка

        val merged = ContextCompactionView.mergeGeneratedMessages(
            conversation = conversation,
            view = view,
            generatedMessages = prefix + streaming,
        )

        // Узел тот же, дубля нет: сообщение обновилось на месте, а не добавилось вариантом.
        assertEquals(2, merged.messageNodes.size)
        assertEquals(toolCall.id, merged.messageNodes[1].id)
        assertEquals(1, merged.messageNodes[1].messages.size)
        assertEquals(0, merged.messageNodes[1].selectIndex)
        val stored = merged.messageNodes[1].currentMessage
        assertEquals(streaming.id, stored.id)
        assertEquals("tool result", stored.toolOutput("call-1"))
        assertEquals(listOf("answer"), stored.texts())
        // Сжатый префикс и синтетическая сводка не тронуты.
        assertSame(request, merged.messageNodes[0])
        assertTrue(merged.messageNodes.none { node -> node.messages.any { it.id == view.messages.first().id } })
    }

    @Test
    fun `a streaming message folded into the summary is still updated by id`() {
        val request = node(UIMessage.user("task"))
        val toolCall = assistantNode("call-1", "tool result")
        val conversation = conversationOf(request, toolCall)
        // compactEntireContext: весь хвост уехал в сводку, текущая мессага в view не попала.
        val compaction = compaction(
            conversation = conversation,
            sourceEnd = toolCall.id,
            tailStart = null,
        )

        val view = ContextCompactionView.build(conversation, compaction)
        assertEquals(listOf("summary"), view.messages.map { it.texts().joinToString("") })

        val streaming = toolCall.currentMessage.copy(
            parts = toolCall.currentMessage.parts + UIMessagePart.Text("answer"),
        )
        // Новое сообщение стоит ровно на позиции inputSize — без поиска по id оно ушло бы
        // в позиционный append и стало бы вторым узлом с той же мессагой.
        val merged = ContextCompactionView.mergeGeneratedMessages(
            conversation = conversation,
            view = view,
            generatedMessages = view.messages + streaming,
        )

        assertEquals(2, merged.messageNodes.size)
        assertEquals(toolCall.id, merged.messageNodes[1].id)
        assertEquals(streaming.id, merged.messageNodes[1].currentMessage.id)
        assertEquals(listOf("answer"), merged.messageNodes[1].currentMessage.texts())
        assertEquals("tool result", merged.messageNodes[1].currentMessage.toolOutput("call-1"))
        assertSame(request, merged.messageNodes[0])
    }

    @Test
    fun `a reply produced after the compaction becomes a new node after the raw tail`() {
        val one = node(UIMessage.user("one"))
        val two = node(UIMessage.user("two"))
        val three = node(UIMessage.user("three"))
        val conversation = conversationOf(one, two, three)
        val compaction = compaction(
            conversation = conversation,
            sourceEnd = one.id,
            tailStart = two.id,
        )

        val view = ContextCompactionView.build(conversation, compaction)
        assertEquals(listOf("summary", "two", "three"), view.messages.map { it.texts().joinToString("") })

        val reply = UIMessage.assistant("fresh answer")
        val merged = ContextCompactionView.mergeGeneratedMessages(
            conversation = conversation,
            view = view,
            generatedMessages = view.messages + reply,
        )

        // «Чат получил ещё один чанк»: ответ встаёт отдельным узлом после сырого хвоста.
        assertEquals(4, merged.messageNodes.size)
        assertSame(one, merged.messageNodes[0])
        assertSame(two, merged.messageNodes[1])
        assertSame(three, merged.messageNodes[2])
        assertEquals(reply.id, merged.messageNodes[3].currentMessage.id)
        assertEquals(listOf("fresh answer"), merged.messageNodes[3].currentMessage.texts())
        assertTrue(merged.messageNodes.none { node -> node.messages.any { it.id == view.messages.first().id } })
    }

    private fun node(message: UIMessage) = MessageNode(messages = listOf(message))

    private fun assistantNode(callId: String, output: String) = node(
        UIMessage(
            role = MessageRole.ASSISTANT,
            parts = listOf(
                UIMessagePart.Tool(
                    toolCallId = callId,
                    toolName = "search",
                    input = "{}",
                    output = listOf(UIMessagePart.Text(output)),
                )
            ),
        )
    )

    private fun conversationOf(vararg nodes: MessageNode) = Conversation(
        assistantId = Uuid.random(),
        messageNodes = nodes.toList(),
    )

    private fun compaction(
        conversation: Conversation,
        sourceEnd: Uuid,
        tailStart: Uuid?,
    ) = ConversationCompaction(
        conversationId = conversation.id,
        summary = "summary",
        tailStartNodeId = tailStart,
        sourceEndNodeId = sourceEnd,
        summaryModelId = Uuid.random(),
        isAuto = true,
        sourceTokenEstimate = 100,
        createdAt = Instant.now(),
    )

    private fun UIMessage.texts() = parts.filterIsInstance<UIMessagePart.Text>().map { it.text }

    private fun UIMessage.toolOutput(callId: String) = getTools()
        .single { it.toolCallId == callId }
        .output
        .filterIsInstance<UIMessagePart.Text>()
        .joinToString("") { it.text }
}
