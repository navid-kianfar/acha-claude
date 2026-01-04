package com.achaclaude.settings

import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.AuthMethod
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBPasswordField
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.FormBuilder
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.*

class AchaClaudeSettingsConfigurable : Configurable {

    private var settingsPanel: JPanel? = null

    // Authentication
    private val apiKeyField = JBPasswordField()
    private val useApiKeyRadio = JRadioButton("API Key")
    private val useClaudeAiRadio = JRadioButton("Claude.ai Account (coming soon)")

    // Model
    private val modelSelector = ComboBox(AchaClaudeSettings.AVAILABLE_MODELS.toTypedArray())

    // Behavior
    private val autoAcceptCheckbox = JBCheckBox("Enable auto-accept by default")
    private val extendedThinkingCheckbox = JBCheckBox("Enable extended thinking by default")
    private val shareContextCheckbox = JBCheckBox("Automatically share file context")
    private val shareDiagnosticsCheckbox = JBCheckBox("Share diagnostic errors")

    // Appearance
    private val fontSizeSpinner = JSpinner(SpinnerNumberModel(13, 10, 24, 1))
    private val showTokenCountCheckbox = JBCheckBox("Show token count")

    // Thinking
    private val thinkingBudgetField = JBTextField()

    private val settings = AchaClaudeSettings.getInstance()

    override fun getDisplayName(): String = "AchaClaude"

    override fun createComponent(): JComponent {
        // Auth method radio buttons
        val authGroup = ButtonGroup()
        authGroup.add(useApiKeyRadio)
        authGroup.add(useClaudeAiRadio)
        useClaudeAiRadio.isEnabled = false // Not yet implemented

        val authPanel = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            add(useApiKeyRadio)
            add(Box.createHorizontalStrut(16))
            add(useClaudeAiRadio)
        }

        // API Key section
        val apiKeyPanel = JPanel(BorderLayout(8, 0)).apply {
            add(apiKeyField, BorderLayout.CENTER)
            add(JBLabel("Get your API key from console.anthropic.com").apply {
                foreground = JBColor.GRAY
            }, BorderLayout.SOUTH)
        }

        settingsPanel = FormBuilder.createFormBuilder()
            .addLabeledComponent(JBLabel("Authentication Method:"), authPanel, 1, false)
            .addLabeledComponent(JBLabel("API Key:"), apiKeyPanel, 1, false)
            .addSeparator()
            .addLabeledComponent(JBLabel("Model:"), modelSelector, 1, false)
            .addSeparator()
            .addComponent(JBLabel("Behavior").apply {
                font = font.deriveFont(java.awt.Font.BOLD, 14f)
                border = JBUI.Borders.emptyTop(8)
            })
            .addComponent(autoAcceptCheckbox)
            .addComponent(extendedThinkingCheckbox)
            .addComponent(shareContextCheckbox)
            .addComponent(shareDiagnosticsCheckbox)
            .addLabeledComponent(JBLabel("Thinking budget (tokens):"), thinkingBudgetField, 1, false)
            .addSeparator()
            .addComponent(JBLabel("Appearance").apply {
                font = font.deriveFont(java.awt.Font.BOLD, 14f)
                border = JBUI.Borders.emptyTop(8)
            })
            .addLabeledComponent(JBLabel("Font size:"), fontSizeSpinner, 1, false)
            .addComponent(showTokenCountCheckbox)
            .addComponentFillVertically(JPanel(), 0)
            .panel

        loadSettings()

        return settingsPanel!!
    }

    private fun loadSettings() {
        when (settings.authMethod) {
            AuthMethod.API_KEY -> useApiKeyRadio.isSelected = true
            AuthMethod.CLAUDE_AI -> useClaudeAiRadio.isSelected = true
        }

        apiKeyField.text = settings.apiKey
        modelSelector.selectedItem = settings.selectedModel
        autoAcceptCheckbox.isSelected = settings.autoAcceptDefault
        extendedThinkingCheckbox.isSelected = settings.extendedThinkingDefault
        shareContextCheckbox.isSelected = settings.shareFileContext
        shareDiagnosticsCheckbox.isSelected = settings.shareDiagnostics
        fontSizeSpinner.value = settings.fontSize
        showTokenCountCheckbox.isSelected = settings.showTokenCount
        thinkingBudgetField.text = settings.thinkingBudgetTokens.toString()
    }

    override fun isModified(): Boolean {
        return apiKeyField.text != settings.apiKey ||
                modelSelector.selectedItem != settings.selectedModel ||
                autoAcceptCheckbox.isSelected != settings.autoAcceptDefault ||
                extendedThinkingCheckbox.isSelected != settings.extendedThinkingDefault ||
                shareContextCheckbox.isSelected != settings.shareFileContext ||
                shareDiagnosticsCheckbox.isSelected != settings.shareDiagnostics ||
                fontSizeSpinner.value != settings.fontSize ||
                showTokenCountCheckbox.isSelected != settings.showTokenCount ||
                thinkingBudgetField.text != settings.thinkingBudgetTokens.toString() ||
                (useApiKeyRadio.isSelected && settings.authMethod != AuthMethod.API_KEY) ||
                (useClaudeAiRadio.isSelected && settings.authMethod != AuthMethod.CLAUDE_AI)
    }

    override fun apply() {
        settings.authMethod = if (useApiKeyRadio.isSelected) AuthMethod.API_KEY else AuthMethod.CLAUDE_AI
        settings.apiKey = String(apiKeyField.password)
        settings.selectedModel = modelSelector.selectedItem as String
        settings.autoAcceptDefault = autoAcceptCheckbox.isSelected
        settings.extendedThinkingDefault = extendedThinkingCheckbox.isSelected
        settings.shareFileContext = shareContextCheckbox.isSelected
        settings.shareDiagnostics = shareDiagnosticsCheckbox.isSelected
        settings.fontSize = fontSizeSpinner.value as Int
        settings.showTokenCount = showTokenCountCheckbox.isSelected
        settings.thinkingBudgetTokens = thinkingBudgetField.text.toIntOrNull() ?: 10000
    }

    override fun reset() {
        loadSettings()
    }
}
