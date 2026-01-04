package com.achaclaude.services

import com.achaclaude.models.*
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Service for interacting with Claude CLI
 * Supports users who have Claude CLI installed but no API key
 */
@Service(Service.Level.PROJECT)
class ClaudeCliService(private val project: Project) {

    private val logger = Logger.getInstance(ClaudeCliService::class.java)
    private val json = Json { ignoreUnknownKeys = true }

    private var currentProcess: Process? = null
    private var cachedCliPath: String? = null
    private var cacheCheckedAt: Long = 0
    private val cacheValidityMs = 60_000L // Cache for 1 minute

    // Common CLI installation paths to check
    private val commonPaths = listOf(
        "/usr/local/bin/claude",
        "/usr/bin/claude",
        "/opt/homebrew/bin/claude",
        "${System.getProperty("user.home")}/.local/bin/claude",
        "${System.getProperty("user.home")}/.npm-global/bin/claude",
        "${System.getProperty("user.home")}/bin/claude",
        "${System.getProperty("user.home")}/.claude/bin/claude",
        // npm global installs
        "/usr/local/lib/node_modules/@anthropic-ai/claude-code/bin/claude",
        "${System.getProperty("user.home")}/.npm-global/lib/node_modules/@anthropic-ai/claude-code/bin/claude",
        // Windows paths
        "${System.getenv("LOCALAPPDATA") ?: ""}\\Programs\\claude\\claude.exe",
        "${System.getenv("APPDATA") ?: ""}\\npm\\claude.cmd"
    )

    /**
     * Check if Claude CLI is available
     */
    fun isCliAvailable(): Boolean {
        return getCliPath() != null
    }

    /**
     * Get Claude CLI path - checks common paths first, then falls back to which/where
     */
    fun getCliPath(): String? {
        // Check cache
        val now = System.currentTimeMillis()
        if (cachedCliPath != null && (now - cacheCheckedAt) < cacheValidityMs) {
            return cachedCliPath
        }

        // First, check common installation paths directly (faster)
        for (path in commonPaths) {
            val file = File(path)
            if (file.exists() && file.canExecute()) {
                logger.info("Found Claude CLI at: $path")
                cachedCliPath = path
                cacheCheckedAt = now
                return path
            }
        }

        // Fall back to which/where commands
        val pathFromCommand = findCliViaCommand()
        if (pathFromCommand != null) {
            cachedCliPath = pathFromCommand
            cacheCheckedAt = now
            return pathFromCommand
        }

        // Try running 'claude --version' with shell to pick up PATH from profile
        val pathFromShell = findCliViaShell()
        if (pathFromShell != null) {
            cachedCliPath = pathFromShell
            cacheCheckedAt = now
            return pathFromShell
        }

        cacheCheckedAt = now
        return null
    }

    private fun findCliViaCommand(): String? {
        return try {
            val isWindows = System.getProperty("os.name").lowercase().contains("windows")
            val command = if (isWindows) arrayOf("where", "claude") else arrayOf("which", "claude")

            val process = ProcessBuilder(*command)
                .redirectErrorStream(true)
                .start()

            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val path = reader.readLine()
            val completed = process.waitFor(3, TimeUnit.SECONDS)

            if (completed && process.exitValue() == 0 && !path.isNullOrBlank()) {
                path.trim()
            } else {
                process.destroyForcibly()
                null
            }
        } catch (e: Exception) {
            logger.debug("Failed to find CLI via command", e)
            null
        }
    }

    private fun findCliViaShell(): String? {
        return try {
            val isWindows = System.getProperty("os.name").lowercase().contains("windows")
            if (isWindows) return null

            // Use login shell to pick up PATH from .zshrc, .bashrc etc
            val shell = System.getenv("SHELL") ?: "/bin/zsh"
            val process = ProcessBuilder(shell, "-l", "-c", "which claude")
                .redirectErrorStream(true)
                .start()

            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val path = reader.readLine()
            val completed = process.waitFor(5, TimeUnit.SECONDS)

            if (completed && process.exitValue() == 0 && !path.isNullOrBlank() && !path.contains("not found")) {
                logger.info("Found Claude CLI via shell: ${path.trim()}")
                path.trim()
            } else {
                process.destroyForcibly()
                null
            }
        } catch (e: Exception) {
            logger.debug("Failed to find CLI via shell", e)
            null
        }
    }

