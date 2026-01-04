package com.achaclaude.ui.toolwindow

import com.achaclaude.models.Conversation
import com.achaclaude.models.Message
import com.achaclaude.models.MessageRole
import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.ClaudeApiService
import com.achaclaude.services.ConversationService
import com.achaclaude.services.FileContextService
import com.achaclaude.ui.components.ChatInputPanel
import com.achaclaude.ui.components.MessageListPanel
import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.*
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.*

class ClaudeMainPanel(
    private val project: Project,
    private var conversation: Conversation
) : JPanel(BorderLayout()), Disposable {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val settings = AchaClaudeSettings.getInstance()
    private val conversationService = ConversationService.getInstance(project)
    private val apiService = ClaudeApiService.getInstance(project)
    private val fileContextService = FileContextService.getInstance(project)

    private val messageListPanel = MessageListPanel(project)
    private val chatInputPanel: ChatInputPanel

    private val modelComboBox = ComboBox(AchaClaudeSettings.AVAILABLE_MODELS.toTypedArray())
    private val thinkingToggle = JCheckBox("Thinking", settings.extendedThinkingDefault)
    private val autoAcceptToggle = JCheckBox("Auto", settings.autoAcceptDefault)

    private var isProcessing = false

    init {
        border = JBUI.Borders.empty()
        background = JBColor.background()

        chatInputPanel = ChatInputPanel(project) { message ->
            sendMessage(message)
        }

        setupUI()
        setupListeners()
        loadConversation()
    }

    private fun setupUI() {
        // Top toolbar
        val toolbar = createToolbar()
        add(toolbar, BorderLayout.NORTH)

        // Message list in scroll pane
        val scrollPane = JBScrollPane(messageListPanel).apply {
            border = JBUI.Borders.empty()
            verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        }
        add(scrollPane, BorderLayout.CENTER)

        // Input panel at bottom
        add(chatInputPanel, BorderLayout.SOUTH)
    }

    private fun createToolbar(): JPanel {
        return JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(4, 8)
            background = JBColor.background()

            // Left side - history and new chat buttons
            val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                isOpaque = false
                add(createIconButton(AllIcons.Vcs.History, "History") {
                    showHistoryDialog()
                })
                add(createIconButton(AllIcons.General.Add, "New Chat") {
                    clearConversation()
                })
                add(createIconButton(AllIcons.Actions.GC, "Clear") {
                    clearConversation()
                })
            }

            // Right side - model selector and toggles
            val rightPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                isOpaque = false

                modelComboBox.selectedItem = settings.selectedModel
                modelComboBox.addActionListener {
                    settings.selectedModel = modelComboBox.selectedItem as String
                }
                add(JLabel("Model:"))
                add(modelComboBox)

                add(Box.createHorizontalStrut(8))
                add(thinkingToggle)
                add(autoAcceptToggle)

                add(createIconButton(AllIcons.General.Settings, "Settings") {
                    showSettings()
                })
            }

            add(leftPanel, BorderLayout.WEST)
            add(rightPanel, BorderLayout.EAST)
        }
    }

    private fun createIconButton(icon: Icon, tooltip: String, action: () -> Unit): JButton {
        return JButton(icon).apply {
            toolTipText = tooltip
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            preferredSize = JBUI.size(24, 24)
            addActionListener { action() }
        }
    }

    private fun setupListeners() {
        conversationService.addListener(object : ConversationService.ConversationListener {
            override fun onMessageAdded(conversation: Conversation, message: Message) {
                if (conversation.id == this@ClaudeMainPanel.conversation.id) {
                    ApplicationManager.getApplication().invokeLater {
                        messageListPanel.addMessage(message)
                    }
                }
            }

            override fun onConversationCleared(conversation: Conversation) {
                if (conversation.id == this@ClaudeMainPanel.conversation.id) {
                    ApplicationManager.getApplication().invokeLater {
                        messageListPanel.clearMessages()
                    }
                }
            }
        })
    }

    private fun loadConversation() {
        messageListPanel.clearMessages()
        conversation.messages.forEach { message ->
            messageListPanel.addMessage(message)
        }
    }

    private fun sendMessage(content: String) {
        if (content.isBlank() || isProcessing) return

        isProcessing = true
        chatInputPanel.setEnabled(false)

        // Add user message
        val userMessage = Message(
            role = MessageRole.USER,
            content = content,
            fileReferences = emptyList() // Could parse @-mentions here
        )
        conversationService.addMessage(conversation.id, userMessage)

        // Show typing indicator
        messageListPanel.showTypingIndicator()

        scope.launch {
            try {
                // Build context
                val contextPrompt = if (settings.shareFileContext) {
                    fileContextService.buildContextPrompt()
                } else null

                val systemPrompt = buildString {
                    append("You are AchaClaude, an AI coding assistant integrated into a JetBrains IDE. ")
                    append("Help the user with their coding tasks. Be concise and helpful. ")
                    append("When suggesting code changes, provide clear diffs or code blocks.")
                    if (contextPrompt != null) {
                        append("\n\nContext:\n$contextPrompt")
                    }
                }

                val result = apiService.sendMessage(
                    messages = conversation.messages,
                    systemPrompt = systemPrompt,
                    extendedThinking = thinkingToggle.isSelected
                ) { event ->
                    // Handle streaming updates
                    ApplicationManager.getApplication().invokeLater {
                        event.delta?.text?.let { text ->
                            messageListPanel.appendToLastMessage(text)
                        }
                        event.delta?.thinking?.let { thinking ->
                            messageListPanel.appendThinkingToLastMessage(thinking)
                        }
                    }
                }

                result.fold(
                    onSuccess = { response ->
                        ApplicationManager.getApplication().invokeLater {
                            messageListPanel.hideTypingIndicator()
                            conversationService.addMessage(conversation.id, response)
                        }
                    },
                    onFailure = { error ->
                        ApplicationManager.getApplication().invokeLater {
                            messageListPanel.hideTypingIndicator()
                            showError(error.message ?: "Unknown error occurred")
                        }
                    }
                )
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    messageListPanel.hideTypingIndicator()
                    showError(e.message ?: "Unknown error occurred")
                }
            } finally {
                isProcessing = false
                ApplicationManager.getApplication().invokeLater {
                    chatInputPanel.setEnabled(true)
                }
            }
        }
    }

    private fun showError(message: String) {
        val errorMessage = Message(
            role = MessageRole.ASSISTANT,
            content = "**Error:** $message"
        )
        messageListPanel.addMessage(errorMessage)
    }

    private fun clearConversation() {
        conversation = conversationService.createConversation()
        messageListPanel.clearMessages()
    }

    private fun showHistoryDialog() {
        // TODO: Implement history dialog
        JOptionPane.showMessageDialog(
            this,
            "History dialog coming soon!",
            "Conversation History",
            JOptionPane.INFORMATION_MESSAGE
        )
    }

    private fun showSettings() {
        // Open IDE settings
        com.intellij.openapi.options.ShowSettingsUtil.getInstance()
            .showSettingsDialog(project, "AchaClaude")
    }

    override fun dispose() {
        scope.cancel()
    }
}
