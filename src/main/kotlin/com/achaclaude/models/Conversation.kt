package com.achaclaude.models

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    var title: String = "New Conversation",
    val messages: MutableList<Message> = mutableListOf(),
    val createdAt: Long = System.currentTimeMillis(),
    var updatedAt: Long = System.currentTimeMillis(),
    val systemPrompt: String? = null
) {
    fun addMessage(message: Message) {
        messages.add(message)
        updatedAt = System.currentTimeMillis()
    }

    fun getLastUserMessage(): Message? {
        return messages.lastOrNull { it.role == MessageRole.USER }
    }

    fun getLastAssistantMessage(): Message? {
        return messages.lastOrNull { it.role == MessageRole.ASSISTANT }
    }

    fun generateTitle(): String {
        val firstUserMessage = messages.firstOrNull { it.role == MessageRole.USER }
        return firstUserMessage?.content?.trim()?.let { content ->
            if (content.length > 50) {
                "${content.take(50)}..."
            } else {
                content
            }
        } ?: "New Conversation"
    }
}

@Serializable
data class ConversationSummary(
    val id: String,
    val title: String,
    val lastMessage: String?,
    val updatedAt: Long,
    val messageCount: Int
)

fun Conversation.toSummary(): ConversationSummary {
    return ConversationSummary(
        id = id,
        title = title,
        lastMessage = messages.lastOrNull()?.content?.take(100),
        updatedAt = updatedAt,
        messageCount = messages.size
    )
}
