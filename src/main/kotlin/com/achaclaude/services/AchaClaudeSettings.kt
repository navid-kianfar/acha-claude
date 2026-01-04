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

@Service(Service.Level.APP)
@State(
    name = "AchaClaudeSettings",
    storages = [Storage("acha-claude-settings.xml")]
)
class AchaClaudeSettings : PersistentStateComponent<AchaClaudeSettings.State> {

    data class State(
        var authMethod: AuthMethod = AuthMethod.API_KEY,
        var apiKey: String = "",
        var selectedModel: String = "claude-sonnet-4-5-20250929",
        var autoAcceptDefault: Boolean = false,
        var extendedThinkingDefault: Boolean = false,
        var shareFileContext: Boolean = true,
        var shareDiagnostics: Boolean = true,
        var maxContextFiles: Int = 10,
        var fontSize: Int = 13,
        var showTokenCount: Boolean = true,
        var thinkingBudgetTokens: Int = 10000,
        var useCliMode: Boolean = true, // CLI mode is now the default
        var enableCodeCompletion: Boolean = true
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
        get() = myState.useCliMode
        set(value) { myState.useCliMode = value }

    var enableCodeCompletion: Boolean
        get() = myState.enableCodeCompletion
        set(value) { myState.enableCodeCompletion = value }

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
