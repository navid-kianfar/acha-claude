package com.achaclaude.models

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ApiRequest(
    val model: String,
    @SerialName("max_tokens")
    val maxTokens: Int,
    val stream: Boolean = true,
    val messages: List<ApiMessage>,
    val system: String? = null,
    val thinking: ThinkingConfig? = null
)

@Serializable
data class ApiMessage(
    val role: String,
    val content: List<ApiContentBlock>
)

@Serializable
data class ApiContentBlock(
    val type: String,
    val text: String? = null,
    val source: ImageSource? = null
)

@Serializable
data class ImageSource(
    val type: String = "base64",
    @SerialName("media_type")
    val mediaType: String,
    val data: String
)

@Serializable
data class ThinkingConfig(
    val type: String = "enabled",
    @SerialName("budget_tokens")
    val budgetTokens: Int = 10000
)

@Serializable
data class StreamEvent(
    val type: String,
    val index: Int? = null,
    val delta: StreamDelta? = null,
    @SerialName("content_block")
    val contentBlock: ContentBlock? = null,
    val message: ApiResponse? = null
)

@Serializable
data class StreamDelta(
    val type: String? = null,
    val text: String? = null,
    val thinking: String? = null,
    @SerialName("stop_reason")
    val stopReason: String? = null
)

@Serializable
data class ContentBlock(
    val type: String,
    val text: String? = null
)

@Serializable
data class ApiResponse(
    val id: String,
    val type: String,
    val role: String,
    val content: List<ContentBlock>,
    val model: String,
    @SerialName("stop_reason")
    val stopReason: String? = null,
    val usage: Usage? = null
)

@Serializable
data class Usage(
    @SerialName("input_tokens")
    val inputTokens: Int,
    @SerialName("output_tokens")
    val outputTokens: Int
)

@Serializable
data class ApiError(
    val type: String,
    val error: ErrorDetails
)

@Serializable
data class ErrorDetails(
    val type: String,
    val message: String
)
