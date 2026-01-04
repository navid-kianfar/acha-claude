package com.achaclaude.settings

import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.ClaudeCliService
import com.achaclaude.services.TranscriptionMode
import com.intellij.icons.AllIcons
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Cursor
import java.awt.FlowLayout
import java.awt.Font
import javax.swing.*

class AchaClaudeSettingsConfigurable : Configurable {

    private var settingsPanel: JPanel? = null

    // Connection Mode
    private val useCliModeCheckbox = JBCheckBox("Use Claude CLI (recommended)")
    private val cliStatusLabel = JBLabel()
    private val cliLoginStatusLabel = JBLabel()
    private val refreshCliButton = JButton("Refresh")

    // Authentication Method
    private val authMethodGroup = ButtonGroup()
    private val useApiKeyRadio = JRadioButton("API Key")
    private val useOAuthRadio = JRadioButton("Claude.ai Account (OAuth)")

    // Authentication
    private val apiKeyField = JBPasswordField()
    private val apiKeyStatusLabel = JBLabel()
    private val validateApiKeyButton = JButton("Validate")
    
    // OAuth
    private val oauthStatusLabel = JBLabel()
    private val oauthLoginButton = JButton("Login with Claude.ai")
    private val oauthLogoutButton = JButton("Logout")

    // Model
    private val modelSelector = ComboBox(AchaClaudeSettings.AVAILABLE_MODELS.toTypedArray())

    // Behavior
    private val autoAcceptCheckbox = JBCheckBox("Enable auto-accept by default")
    private val extendedThinkingCheckbox = JBCheckBox("Enable extended thinking by default")
    private val shareContextCheckbox = JBCheckBox("Automatically share file context")
    private val shareDiagnosticsCheckbox = JBCheckBox("Share diagnostic errors")
    private val enableCodeCompletionCheckbox = JBCheckBox("Enable Claude code completion")

    // Appearance
    private val fontSizeSpinner = JSpinner(SpinnerNumberModel(13, 10, 24, 1))
    private val showTokenCountCheckbox = JBCheckBox("Show token count")

    // Thinking
    private val thinkingBudgetField = JBTextField()

    // Voice Transcription
    private val transcriptionModeCombo = ComboBox(arrayOf(
        "OS Native (Free)" to TranscriptionMode.OS_NATIVE,
        "Whisper (Local)" to TranscriptionMode.WHISPER
    ))
    private val transcriptionInfoLabel = JBLabel()

    private val settings = AchaClaudeSettings.getInstance()

    override fun getDisplayName(): String = "AchaClaude"

    override fun createComponent(): JComponent {
        // Setup buttons
        refreshCliButton.apply {
            preferredSize = JBUI.size(80, 24)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener {
                // Clear cache and re-check
                val project = ProjectManager.getInstance().openProjects.firstOrNull()
                project?.let { ClaudeCliService.getInstance(it).clearCache() }
                updateCliStatus()
            }
        }

        validateApiKeyButton.apply {
            preferredSize = JBUI.size(80, 24)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { validateApiKey() }
        }

        // Setup auth method radio buttons
        authMethodGroup.add(useApiKeyRadio)
        authMethodGroup.add(useOAuthRadio)
        useApiKeyRadio.addActionListener { updateFieldStates() }
        useOAuthRadio.addActionListener { updateFieldStates() }

        // OAuth buttons
        oauthLoginButton.apply {
            preferredSize = JBUI.size(180, 28)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { startOAuthFlow() }
        }
        oauthLogoutButton.apply {
            preferredSize = JBUI.size(100, 28)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { logoutOAuth() }
        }

        // Check CLI availability
        updateCliStatus()
        updateOAuthStatus()

        // CLI Mode section with better layout
        val cliPanel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = JBUI.Borders.empty(4, 0)

            val checkboxRow = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
                add(useCliModeCheckbox)
            }
            add(checkboxRow)

