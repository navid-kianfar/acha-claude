package com.achaclaude.services

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage

enum class AuthMethod {
    API_KEY,
    CLAUDE_AI
}

enum class TranscriptionMode {
    OS_NATIVE,  // Use macOS/Windows built-in speech recognition
    WHISPER     // Use OpenAI Whisper (requires installation)
}

@Service(Service.Level.APP)
@State(
    name = "AchaClaudeSettings",
    storages = [Storage("acha-claude-settings.xml")]
)
class AchaClaudeSettings : PersistentStateComponent<AchaClaudeSettings.State> {

    data class State(
        var authMethod: AuthMethod = AuthMethod.API_KEY,
        var apiKey: String = "",
        var oauthAccessToken: String = "",
        var oauthRefreshToken: String = "",
        var oauthTokenExpiresAt: Long = 0,
        var selectedModel: String = "claude-sonnet-4-5-20250929",
        var autoAcceptDefault: Boolean = false,
        var extendedThinkingDefault: Boolean = false,
        var shareFileContext: Boolean = true,
        var shareDiagnostics: Boolean = true,
        var diagnosticSeverityFilter: String = "all", // "all", "error", "warning"
        var maxContextFiles: Int = 10,
        var fontSize: Int = 13,
        var showTokenCount: Boolean = true,
        var thinkingBudgetTokens: Int = 10000,
        var useCliMode: Boolean = true, // CLI mode is now the default
        var enableCodeCompletion: Boolean = true,
        var transcriptionMode: TranscriptionMode = TranscriptionMode.OS_NATIVE // Default to free OS native
    )

    private var myState = State()

    override fun getState(): State = myState

    override fun loadState(state: State) {
        myState = state
    }

    var authMethod: AuthMethod
        get() = myState.authMethod
        set(value) { myState.authMethod = value }

    var apiKey: String
        get() = myState.apiKey
        set(value) { myState.apiKey = value }

    var selectedModel: String
        get() = myState.selectedModel
        set(value) { myState.selectedModel = value }

    var autoAcceptDefault: Boolean
        get() = myState.autoAcceptDefault
        set(value) { myState.autoAcceptDefault = value }

    var extendedThinkingDefault: Boolean
        get() = myState.extendedThinkingDefault
        set(value) { myState.extendedThinkingDefault = value }

    var shareFileContext: Boolean
        get() = myState.shareFileContext
        set(value) { myState.shareFileContext = value }

    var shareDiagnostics: Boolean
        get() = myState.shareDiagnostics
        set(value) { myState.shareDiagnostics = value }

    var diagnosticSeverityFilter: String
        get() = myState.diagnosticSeverityFilter
        set(value) { myState.diagnosticSeverityFilter = value }

    var maxContextFiles: Int
        get() = myState.maxContextFiles
        set(value) { myState.maxContextFiles = value }

    var fontSize: Int
        get() = myState.fontSize
        set(value) { myState.fontSize = value }

    var showTokenCount: Boolean
        get() = myState.showTokenCount
        set(value) { myState.showTokenCount = value }

    var thinkingBudgetTokens: Int
        get() = myState.thinkingBudgetTokens
        set(value) { myState.thinkingBudgetTokens = value }

    var useCliMode: Boolean
        get() {
            val value = myState.useCliMode
            com.intellij.openapi.diagnostic.Logger.getInstance(AchaClaudeSettings::class.java)
                .debug("useCliMode getter: returning $value")
            return value
        }
        set(value) {
            com.intellij.openapi.diagnostic.Logger.getInstance(AchaClaudeSettings::class.java)
                .info("useCliMode setter: changing from ${myState.useCliMode} to $value")
            myState.useCliMode = value
        }

    var enableCodeCompletion: Boolean
        get() = myState.enableCodeCompletion
        set(value) { myState.enableCodeCompletion = value }

    var transcriptionMode: TranscriptionMode
        get() = myState.transcriptionMode
        set(value) { myState.transcriptionMode = value }

    var oauthAccessToken: String
        get() = myState.oauthAccessToken
        set(value) { myState.oauthAccessToken = value }

    var oauthRefreshToken: String
        get() = myState.oauthRefreshToken
        set(value) { myState.oauthRefreshToken = value }

    var oauthTokenExpiresAt: Long
        get() = myState.oauthTokenExpiresAt
        set(value) { myState.oauthTokenExpiresAt = value }

    fun isOAuthTokenValid(): Boolean {
        return oauthAccessToken.isNotBlank() && 
               System.currentTimeMillis() < oauthTokenExpiresAt - 60000 // 1 minute buffer
    }

    companion object {
        val AVAILABLE_MODELS = listOf(
            "claude-sonnet-4-5-20250929",
            "claude-opus-4-5-20251101",
            "claude-haiku-4-5-20251001"
        )

        fun getInstance(): AchaClaudeSettings {
            return ApplicationManager.getApplication().getService(AchaClaudeSettings::class.java)
        }
    }
}
