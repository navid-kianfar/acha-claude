package com.achaclaude.models

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class Message(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val content: String,
    val thinking: String? = null,
    val thinkingTokens: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val fileReferences: List<FileReference> = emptyList(),
    val codeBlocks: List<CodeBlock> = emptyList(),
    val steps: List<Step> = emptyList()
)

@Serializable
data class Step(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val details: String? = null,
    val status: StepStatus = StepStatus.IN_PROGRESS,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM
}

@Serializable
data class CodeBlock(
    val language: String?,
    val code: String,
    val fileName: String? = null
)

@Serializable
data class MessageContent(
    val type: String,
    val text: String? = null,
    val thinking: String? = null
)
