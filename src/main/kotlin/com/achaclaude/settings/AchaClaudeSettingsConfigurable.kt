package com.achaclaude.settings

import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.ClaudeCliService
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

    // Authentication
    private val apiKeyField = JBPasswordField()
    private val apiKeyStatusLabel = JBLabel()
    private val validateApiKeyButton = JButton("Validate")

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

        // Check CLI availability
        updateCliStatus()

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

        settingsPanel = FormBuilder.createFormBuilder()
            .addComponent(JBLabel("Connection Mode").apply {
                font = font.deriveFont(Font.BOLD, 14f)
                border = JBUI.Borders.emptyBottom(4)
            })
            .addComponent(cliPanel)
            .addSeparator()
            .addComponent(JBLabel("API Key (alternative to CLI)").apply {
                font = font.deriveFont(Font.BOLD, 14f)
                border = JBUI.Borders.emptyTop(8)
            })
            .addComponent(apiKeyPanel)
            .addComponent(apiKeyHint)
            .addSeparator()
            .addLabeledComponent(JBLabel("Model:"), modelSelector, 1, false)
            .addSeparator()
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
        apiKeyField.isEnabled = !useCliMode
        validateApiKeyButton.isEnabled = !useCliMode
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
        apiKeyField.text = settings.apiKey
        apiKeyField.isEnabled = !settings.state.useCliMode

        modelSelector.selectedItem = settings.selectedModel
        autoAcceptCheckbox.isSelected = settings.autoAcceptDefault
        extendedThinkingCheckbox.isSelected = settings.extendedThinkingDefault
        shareContextCheckbox.isSelected = settings.shareFileContext
        shareDiagnosticsCheckbox.isSelected = settings.shareDiagnostics
        enableCodeCompletionCheckbox.isSelected = settings.state.enableCodeCompletion
        fontSizeSpinner.value = settings.fontSize
        showTokenCountCheckbox.isSelected = settings.showTokenCount
        thinkingBudgetField.text = settings.thinkingBudgetTokens.toString()
    }

    override fun isModified(): Boolean {
        return useCliModeCheckbox.isSelected != settings.state.useCliMode ||
                String(apiKeyField.password) != settings.apiKey ||
                modelSelector.selectedItem != settings.selectedModel ||
                autoAcceptCheckbox.isSelected != settings.autoAcceptDefault ||
                extendedThinkingCheckbox.isSelected != settings.extendedThinkingDefault ||
                shareContextCheckbox.isSelected != settings.shareFileContext ||
                shareDiagnosticsCheckbox.isSelected != settings.shareDiagnostics ||
                enableCodeCompletionCheckbox.isSelected != settings.state.enableCodeCompletion ||
                fontSizeSpinner.value != settings.fontSize ||
                showTokenCountCheckbox.isSelected != settings.showTokenCount ||
                thinkingBudgetField.text != settings.thinkingBudgetTokens.toString()
    }

    override fun apply() {
        settings.state.useCliMode = useCliModeCheckbox.isSelected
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
    }

    override fun reset() {
        loadSettings()
    }
}