    /**
     * Check if CLI is logged in
     */
    fun isCliLoggedIn(): Boolean {
        val cliPath = getCliPath() ?: return false
        return try {
            val process = ProcessBuilder(cliPath, "auth", "status")
                .redirectErrorStream(true)
                .start()

            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = reader.readText()
            val completed = process.waitFor(5, TimeUnit.SECONDS)

            if (!completed) {
                process.destroyForcibly()
                return false
            }

            // Check if output indicates logged in status
            output.contains("logged in", ignoreCase = true) ||
                    output.contains("authenticated", ignoreCase = true) ||
                    process.exitValue() == 0
        } catch (e: Exception) {
            logger.debug("Failed to check CLI login status", e)
            false
        }
    }

    /**
     * Get CLI version if available
     */
    fun getCliVersion(): String? {
        val cliPath = getCliPath() ?: return null
        return try {
            val process = ProcessBuilder(cliPath, "--version")
                .redirectErrorStream(true)
                .start()

            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = reader.readLine()
            val completed = process.waitFor(3, TimeUnit.SECONDS)

            if (completed && process.exitValue() == 0) output?.trim() else {
                process.destroyForcibly()
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Clear cached CLI path (useful after installation)
     */
    fun clearCache() {
        cachedCliPath = null
        cacheCheckedAt = 0
    }

    /**
     * Send a message using Claude CLI
     */
    suspend fun sendMessage(
        prompt: String,
        context: String? = null,
        onStream: (String) -> Unit
    ): Result<Message> = withContext(Dispatchers.IO) {
        val cliPath = getCliPath()
        if (cliPath == null) {
            return@withContext Result.failure(Exception("Claude CLI not found. Please install it from https://claude.com/claude-code"))
        }

        try {
            val fullPrompt = if (context != null) {
                "$context\n\n$prompt"
            } else {
                prompt
            }

            logger.info("Sending message via CLI: ${fullPrompt.take(100)}...")

            // Build command - use -p for non-interactive mode with streaming JSON output
            // The prompt must be the last argument
            // Note: --output-format stream-json requires --verbose when using -p
            val projectPath = project.basePath ?: "."
            val commandList = mutableListOf(
                cliPath,
                "-p",  // Non-interactive, print response and exit (short flag)
                "--verbose",  // Required for stream-json with -p
                "--output-format", "stream-json",  // Enable streaming JSON output for real-time updates
                "--include-partial-messages",  // CRITICAL: Include streaming deltas as they arrive
                "--permission-mode", "bypassPermissions",  // Skip permission prompts for IDE integration
                fullPrompt
            )

            logger.info("CLI command: ${commandList.joinToString(" ").take(200)}")

            val processBuilder = ProcessBuilder(commandList)
                .directory(File(projectPath))
                .redirectErrorStream(false)

            // Set environment for better output
            // IMPORTANT: Do NOT change HOME - CLI needs access to ~/.claude for auth credentials
            processBuilder.environment()["TERM"] = "dumb"
            processBuilder.environment()["NO_COLOR"] = "1"

            val process = processBuilder.start()
            currentProcess = process

            // Close stdin immediately - we don't need to send input
            process.outputStream.close()

            val responseBuilder = StringBuilder()
            val errorBuilder = StringBuilder()

            // Read stdout and stderr in separate threads to avoid blocking
            val stdoutStream = process.inputStream
            val stderrReader = BufferedReader(InputStreamReader(process.errorStream))

            // Start a thread to read stderr
            val stderrThread = Thread {
                try {
                    var line: String?
                    while (stderrReader.readLine().also { line = it } != null) {
                        errorBuilder.append(line).append("\n")
                        logger.debug("CLI stderr: $line")
                    }
                } catch (e: Exception) {
                    logger.debug("Stderr reader interrupted", e)
                }
            }
            stderrThread.start()

            // Stream stdout character by character for real-time updates
            // Build up JSON lines and parse them as they complete
            val lineBuffer = StringBuilder()
            var byte: Int

            while (stdoutStream.read().also { byte = it } != -1) {
                val char = byte.toChar()

                if (char == '\n') {
                    // Complete line received, parse it
                    val jsonLine = lineBuffer.toString().trim()
                    lineBuffer.clear()

                    if (jsonLine.isEmpty()) continue

                    logger.debug("CLI JSON line: ${jsonLine.take(200)}")

                    try {
                        // Parse JSON line to extract text content
                        val jsonObj = json.parseToJsonElement(jsonLine).jsonObject
                        val type = jsonObj["type"]?.jsonPrimitive?.content

                        when (type) {
                            "stream_event" -> {
                                // Real-time streaming events from --include-partial-messages
                                val event = jsonObj["event"]?.jsonObject
                                val eventType = event?.get("type")?.jsonPrimitive?.content

                                if (eventType == "content_block_delta") {
                                    val delta = event["delta"]?.jsonObject
                                    val deltaType = delta?.get("type")?.jsonPrimitive?.content
                                    if (deltaType == "text_delta") {
                                        val text = delta["text"]?.jsonPrimitive?.content ?: ""
                                        if (text.isNotEmpty()) {
                                            responseBuilder.append(text)
                                            onStream(text)
                                        }
                                    }
                                }
                                // Ignore other stream events (message_start, content_block_start, etc.)
                            }
                            "assistant" -> {
                                // Full message - only use if we haven't already streamed content
                                // This comes AFTER streaming is complete, so skip if we have content
                                if (responseBuilder.isEmpty()) {
                                    val message = jsonObj["message"]?.jsonObject
                                    val content = message?.get("content")?.jsonArray
                                    content?.forEach { contentItem ->
                                        val itemObj = contentItem.jsonObject
                                        val itemType = itemObj["type"]?.jsonPrimitive?.content
                                        if (itemType == "text") {
                                            val text = itemObj["text"]?.jsonPrimitive?.content ?: ""
                                            if (text.isNotEmpty()) {
                                                responseBuilder.append(text)
                                                onStream(text)
                                            }
                                        }
                                    }
                                }
                            }
                            "content_block_delta" -> {
                                // Legacy streaming delta format (direct, not wrapped in stream_event)
                                val delta = jsonObj["delta"]?.jsonObject
                                val deltaType = delta?.get("type")?.jsonPrimitive?.content
                                if (deltaType == "text_delta") {
                                    val text = delta["text"]?.jsonPrimitive?.content ?: ""
                                    if (text.isNotEmpty()) {
                                        responseBuilder.append(text)
                                        onStream(text)
                                    }
                                }
                            }
                            "result" -> {
                                // Final result - only use if streaming didn't provide content
                                val result = jsonObj["result"]?.jsonPrimitive?.content
                                if (result != null && responseBuilder.isEmpty()) {
                                    responseBuilder.append(result)
                                    onStream(result)
                                }
                            }
                            else -> {
                                // For other types, check if there's direct text content
                                val text = jsonObj["text"]?.jsonPrimitive?.content
                                if (text != null && text.isNotEmpty() && responseBuilder.isEmpty()) {
                                    responseBuilder.append(text)
                                    onStream(text)
                                }
                            }
                        }
                    } catch (e: Exception) {
                        // Not JSON or parsing failed - might be plain text output
                        // This handles the case where stream-json isn't supported
                        if (jsonLine.isNotBlank() && !jsonLine.startsWith("{")) {
                            responseBuilder.append(jsonLine).append("\n")
                            onStream(jsonLine + "\n")
                        }
                        logger.debug("JSON parse error (may be plain text): ${e.message}")
                    }
                } else {
                    lineBuffer.append(char)
                }
            }

            // Process any remaining content in buffer
            if (lineBuffer.isNotEmpty()) {
                val remaining = lineBuffer.toString().trim()
                if (remaining.isNotBlank() && !remaining.startsWith("{")) {
                    responseBuilder.append(remaining)
                    onStream(remaining)
                }
            }

            // Wait for stderr thread
            stderrThread.join(1000)

            // Wait for process with timeout (5 minutes max)
            val completed = process.waitFor(300, TimeUnit.SECONDS)
            currentProcess = null

            if (!completed) {
                process.destroyForcibly()
                return@withContext Result.failure(Exception("CLI request timed out after 5 minutes"))
            }

            val exitCode = process.exitValue()
            val responseText = responseBuilder.toString().trim()
            val errorText = errorBuilder.toString().trim()

            // Comprehensive logging for debugging
            logger.info("=== CLI EXECUTION COMPLETE ===")
            logger.info("CLI exit code: $exitCode")
            logger.info("CLI response length: ${responseText.length} chars")
            logger.info("CLI response preview: ${responseText.take(300)}")
            logger.info("CLI stderr length: ${errorText.length} chars")
            if (errorText.isNotEmpty()) {
                logger.info("CLI stderr: ${errorText.take(300)}")
            }

            // IMPORTANT: If we have ANY response text, return it as success
            // The CLI may return non-zero exit code but still have valid response
            if (responseText.isNotEmpty()) {
                logger.info("CLI SUCCESS: Returning response of ${responseText.length} chars")
                return@withContext Result.success(
                    Message(
                        role = MessageRole.ASSISTANT,
                        content = responseText
                    )
                )
            }

            // Only treat as error if no response AND non-zero exit
            if (exitCode != 0) {
                val rawError = errorText.ifEmpty { "CLI exited with code $exitCode" }

                // Parse common CLI errors for better UX
                val errorMsg = when {
                    rawError.contains("rate limit", ignoreCase = true) || rawError.contains("429") ->
                        "Claude Code rate limit reached. Please wait a few minutes."
                    rawError.contains("context length", ignoreCase = true) || rawError.contains("too many tokens", ignoreCase = true) ->
                        "Context limit reached. Try clearing the chat or reducing the number of files in context."
                    rawError.contains("not logged in", ignoreCase = true) || rawError.contains("auth", ignoreCase = true) ->
                        "Claude Code authentication error. Please run 'claude login' in your terminal."
                    else -> rawError
                }

                logger.error("CLI FAILURE: No response and exit code $exitCode. Error: $rawError")
                return@withContext Result.failure(Exception(errorMsg))
            }

            // Exit code 0 but empty response (rare case)
            logger.warn("CLI returned empty response with exit code 0")
            Result.success(
                Message(
                    role = MessageRole.ASSISTANT,
                    content = "(No response from Claude CLI)"
                )
            )
        } catch (e: Exception) {
            logger.error("CLI execution failed", e)
            currentProcess?.destroyForcibly()
            currentProcess = null
            Result.failure(e)
        }
    }

    /**
     * Send message in conversation mode (maintains context)
     */
    suspend fun sendMessageInConversation(
        messages: List<Message>,
        systemPrompt: String? = null,
        onStream: (String) -> Unit
    ): Result<Message> = withContext(Dispatchers.IO) {
        // Build conversation context for CLI
        val context = buildString {
            if (systemPrompt != null) {
                append("System: $systemPrompt\n\n")
            }

            // Include recent messages for context (last 10)
            val recentMessages = messages.takeLast(10)
            for (msg in recentMessages.dropLast(1)) { // Exclude last message as it's the current prompt
                val role = when (msg.role) {
                    MessageRole.USER -> "Human"
                    MessageRole.ASSISTANT -> "Assistant"
                    MessageRole.SYSTEM -> "System"
                }
                append("$role: ${msg.content}\n\n")
            }
        }

        val lastMessage = messages.lastOrNull()?.content ?: ""
        sendMessage(lastMessage, context.ifEmpty { null }, onStream)
    }

    /**
     * Stop current CLI process
     */
    fun stopCurrentProcess() {
        currentProcess?.let { process ->
            try {
                process.destroyForcibly()
                currentProcess = null
            } catch (e: Exception) {
                logger.warn("Failed to stop CLI process", e)
            }
        }
    }

    /**
     * Execute 'claude undo' to rollback last turn's changes
     */
    suspend fun executeUndo(): Result<Unit> = withContext(Dispatchers.IO) {
        val cliPath = getCliPath() ?: return@withContext Result.failure(Exception("CLI not found"))
        val projectPath = project.basePath ?: "."

        try {
            val process = ProcessBuilder(cliPath, "undo")
                .directory(File(projectPath))
                .redirectErrorStream(true)
                .start()

            val completed = process.waitFor(30, TimeUnit.SECONDS)
            if (!completed) {
                process.destroyForcibly()
                return@withContext Result.failure(Exception("Undo timed out"))
            }

            if (process.exitValue() == 0) {
                Result.success(Unit)
            } else {
                val error = process.inputStream.bufferedReader().readText()
                Result.failure(Exception(error.ifEmpty { "Undo failed with exit code ${process.exitValue()}" }))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        fun getInstance(project: Project): ClaudeCliService {
            return project.getService(ClaudeCliService::class.java)
        }
    }
}
