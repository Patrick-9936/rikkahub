package me.rerere.rikkahub.data.ai

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.MemoryFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Сборка системного промпта: порядок секций (stable → volatile), addendum в volatile,
 * паритет промпта беседы с промптом ассистента и старение tool-картинок.
 *
 * `buildAgentStep` целиком требует Android `Context` (трансформеры), поэтому здесь проверяются
 * его чистые части — то, что и отличает форковый промпт от upstream-ового.
 */
class ChatRequestFactoryStepTest {

    private val promptBuilder = SystemPromptBuilder()

    private fun systemParts(
        assistant: Assistant = Assistant(name = "A", systemPrompt = "You are A."),
        conversationSystemPrompt: String? = null,
        memories: List<MemoryFile> = emptyList(),
        recentChatsPrompt: String = "",
        toolPrompts: List<String> = emptyList(),
        systemAddendum: String? = null,
    ): List<UIMessagePart.Text> {
        val message = buildSystemMessage(
            systemPromptBuilder = promptBuilder,
            assistant = assistant,
            conversationSystemPrompt = conversationSystemPrompt,
            memories = memories,
            recentChatsPrompt = recentChatsPrompt,
            toolPrompts = toolPrompts,
            systemAddendum = systemAddendum,
        )
        return message!!.parts.filterIsInstance<UIMessagePart.Text>()
    }

    @Test
    fun `stable and volatile sections are separate parts`() {
        val parts = systemParts(
            assistant = Assistant(
                name = "A",
                systemPrompt = "You are A.",
                enableMemory = true,
                useGlobalMemory = true,
            ),
            memories = listOf(memory("/profile.md", "name: James")),
            recentChatsPrompt = "**Recent Chats**",
            systemAddendum = "you are talking via Telegram",
        )

        assertEquals(2, parts.size)
        assertTrue(parts[0].text.startsWith("You are A."))
        assertTrue(parts[1].text.contains("**Recent Chats**"))
        // addendum — самая изменчивая часть, он в volatile и после памяти
        assertTrue(parts[1].text.indexOf("Memories") < parts[1].text.indexOf("you are talking via Telegram"))
    }

    @Test
    fun `memory is only injected when the assistant has it enabled`() {
        val withMemory = systemParts(
            assistant = Assistant(name = "A", systemPrompt = "You are A.", enableMemory = true, useGlobalMemory = true),
            memories = listOf(memory("/profile.md", "name: James")),
        ).joinToString("") { it.text }
        val withoutMemory = systemParts(
            assistant = Assistant(name = "A", systemPrompt = "You are A.", enableMemory = false),
            memories = listOf(memory("/profile.md", "name: James")),
        )

        assertTrue(withMemory.contains("name: James"))
        assertEquals(1, withoutMemory.size)
    }

    @Test
    fun `a conversation prompt overrides the assistant prompt only when allowed`() {
        val allowed = systemParts(
            assistant = Assistant(
                name = "A",
                systemPrompt = "You are A.",
                allowConversationSystemPrompt = true,
            ),
            conversationSystemPrompt = "You are B.",
        )
        val refused = systemParts(
            assistant = Assistant(
                name = "A",
                systemPrompt = "You are A.",
                allowConversationSystemPrompt = false,
            ),
            conversationSystemPrompt = "You are B.",
        )

        assertTrue(allowed.single().text.startsWith("You are B."))
        assertTrue(refused.single().text.startsWith("You are A."))
    }

    @Test
    fun `no sections means no system message at all`() {
        assertNull(
            buildSystemMessage(
                systemPromptBuilder = promptBuilder,
                assistant = Assistant(name = "A", systemPrompt = ""),
                conversationSystemPrompt = null,
                memories = emptyList(),
                recentChatsPrompt = "",
                toolPrompts = emptyList(),
                systemAddendum = null,
            )
        )
    }

    @Test
    fun `old tool images are elided but the newest two are kept`() {
        val messages = listOf(
            screenshot("call-1", "1"),
            screenshot("call-2", "2"),
            screenshot("call-3", "3"),
        ).ageOldToolImages()

        assertTrue(messages[0].toolImageIsElided())
        assertTrue(!messages[1].toolImageIsElided())
        assertTrue(!messages[2].toolImageIsElided())
    }

    @Test
    fun `user uploads are never elided`() {
        val userMessage = UIMessage(
            role = MessageRole.USER,
            parts = listOf(UIMessagePart.Image("file://photo.jpg")),
        )
        val aged = listOf(userMessage).ageOldToolImages()

        assertEquals(listOf(userMessage), aged)
    }

    @Test
    fun `tool image elision points at the original url`() {
        val aged = (1..3).map { screenshot("call-$it", "$it") }.ageOldToolImages()

        val elision = aged.first().getTools().single().output.single() as UIMessagePart.Text
        assertTrue(elision.text.contains("file://shot-1.jpg"))
        assertTrue(elision.text.contains("superseded"))
    }

    private fun screenshot(callId: String, index: String) = UIMessage(
        role = MessageRole.ASSISTANT,
        parts = listOf(
            UIMessagePart.Tool(
                toolCallId = callId,
                toolName = "take_screenshot",
                input = "{}",
                output = listOf(UIMessagePart.Image("file://shot-$index.jpg")),
            )
        ),
    )

    private fun UIMessage.toolImageIsElided(): Boolean =
        getTools().single().output.single() is UIMessagePart.Text

    private fun memory(path: String, content: String) = MemoryFile(
        path = path,
        content = content,
        updatedAt = 0L,
    )
}