            val statusRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 4)).apply {
                add(cliStatusLabel)
                add(refreshCliButton)
            }
            add(statusRow)

            val loginRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
                add(cliLoginStatusLabel)
            }
            add(loginRow)
        }

        useCliModeCheckbox.addActionListener {
            updateFieldStates()
        }

        // API Key section with validation
        val apiKeyPanel = JPanel(BorderLayout(8, 4)).apply {
            val inputRow = JPanel(BorderLayout(4, 0)).apply {
                add(apiKeyField, BorderLayout.CENTER)
                add(validateApiKeyButton, BorderLayout.EAST)
            }
            add(inputRow, BorderLayout.CENTER)

            val statusRow = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
                add(apiKeyStatusLabel)
            }
            add(statusRow, BorderLayout.SOUTH)
        }

        val apiKeyHint = JBLabel("Get your API key from console.anthropic.com").apply {
            foreground = JBColor.GRAY
            font = font.deriveFont(11f)
        }

        // OAuth panel
        val oauthPanel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = JBUI.Borders.empty(4, 0)
            
            val buttonRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 4)).apply {
                add(oauthLoginButton)
                add(oauthLogoutButton)
            }
            add(buttonRow)
            
            val statusRow = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
                add(oauthStatusLabel)
            }
            add(statusRow)
        }

        // Reorganized settings layout
        settingsPanel = FormBuilder.createFormBuilder()
            // Section 1: Connection & Authentication
            .addComponent(JBLabel("Connection & Authentication").apply {
                font = font.deriveFont(Font.BOLD, 15f)
                border = JBUI.Borders.emptyBottom(8)
            })
            .addComponent(cliPanel)
            
            // Authentication section (only relevant when CLI mode is disabled)
            .addComponent(JPanel().apply {
                isOpaque = false
                layout = BoxLayout(this, BoxLayout.Y_AXIS)
                border = JBUI.Borders.empty(8, 0, 0, 0)
                
                val authHeader = JBLabel("Authentication Method (when CLI is disabled)").apply {
                    font = font.deriveFont(Font.BOLD, 12f)
                    foreground = JBColor.GRAY
                    border = JBUI.Borders.emptyBottom(6)
                }
                add(authHeader)
                
                val radioPanel = JPanel(FlowLayout(FlowLayout.LEFT, 12, 4)).apply {
                    isOpaque = false
                    add(useApiKeyRadio)
                    add(useOAuthRadio)
                }
                add(radioPanel)
                
                // API Key section
                val apiKeySection = JPanel().apply {
                    isOpaque = false
                    layout = BoxLayout(this, BoxLayout.Y_AXIS)
                    border = JBUI.Borders.empty(8, 12, 0, 0)
                    
                    val apiKeyHeader = JBLabel("API Key").apply {
                        font = font.deriveFont(Font.BOLD, 11f)
                        border = JBUI.Borders.emptyBottom(4)
                    }
                    add(apiKeyHeader)
                    add(apiKeyPanel)
                    add(apiKeyHint)
                }
                add(apiKeySection)
                
                // OAuth section
                val oauthSection = JPanel().apply {
                    isOpaque = false
                    layout = BoxLayout(this, BoxLayout.Y_AXIS)
                    border = JBUI.Borders.empty(8, 12, 0, 0)
                    
                    val oauthHeader = JBLabel("OAuth (Claude.ai Account)").apply {
                        font = font.deriveFont(Font.BOLD, 11f)
                        border = JBUI.Borders.emptyBottom(4)
                    }
                    add(oauthHeader)
                    add(oauthPanel)
                }
                add(oauthSection)
            })
            
            .addSeparator()
            
            // Section 2: Model Selection
            .addComponent(JBLabel("Model Selection").apply {
                font = font.deriveFont(Font.BOLD, 14f)
                border = JBUI.Borders.emptyTop(8)
            })
            .addLabeledComponent(JBLabel("Claude Model:"), modelSelector, 1, false)
            
            .addSeparator()
            
            // Section 3: Behavior Settings
            .addComponent(JBLabel("Behavior").apply {
                font = font.deriveFont(Font.BOLD, 14f)
                border = JBUI.Borders.emptyTop(8)
            })
            .addComponent(autoAcceptCheckbox)
            .addComponent(extendedThinkingCheckbox)
            .addComponent(shareContextCheckbox)
            .addComponent(shareDiagnosticsCheckbox)
            .addComponent(enableCodeCompletionCheckbox)
            .addLabeledComponent(JBLabel("Thinking budget (tokens):"), thinkingBudgetField, 1, false)
            
            .addSeparator()

            // Section 4: Voice Input
            .addComponent(JBLabel("Voice Input").apply {
                font = font.deriveFont(Font.BOLD, 14f)
                border = JBUI.Borders.emptyTop(8)
            })
            .addLabeledComponent(JBLabel("Transcription Engine:"), createTranscriptionPanel(), 1, false)

            .addSeparator()

            // Section 5: Appearance
            .addComponent(JBLabel("Appearance").apply {
                font = font.deriveFont(Font.BOLD, 14f)
                border = JBUI.Borders.emptyTop(8)
            })
            .addLabeledComponent(JBLabel("Font size:"), fontSizeSpinner, 1, false)
            .addComponent(showTokenCountCheckbox)

            .addComponentFillVertically(JPanel(), 0)
            .panel

        loadSettings()
        updateFieldStates()

        return settingsPanel!!
    }

    private fun updateFieldStates() {
        val useCliMode = useCliModeCheckbox.isSelected
        val useOAuth = useOAuthRadio.isSelected
        val useApiKey = useApiKeyRadio.isSelected
        
        // When CLI mode is enabled, disable all authentication options
        val authEnabled = !useCliMode
        
        useApiKeyRadio.isEnabled = authEnabled
        useOAuthRadio.isEnabled = authEnabled
        
        apiKeyField.isEnabled = authEnabled && useApiKey
        validateApiKeyButton.isEnabled = authEnabled && useApiKey
        oauthLoginButton.isEnabled = authEnabled && useOAuth
        oauthLogoutButton.isEnabled = authEnabled && useOAuth && settings.oauthAccessToken.isNotBlank()
    }

    private fun updateCliStatus() {
        val project = ProjectManager.getInstance().openProjects.firstOrNull()
        if (project == null) {
            cliStatusLabel.icon = AllIcons.General.Information
            cliStatusLabel.text = "Open a project to detect CLI"
            cliStatusLabel.foreground = JBColor.GRAY
            cliLoginStatusLabel.icon = null
            cliLoginStatusLabel.text = ""
            refreshCliButton.isEnabled = true
            return
        }

        // Show loading state
        cliStatusLabel.icon = AllIcons.Process.Step_1
        cliStatusLabel.text = "Checking CLI..."
        cliStatusLabel.foreground = JBColor.GRAY
        cliLoginStatusLabel.icon = null
        cliLoginStatusLabel.text = ""
        refreshCliButton.isEnabled = false

        // Check CLI in background to avoid blocking EDT
        object : SwingWorker<CliCheckResult, Void>() {
            override fun doInBackground(): CliCheckResult {
                return try {
                    val cliService = ClaudeCliService.getInstance(project)
                    cliService.clearCache()  // Force fresh check
                    val cliAvailable = cliService.isCliAvailable()
                    val cliPath = if (cliAvailable) cliService.getCliPath() else null
                    val version = if (cliAvailable) cliService.getCliVersion() else null
                    val loggedIn = if (cliAvailable) cliService.isCliLoggedIn() else false
                    CliCheckResult(cliAvailable, cliPath, version, loggedIn, null)
                } catch (e: Exception) {
                    CliCheckResult(false, null, null, false, e.message)
                }
            }

            override fun done() {
                refreshCliButton.isEnabled = true
                try {
                    val result = get()
                    updateCliStatusUI(result)
                } catch (e: Exception) {
                    cliStatusLabel.icon = AllIcons.General.Error
                    cliStatusLabel.text = "Error: ${e.message?.take(50) ?: "Unknown"}"
                    cliStatusLabel.foreground = JBColor.RED
                }
            }
        }.execute()
    }

    private data class CliCheckResult(
        val available: Boolean,
        val path: String?,
        val version: String?,
        val loggedIn: Boolean,
        val error: String?
    )

    private fun updateCliStatusUI(result: CliCheckResult) {
        if (result.error != null) {
            cliStatusLabel.icon = AllIcons.General.Error
            cliStatusLabel.text = "Error checking CLI: ${result.error}"
            cliStatusLabel.foreground = JBColor.RED
            cliLoginStatusLabel.icon = null
            cliLoginStatusLabel.text = ""
            return
        }

        if (result.available) {
            val displayPath = result.path?.let {
                if (it.length > 40) "..." + it.takeLast(37) else it
            } ?: "unknown"

            cliStatusLabel.icon = AllIcons.General.InspectionsOK
            cliStatusLabel.text = "CLI found: $displayPath" + (result.version?.let { " ($it)" } ?: "")
            cliStatusLabel.foreground = JBColor.namedColor("Label.successForeground", JBColor(0x2E7D32, 0x6BBF6B))

            if (result.loggedIn) {
                cliLoginStatusLabel.icon = AllIcons.General.InspectionsOK
                cliLoginStatusLabel.text = "Logged in"
                cliLoginStatusLabel.foreground = JBColor.namedColor("Label.successForeground", JBColor(0x2E7D32, 0x6BBF6B))
            } else {
                cliLoginStatusLabel.icon = AllIcons.General.Warning
                cliLoginStatusLabel.text = "Not logged in. Run 'claude login' in terminal"
                cliLoginStatusLabel.foreground = JBColor.namedColor("Label.warningForeground", JBColor(0xF57C00, 0xFFB74D))
            }
        } else {
            cliStatusLabel.icon = AllIcons.General.Warning
            cliStatusLabel.text = "CLI not found"
            cliStatusLabel.foreground = JBColor.namedColor("Label.warningForeground", JBColor(0xF57C00, 0xFFB74D))

            cliLoginStatusLabel.icon = null
            cliLoginStatusLabel.text = "Install from: https://claude.com/claude-code"
            cliLoginStatusLabel.foreground = JBColor.GRAY
        }
    }

    private fun validateApiKey() {
        val apiKey = String(apiKeyField.password)
        if (apiKey.isBlank()) {
            apiKeyStatusLabel.icon = AllIcons.General.Warning
            apiKeyStatusLabel.text = "API key is empty"
            apiKeyStatusLabel.foreground = JBColor.namedColor("Label.warningForeground", JBColor(0xF57C00, 0xFFB74D))
            return
        }

        if (!apiKey.startsWith("sk-ant-")) {
            apiKeyStatusLabel.icon = AllIcons.General.Error
            apiKeyStatusLabel.text = "Invalid format. API keys start with 'sk-ant-'"
            apiKeyStatusLabel.foreground = JBColor.RED
            return
        }

        // Basic format validation passed
        apiKeyStatusLabel.icon = AllIcons.General.InspectionsOK
        apiKeyStatusLabel.text = "Format looks valid"
        apiKeyStatusLabel.foreground = JBColor.namedColor("Label.successForeground", JBColor(0x2E7D32, 0x6BBF6B))
    }

    private fun loadSettings() {
        useCliModeCheckbox.isSelected = settings.state.useCliMode
        
        // Set auth method
        when (settings.authMethod) {
            com.achaclaude.services.AuthMethod.API_KEY -> useApiKeyRadio.isSelected = true
            com.achaclaude.services.AuthMethod.CLAUDE_AI -> useOAuthRadio.isSelected = true
        }
        
        apiKeyField.text = settings.apiKey
        updateFieldStates()

        modelSelector.selectedItem = settings.selectedModel
        autoAcceptCheckbox.isSelected = settings.autoAcceptDefault
        extendedThinkingCheckbox.isSelected = settings.extendedThinkingDefault
        shareContextCheckbox.isSelected = settings.shareFileContext
        shareDiagnosticsCheckbox.isSelected = settings.shareDiagnostics
        enableCodeCompletionCheckbox.isSelected = settings.state.enableCodeCompletion
        fontSizeSpinner.value = settings.fontSize
        showTokenCountCheckbox.isSelected = settings.showTokenCount
        thinkingBudgetField.text = settings.thinkingBudgetTokens.toString()

        // Load transcription mode
        for (i in 0 until transcriptionModeCombo.itemCount) {
            val item = transcriptionModeCombo.getItemAt(i) as Pair<*, *>
            if (item.second == settings.transcriptionMode) {
                transcriptionModeCombo.selectedIndex = i
                break
            }
        }
        updateTranscriptionInfo()
    }

    override fun isModified(): Boolean {
        val authMethodChanged = when {
            useApiKeyRadio.isSelected -> settings.authMethod != com.achaclaude.services.AuthMethod.API_KEY
            useOAuthRadio.isSelected -> settings.authMethod != com.achaclaude.services.AuthMethod.CLAUDE_AI
            else -> false
        }
        
        return useCliModeCheckbox.isSelected != settings.state.useCliMode ||
                authMethodChanged ||
                String(apiKeyField.password) != settings.apiKey ||
                modelSelector.selectedItem != settings.selectedModel ||
                autoAcceptCheckbox.isSelected != settings.autoAcceptDefault ||
                extendedThinkingCheckbox.isSelected != settings.extendedThinkingDefault ||
                shareContextCheckbox.isSelected != settings.shareFileContext ||
                shareDiagnosticsCheckbox.isSelected != settings.shareDiagnostics ||
                enableCodeCompletionCheckbox.isSelected != settings.state.enableCodeCompletion ||
                fontSizeSpinner.value != settings.fontSize ||
                showTokenCountCheckbox.isSelected != settings.showTokenCount ||
                thinkingBudgetField.text != settings.thinkingBudgetTokens.toString() ||
                getSelectedTranscriptionMode() != settings.transcriptionMode
    }

    private fun getSelectedTranscriptionMode(): TranscriptionMode {
        return (transcriptionModeCombo.selectedItem as? Pair<*, *>)?.second as? TranscriptionMode
            ?: TranscriptionMode.OS_NATIVE
    }

    override fun apply() {
        settings.state.useCliMode = useCliModeCheckbox.isSelected
        
        // Update auth method
        settings.authMethod = when {
            useOAuthRadio.isSelected -> com.achaclaude.services.AuthMethod.CLAUDE_AI
            else -> com.achaclaude.services.AuthMethod.API_KEY
        }
        
        settings.apiKey = String(apiKeyField.password)
        settings.selectedModel = modelSelector.selectedItem as String
        settings.autoAcceptDefault = autoAcceptCheckbox.isSelected
        settings.extendedThinkingDefault = extendedThinkingCheckbox.isSelected
        settings.shareFileContext = shareContextCheckbox.isSelected
        settings.shareDiagnostics = shareDiagnosticsCheckbox.isSelected
        settings.state.enableCodeCompletion = enableCodeCompletionCheckbox.isSelected
        settings.fontSize = fontSizeSpinner.value as Int
        settings.showTokenCount = showTokenCountCheckbox.isSelected
        settings.thinkingBudgetTokens = thinkingBudgetField.text.toIntOrNull() ?: 10000
        settings.transcriptionMode = getSelectedTranscriptionMode()

        updateFieldStates()
        updateOAuthStatus()
    }

    override fun reset() {
        loadSettings()
    }

    private fun startOAuthFlow() {
        val project = ProjectManager.getInstance().openProjects.firstOrNull()
        if (project == null) {
            oauthStatusLabel.icon = AllIcons.General.Error
            oauthStatusLabel.text = "Open a project to authenticate"
            oauthStatusLabel.foreground = JBColor.RED
            return
        }

        oauthStatusLabel.icon = AllIcons.Process.Step_1
        oauthStatusLabel.text = "Starting OAuth flow..."
        oauthStatusLabel.foreground = JBColor.GRAY
        oauthLoginButton.isEnabled = false

        // Run OAuth flow in background
        object : SwingWorker<com.achaclaude.services.OAuthTokens, Void>() {
            override fun doInBackground(): com.achaclaude.services.OAuthTokens {
                val authService = com.achaclaude.services.ClaudeAiAuthService.getInstance(project)
                val result = kotlinx.coroutines.runBlocking {
                    authService.startAuthFlow()
                }
                return result.getOrThrow()
            }

            override fun done() {
                oauthLoginButton.isEnabled = true
                try {
                    val tokens = get()
                    // Store tokens
                    settings.oauthAccessToken = tokens.accessToken
                    settings.oauthRefreshToken = tokens.refreshToken
                    settings.oauthTokenExpiresAt = System.currentTimeMillis() + (tokens.expiresIn * 1000L)
                    settings.authMethod = com.achaclaude.services.AuthMethod.CLAUDE_AI
                    useOAuthRadio.isSelected = true
                    
                    updateOAuthStatus()
                    updateFieldStates()
                } catch (e: Exception) {
                    oauthStatusLabel.icon = AllIcons.General.Error
                    oauthStatusLabel.text = "OAuth failed: ${e.message?.take(50) ?: "Unknown error"}"
                    oauthStatusLabel.foreground = JBColor.RED
                }
            }
        }.execute()
    }

    private fun logoutOAuth() {
        settings.oauthAccessToken = ""
        settings.oauthRefreshToken = ""
        settings.oauthTokenExpiresAt = 0
        settings.authMethod = com.achaclaude.services.AuthMethod.API_KEY
        useApiKeyRadio.isSelected = true
        updateOAuthStatus()
        updateFieldStates()
    }

    private fun createTranscriptionPanel(): JPanel {
        return JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            isOpaque = false

            // Configure combo box
            transcriptionModeCombo.apply {
                renderer = object : DefaultListCellRenderer() {
                    override fun getListCellRendererComponent(
                        list: JList<*>?, value: Any?, index: Int, isSelected: Boolean, cellHasFocus: Boolean
                    ): java.awt.Component {
                        super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
                        text = (value as? Pair<*, *>)?.first?.toString() ?: value.toString()
                        return this
                    }
                }
                addActionListener { updateTranscriptionInfo() }
            }

            val comboRow = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
                isOpaque = false
                add(transcriptionModeCombo)
            }
            add(comboRow)

            transcriptionInfoLabel.apply {
                font = font.deriveFont(11f)
                foreground = JBColor.GRAY
                border = JBUI.Borders.empty(4, 0, 0, 0)
            }
            add(transcriptionInfoLabel)
        }
    }

    private fun updateTranscriptionInfo() {
        val selected = (transcriptionModeCombo.selectedItem as? Pair<*, *>)?.second as? TranscriptionMode
        val os = System.getProperty("os.name").lowercase()

        transcriptionInfoLabel.text = when (selected) {
            TranscriptionMode.OS_NATIVE -> when {
                os.contains("mac") -> "Uses macOS Speech Recognition (free, requires 'say' command)"
                os.contains("windows") -> "Uses Windows Speech Recognition (free, built-in)"
                else -> "Uses system speech recognition if available"
            }
            TranscriptionMode.WHISPER -> "Requires Whisper: pip install openai-whisper"
            null -> ""
        }
    }

    private fun updateOAuthStatus() {
        if (settings.oauthAccessToken.isNotBlank()) {
            if (settings.isOAuthTokenValid()) {
                oauthStatusLabel.icon = AllIcons.General.InspectionsOK
                oauthStatusLabel.text = "Authenticated with Claude.ai"
                oauthStatusLabel.foreground = JBColor.namedColor("Label.successForeground", JBColor(0x2E7D32, 0x6BBF6B))
                oauthLogoutButton.isEnabled = true
            } else {
                oauthStatusLabel.icon = AllIcons.General.Warning
                oauthStatusLabel.text = "Token expired. Please login again."
                oauthStatusLabel.foreground = JBColor.namedColor("Label.warningForeground", JBColor(0xF57C00, 0xFFB74D))
                oauthLogoutButton.isEnabled = true
            }
        } else {
            oauthStatusLabel.icon = AllIcons.General.Information
            oauthStatusLabel.text = "Not authenticated. Click 'Login with Claude.ai' to authenticate."
            oauthStatusLabel.foreground = JBColor.GRAY
            oauthLogoutButton.isEnabled = false
        }
    }
}
