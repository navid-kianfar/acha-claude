package com.achaclaude.services

import com.intellij.ide.BrowserUtil
import com.intellij.openapi.components.Service
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.project.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ServerSocket
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.*
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Service for handling Claude.ai OAuth authentication
 * Implements PKCE (Proof Key for Code Exchange) flow
 */
@Service(Service.Level.PROJECT)
class ClaudeAiAuthService(private val project: Project) {

    private val logger = Logger.getInstance(ClaudeAiAuthService::class.java)
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }

    // OAuth configuration - these would typically come from environment or config
    // Note: These are placeholder values - actual values need to be obtained from Anthropic
    private val clientId = System.getenv("CLAUDE_OAUTH_CLIENT_ID") ?: "acha-claude-plugin"
    private val redirectUri = "http://localhost:8765/oauth/callback"
    private val authUrl = "https://claude.ai/oauth/authorize"
    private val tokenUrl = "https://api.anthropic.com/v1/oauth/token"

    /**
     * Start OAuth flow - opens browser and starts callback server
     */
    suspend fun startAuthFlow(): Result<OAuthTokens> = withContext(Dispatchers.IO) {
        try {
            val state = UUID.randomUUID().toString()
            val codeVerifier = generateCodeVerifier()
            val codeChallenge = generateCodeChallenge(codeVerifier)

            // Build authorization URL
            val authUri = buildString {
                append(authUrl)
                append("?response_type=code")
                append("&client_id=${URLEncoder.encode(clientId, StandardCharsets.UTF_8)}")
                append("&redirect_uri=${URLEncoder.encode(redirectUri, StandardCharsets.UTF_8)}")
                append("&scope=${URLEncoder.encode("read write", StandardCharsets.UTF_8)}")
                append("&state=${URLEncoder.encode(state, StandardCharsets.UTF_8)}")
                append("&code_challenge=${URLEncoder.encode(codeChallenge, StandardCharsets.UTF_8)}")
                append("&code_challenge_method=S256")
            }

            logger.info("Starting OAuth flow with state: $state")

            // Open browser
            BrowserUtil.browse(authUri)

            // Start callback server and wait for authorization code
            val authCode = startCallbackServer(state)
                ?: return@withContext Result.failure(Exception("OAuth flow cancelled or timed out"))

            // Exchange authorization code for tokens
            val tokens = exchangeCodeForTokens(authCode, codeVerifier)
            Result.success(tokens)
        } catch (e: Exception) {
            logger.error("OAuth flow failed", e)
            Result.failure(e)
        }
    }

    /**
     * Start local HTTP server to receive OAuth callback
     */
    private suspend fun startCallbackServer(expectedState: String): String? = suspendCancellableCoroutine { continuation ->
        var serverSocket: ServerSocket? = null
        var serverThread: Thread? = null

        continuation.invokeOnCancellation {
            serverSocket?.close()
            serverThread?.interrupt()
        }

        try {
            serverSocket = ServerSocket(8765)
            logger.info("Started OAuth callback server on port 8765")

            serverThread = Thread {
                try {
                    val socket = serverSocket!!.accept()
                    val input = socket.getInputStream()
                    val output = socket.getOutputStream()

                    // Read request
                    val request = input.bufferedReader().readText()
                    logger.debug("Received OAuth callback: ${request.take(200)}")

                    // Parse query parameters
                    val queryString = request.lines().firstOrNull { it.startsWith("GET") }
                        ?.substringAfter("?")?.substringBefore(" ")

                    if (queryString != null) {
                        val params = queryString.split("&").associate {
                            val (key, value) = it.split("=", limit = 2)
                            key to URLDecoder.decode(value, StandardCharsets.UTF_8)
                        }

                        val code = params["code"]
                        val state = params["state"]
                        val error = params["error"]

                        // Send response
                        val response = when {
                            error != null -> {
                                """
                                <html>
                                <body>
                                    <h1>Authentication Error</h1>
                                    <p>$error</p>
                                    <p>You can close this window.</p>
                                </body>
                                </html>
                                """.trimIndent()
                            }
                            state == expectedState && code != null -> {
                                """
                                <html>
                                <body>
                                    <h1>Authentication Successful</h1>
                                <p>You can close this window and return to the IDE.</p>
                                </body>
                                </html>
                                """.trimIndent()
                            }
                            else -> {
                                """
                                <html>
                                <body>
                                    <h1>Authentication Failed</h1>
                                    <p>Invalid state parameter. Please try again.</p>
                                </body>
                                </html>
                                """.trimIndent()
                            }
                        }

                        val httpResponse = """
                            HTTP/1.1 200 OK
                            Content-Type: text/html; charset=utf-8
                            Content-Length: ${response.length}
                            
                            $response
                        """.trimIndent()

                        output.write(httpResponse.toByteArray())
                        output.flush()
                        socket.close()

                        // Resume with code or error
                        if (error != null) {
                            continuation.resumeWithException(Exception("OAuth error: $error"))
                        } else if (state == expectedState && code != null) {
                            continuation.resume(code)
                        } else {
                            continuation.resumeWithException(Exception("Invalid OAuth response"))
                        }
                    } else {
                        continuation.resumeWithException(Exception("Invalid callback request"))
                    }
                } catch (e: Exception) {
                    if (!continuation.isCancelled) {
                        continuation.resumeWithException(e)
                    }
                } finally {
                    try {
                        serverSocket?.close()
                    } catch (e: Exception) {
                        logger.warn("Error closing callback server", e)
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }

            // Timeout after 5 minutes
            Timer().schedule(object : TimerTask() {
                override fun run() {
                    if (!continuation.isCompleted) {
                        serverSocket?.close()
                        continuation.resumeWithException(Exception("OAuth flow timed out"))
                    }
                }
            }, 300_000) // 5 minutes

        } catch (e: Exception) {
            continuation.resumeWithException(e)
        }
    }

    /**
     * Exchange authorization code for access and refresh tokens
     */
    private suspend fun exchangeCodeForTokens(authCode: String, codeVerifier: String): OAuthTokens = withContext(Dispatchers.IO) {
        val requestBody = buildJsonObject {
            put("grant_type", "authorization_code")
            put("code", authCode)
            put("redirect_uri", redirectUri)
            put("client_id", clientId)
            put("code_verifier", codeVerifier)
        }

        val request = Request.Builder()
            .url(tokenUrl)
            .header("Content-Type", "application/json")
            .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val response = client.newCall(request).execute()
        val responseBody = response.body?.string()

        if (!response.isSuccessful) {
            throw Exception("Token exchange failed: ${response.code} - $responseBody")
        }

        val responseBodyStr = responseBody ?: throw Exception("Empty response body")
        val tokenResponse = json.decodeFromString<TokenResponse>(responseBodyStr)
        val refreshTokenValue: String = tokenResponse.refreshToken ?: throw Exception("Refresh token not provided in response")
        OAuthTokens(
            accessToken = tokenResponse.accessToken,
            refreshToken = refreshTokenValue,
            expiresIn = tokenResponse.expiresIn,
            tokenType = tokenResponse.tokenType ?: "Bearer"
        )
    }

    /**
     * Refresh access token using refresh token
     */
    suspend fun refreshAccessToken(refreshToken: String): Result<OAuthTokens> = withContext(Dispatchers.IO) {
        try {
            val requestBody = buildJsonObject {
                put("grant_type", "refresh_token")
                put("refresh_token", refreshToken)
                put("client_id", clientId)
            }

            val request = Request.Builder()
                .url(tokenUrl)
                .header("Content-Type", "application/json")
                .post(requestBody.toString().toRequestBody("application/json".toMediaType()))
                .build()

            val response = client.newCall(request).execute()
            val responseBody = response.body?.string()

            if (!response.isSuccessful) {
                return@withContext Result.failure(Exception("Token refresh failed: ${response.code} - $responseBody"))
            }

            val responseBodyStr = responseBody ?: throw Exception("Empty response body")
            val tokenResponse = json.decodeFromString<TokenResponse>(responseBodyStr)
            val newRefreshToken: String = tokenResponse.refreshToken ?: refreshToken
            Result.success(
                OAuthTokens(
                    accessToken = tokenResponse.accessToken,
                    refreshToken = newRefreshToken,
                    expiresIn = tokenResponse.expiresIn,
                    tokenType = tokenResponse.tokenType ?: "Bearer"
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Generate PKCE code verifier
     */
    private fun generateCodeVerifier(): String {
        val random = SecureRandom()
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    /**
     * Generate PKCE code challenge from verifier
     */
    private fun generateCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(verifier.toByteArray(StandardCharsets.UTF_8))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(hash)
    }

    companion object {
        fun getInstance(project: Project): ClaudeAiAuthService {
            return project.getService(ClaudeAiAuthService::class.java)
        }
    }
}

@Serializable
data class OAuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Int,
    val tokenType: String
)

@Serializable
private data class TokenResponse(
    @SerialName("access_token")
    val accessToken: String,
    @SerialName("refresh_token")
    val refreshToken: String? = null,
    @SerialName("expires_in")
    val expiresIn: Int,
    @SerialName("token_type")
    val tokenType: String? = null
)

// Helper for URL decoding
private object URLDecoder {
    fun decode(s: String, charset: java.nio.charset.Charset): String {
        return java.net.URLDecoder.decode(s, charset)
    }
}

