package com.achaclaude.services

import com.achaclaude.models.*
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Service(Service.Level.PROJECT)
class ClaudeApiService(private val project: Project) {

    private val logger = Logger.getInstance(ClaudeApiService::class.java)

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS) // No timeout for streaming
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val settings: AchaClaudeSettings
        get() = AchaClaudeSettings.getInstance()

    suspend fun sendMessage(
        messages: List<Message>,
        systemPrompt: String? = null,
        extendedThinking: Boolean = false,
        onStream: (StreamEvent) -> Unit
    ): Result<Message> = withContext(Dispatchers.IO) {
        // Get authentication token (OAuth or API key)
        val authToken = when (settings.authMethod) {
            com.achaclaude.services.AuthMethod.CLAUDE_AI -> {
                // Check if OAuth token is valid, refresh if needed
                if (!settings.isOAuthTokenValid() && settings.oauthRefreshToken.isNotBlank()) {
                    val authService = ClaudeAiAuthService.getInstance(project)
                    val refreshResult = authService.refreshAccessToken(settings.oauthRefreshToken)
                    refreshResult.fold(
                        onSuccess = { tokens ->
                            settings.oauthAccessToken = tokens.accessToken
                            settings.oauthRefreshToken = tokens.refreshToken
                            settings.oauthTokenExpiresAt = System.currentTimeMillis() + (tokens.expiresIn * 1000L)
                            tokens.accessToken
                        },
                        onFailure = { 
                            return@withContext Result.failure(Exception("OAuth token expired and refresh failed. Please login again."))
                        }
                    )
                } else if (settings.isOAuthTokenValid()) {
                    settings.oauthAccessToken
                } else {
                    return@withContext Result.failure(Exception("OAuth token expired. Please login again in Settings > Tools > AchaClaude."))
                }
            }
            com.achaclaude.services.AuthMethod.API_KEY -> {
                val apiKey = settings.apiKey
                if (apiKey.isBlank()) {
                    return@withContext Result.failure(Exception("API key not configured. Please set your API key in Settings > Tools > AchaClaude."))
                }
                apiKey
            }
        }

        val apiMessages = messages.map { msg ->
            ApiMessage(
                role = when (msg.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.SYSTEM -> "user" // System messages are handled separately
                },
                content = listOf(ApiContentBlock(type = "text", text = msg.content))
            )
        }

        val requestBody = buildJsonObject {
            put("model", settings.selectedModel)
            put("max_tokens", 8192)
            put("stream", true)

            if (extendedThinking) {
                putJsonObject("thinking") {
                    put("type", "enabled")
                    put("budget_tokens", settings.thinkingBudgetTokens)
                }
            }

            if (systemPrompt != null) {
                put("system", systemPrompt)
            }

            putJsonArray("messages") {
                apiMessages.forEach { msg ->
                    addJsonObject {
                        put("role", msg.role)
                        putJsonArray("content") {
                            msg.content.forEach { block ->
                                addJsonObject {
                                    put("type", block.type)
                                    block.text?.let { put("text", it) }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Use appropriate auth header based on auth method
        val authHeader = when (settings.authMethod) {
            com.achaclaude.services.AuthMethod.CLAUDE_AI -> "Authorization" to "Bearer $authToken"
            com.achaclaude.services.AuthMethod.API_KEY -> "x-api-key" to authToken
        }

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .header(authHeader.first, authHeader.second)
            .header("anthropic-version", "2023-06-01")
            .header("content-type", "application/json")
            .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            val response = executeRequest(request)

            if (!response.isSuccessful) {
                val errorBody = response.body?.string()
                logger.warn("API error: ${response.code} - $errorBody")
                return@withContext Result.failure(
                    ApiException(response.code, parseErrorMessage(errorBody))
                )
            }

            val source = response.body?.source()
                ?: return@withContext Result.failure(Exception("Empty response body"))

            val fullMessage = StringBuilder()
            val thinkingContent = StringBuilder()
            var thinkingTokens = 0

            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break

                if (line.startsWith("data: ")) {
                    val data = line.removePrefix("data: ").trim()
                    if (data == "[DONE]" || data.isEmpty()) continue

                    try {
                        val event = json.decodeFromString<StreamEvent>(data)

                        when (event.type) {
                            "content_block_delta" -> {
                                event.delta?.text?.let {
                                    fullMessage.append(it)
                                    onStream(event)
                                }
                                event.delta?.thinking?.let {
                                    thinkingContent.append(it)
                                    onStream(event)
                                }
                            }
                            "message_delta" -> {
                                // Handle usage info if available
                            }
                            "message_stop" -> break
                            "error" -> {
                                return@withContext Result.failure(
                                    Exception("Stream error: ${event.type}")
                                )
                            }
                        }
                    } catch (e: Exception) {
                        logger.debug("Failed to parse stream event: $data", e)
                    }
                }
            }

            response.close()

            Result.success(
                Message(
                    role = MessageRole.ASSISTANT,
                    content = fullMessage.toString(),
                    thinking = thinkingContent.toString().takeIf { it.isNotEmpty() },
                    thinkingTokens = thinkingTokens
                )
            )
        } catch (e: Exception) {
            logger.error("API request failed", e)
            Result.failure(e)
        }
    }

    private suspend fun executeRequest(request: Request): Response =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)

            continuation.invokeOnCancellation {
                call.cancel()
            }

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!continuation.isCancelled) {
                        continuation.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    continuation.resume(response)
                }
            })
        }

    private fun parseErrorMessage(errorBody: String?): String {
        if (errorBody == null) return "Unknown error"

        return try {
            val error = json.decodeFromString<ApiError>(errorBody)
            val message = error.error.message
            
            // Helpful translations for common errors
            when {
                message.contains("rate_limit", ignoreCase = true) -> 
                    "Rate limit reached. Please wait a moment before trying again."
                message.contains("context_length", ignoreCase = true) || message.contains("too many tokens", ignoreCase = true) ->
                    "Context limit reached. Try clearing the conversation or removing large files from context."
                message.contains("overloaded", ignoreCase = true) ->
                    "Claude is currently overloaded. Please try again in a few seconds."
                else -> message
            }
        } catch (e: Exception) {
            // Check raw body for common error codes if JSON parsing fails
            when {
                errorBody.contains("rate_limit", ignoreCase = true) -> "Rate limit reached."
                errorBody.contains("overloaded", ignoreCase = true) -> "Claude is currently overloaded."
                else -> errorBody.take(200)
            }
        }
    }

    fun validateApiKey(apiKey: String): Boolean {
        // Simple validation - just check if it looks like an API key
        return apiKey.startsWith("sk-") && apiKey.length > 20
    }

    companion object {
        fun getInstance(project: Project): ClaudeApiService {
            return project.getService(ClaudeApiService::class.java)
        }
    }
}

class ApiException(val code: Int, message: String) : Exception("API Error ($code): $message")
