package com.achaclaude.ui.toolwindow

import com.achaclaude.models.Conversation
import com.achaclaude.models.Message
import com.achaclaude.models.MessageRole
import com.achaclaude.services.*
import com.achaclaude.ui.components.ChatInputPanel
import com.achaclaude.ui.components.MessageListPanel
import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseListPopupStep
import com.intellij.ui.JBColor
import com.intellij.ui.SearchTextField
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.*
import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.text.SimpleDateFormat
import java.util.*
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

class ClaudeMainPanel(
    private val project: Project,
    private var conversation: Conversation
) : JPanel(BorderLayout()), Disposable {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val settings = AchaClaudeSettings.getInstance()
    private val conversationService = ConversationService.getInstance(project)
    private val apiService = ClaudeApiService.getInstance(project)
    private val cliService = ClaudeCliService.getInstance(project)
    private val fileContextService = FileContextService.getInstance(project)

    private val messageListPanel: MessageListPanel
    private val chatInputPanel: ChatInputPanel

    // Header dropdown for conversation history
    private val chatTitleButton = JButton().apply {
        isBorderPainted = false
        isContentAreaFilled = false
        isFocusPainted = false
        horizontalAlignment = SwingConstants.LEFT
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
    }

    val conversationId: String get() = conversation.id

    // Header dropdown for conversation history


    // Mode indicator with status icon
    private val modeLabel = JLabel().apply {
        font = font.deriveFont(11f)
        border = JBUI.Borders.empty(0, 4)
    }

    // Token/context usage display
    private val contextUsageLabel = JLabel().apply {
        font = font.deriveFont(10f)
        foreground = JBColor.GRAY
        border = JBUI.Borders.empty(0, 8)
    }

    private lateinit var conversationListener: ConversationService.ConversationListener

    // Track context usage
    private var currentContextTokens = 0
    private var maxContextTokens = 200000 // Claude's context window

    private var isProcessing = false
    private var currentJob: Job? = null
    
    init {
        border = JBUI.Borders.empty()
        background = JBColor.background()

        // Initialize message list with callbacks
        messageListPanel = MessageListPanel(
            project = project,
            onRetry = { retryLastMessage() },
            onFeedback = { positive -> handleFeedback(positive) },
            onUndo = { message -> undoChanges(message) }
        )

        chatInputPanel = ChatInputPanel(project, onModelChange = { model ->
            val modelId = when (model) {
                "Sonnet" -> "claude-sonnet-4-5-20250929"
                "Opus" -> "claude-3-5-opus-20241022"
                "Haiku" -> "claude-3-5-haiku-20241022"
                else -> "claude-sonnet-4-5-20250929"
            }
            settings.selectedModel = modelId
        }) { message ->
            sendMessage(message)
        }
        chatInputPanel.onStop = { stopGeneration() }

        // Setup chat title button click to show history dropdown
        chatTitleButton.addActionListener { showConversationHistoryDropdown() }

        conversationListener = object : ConversationService.ConversationListener {
            override fun onMessageAdded(conversation: com.achaclaude.models.Conversation, message: com.achaclaude.models.Message) {
                if (conversation.id == this@ClaudeMainPanel.conversation.id) {
                    ApplicationManager.getApplication().invokeLater {
                        messageListPanel.addMessage(message)
                        syncContextUsage()
                    }
                }
            }

            override fun onConversationCleared(conversation: com.achaclaude.models.Conversation) {
                if (conversation.id == this@ClaudeMainPanel.conversation.id) {
                    ApplicationManager.getApplication().invokeLater {
                        messageListPanel.clearMessages()
                        syncContextUsage()
                    }
                }
            }
        }
        
        setupUI()
        setupListeners()
        loadConversation()
        syncModelComboBox()
        syncContextUsage()

        // Update mode indicator asynchronously to avoid blocking EDT
        updateModeIndicatorAsync()
    }

    private fun syncContextUsage() {
        val totalChars = conversation.messages.sumOf { it.content.length } + 
                (if (settings.shareFileContext) fileContextService.buildContextPrompt().length else 0)
        
        // Rough estimate: 4 chars per token
        currentContextTokens = totalChars / 4
        
        ApplicationManager.getApplication().invokeLater {
            chatInputPanel.updateContextUsage(currentContextTokens, maxContextTokens)
        }
    }

    private fun setupUI() {
        // Full-width main panel without sidebar
        val mainContent = JPanel(BorderLayout()).apply {
            isOpaque = false
            background = JBColor.background()

            // Modern header with chat title dropdown
            add(createHeader(), BorderLayout.NORTH)

            // Message list in scroll pane
            val scrollPane = JBScrollPane(
                messageListPanel,
                ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
            ).apply {
                border = JBUI.Borders.empty()
            }
            add(scrollPane, BorderLayout.CENTER)

            // Bottom area with controls and input
            add(createBottomPanel(), BorderLayout.SOUTH)
        }

        add(mainContent, BorderLayout.CENTER)
        updateChatTitleButton()
    }

    private fun createHeader(): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = true
            // Use a very subtle, clean border and background
            border = JBUI.Borders.customLine(JBColor.border(), 0, 0, 1, 0)
            background = JBColor.namedColor("Editor.background", JBColor.background())

            // Left: Chat title dropdown and new chat
            val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                isOpaque = false
                
                // New chat button
                add(createIconButton(AllIcons.General.Add, "New Chat (Cmd+N)") {
                    createNewConversation()
                })

                // Chat title dropdown
                add(chatTitleButton.apply {
                    icon = AllIcons.General.ChevronDown
                    iconTextGap = 4
                    horizontalTextPosition = SwingConstants.LEADING
                    font = font.deriveFont(Font.BOLD, 12f)
                })

                // Close chat button (Trash)
                add(createIconButton(AllIcons.Actions.Close, "Close Chat Tab") {
                    deleteCurrentConversation()
                })
            }

            // Right: Mode indicator, clear, and settings
            val rightPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                isOpaque = false

                // Mode indicator with icon
                add(modeLabel)

                add(createIconButton(AllIcons.Actions.GC, "Clear Chat") {
                    clearCurrentConversation()
                })

                add(createIconButton(AllIcons.General.Settings, "Settings") {
                    showSettings()
                })
            }

            add(leftPanel, BorderLayout.WEST)
            add(rightPanel, BorderLayout.EAST)
        }
    }

    private fun createBottomPanel(): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            add(chatInputPanel, BorderLayout.CENTER)
        }
    }

    private fun createIconButton(icon: Icon, tooltip: String, action: () -> Unit): JButton {
        return JButton(icon).apply {
            toolTipText = tooltip
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            preferredSize = JBUI.size(24, 24)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { action() }
        }
    }

    private fun syncModelComboBox() {
        chatInputPanel.setSelectedModel(settings.selectedModel)
    }

    /**
     * Async version that checks CLI status in background to avoid blocking EDT
     */
    private fun updateModeIndicatorAsync() {
        // Show loading state first
        modeLabel.icon = null
        modeLabel.text = "..."
        modeLabel.foreground = JBColor.GRAY
        modeLabel.toolTipText = "Checking configuration..."

        scope.launch(Dispatchers.IO) {
            val useApi = settings.apiKey.isNotBlank()
            val useCliMode = settings.state.useCliMode
            val cliAvailable = cliService.isCliAvailable()
            val cliLoggedIn = if (cliAvailable && useCliMode) cliService.isCliLoggedIn() else false

            withContext(Dispatchers.Main) {
                updateModeIndicatorUI(useApi, useCliMode, cliAvailable, cliLoggedIn)
            }
        }

        // Update context usage (this is fast, no IO)
        updateContextUsage()
    }

    /**
     * Updates the mode indicator UI - must be called on EDT
     */
    private fun updateModeIndicatorUI(useApi: Boolean, useCliMode: Boolean, cliAvailable: Boolean, cliLoggedIn: Boolean) {
        when {
            useCliMode && cliAvailable -> {
                if (cliLoggedIn) {
                    modeLabel.icon = AllIcons.General.InspectionsOK
                    modeLabel.text = "CLI"
                    modeLabel.foreground = JBColor.namedColor("Label.successForeground", JBColor(0x2E7D32, 0x6BBF6B))
                    modeLabel.toolTipText = "Using Claude CLI (logged in)"
                } else {
                    modeLabel.icon = AllIcons.General.Warning
                    modeLabel.text = "CLI"
                    modeLabel.foreground = JBColor.namedColor("Label.warningForeground", JBColor(0xF57C00, 0xFFB74D))
                    modeLabel.toolTipText = "CLI found but not logged in. Run 'claude login'"
                }
            }
            useCliMode && !cliAvailable -> {
                modeLabel.icon = AllIcons.General.Error
                modeLabel.text = "No CLI"
                modeLabel.foreground = JBColor.RED
                modeLabel.toolTipText = "CLI mode enabled but CLI not found. Install from claude.com/claude-code"
            }
            useApi -> {
                modeLabel.icon = AllIcons.General.InspectionsOK
                modeLabel.text = "API"
                modeLabel.foreground = JBColor.namedColor("Label.successForeground", JBColor(0x2E7D32, 0x6BBF6B))
                modeLabel.toolTipText = "Using API key"
            }
            cliAvailable -> {
                modeLabel.icon = AllIcons.General.InspectionsOK
                modeLabel.text = "CLI"
                modeLabel.foreground = JBColor.namedColor("Label.infoForeground", JBColor(0x1976D2, 0x6BB3F8))
                modeLabel.toolTipText = "Using Claude CLI"
            }
            else -> {
                modeLabel.icon = AllIcons.General.Warning
                modeLabel.text = "Setup"
                modeLabel.foreground = JBColor.namedColor("Label.warningForeground", JBColor(0xF57C00, 0xFFB74D))
                modeLabel.toolTipText = "Click Settings to configure API key or CLI"
            }
        }
    }

    private fun updateContextUsage() {
        if (!settings.showTokenCount) {
            contextUsageLabel.isVisible = false
            return
        }

        contextUsageLabel.isVisible = true

        // Estimate tokens from conversation
        val totalChars = conversation.messages.sumOf { it.content.length }
        currentContextTokens = (totalChars / 4) // Rough estimate: ~4 chars per token

        val percentage = (currentContextTokens.toDouble() / maxContextTokens * 100).toInt()
        val usedK = currentContextTokens / 1000
        val maxK = maxContextTokens / 1000

        contextUsageLabel.text = "${usedK}K / ${maxK}K tokens ($percentage%)"

        // Color based on usage
        contextUsageLabel.foreground = when {
            percentage > 80 -> JBColor.namedColor("Label.errorForeground", JBColor.RED)
            percentage > 60 -> JBColor.namedColor("Label.warningForeground", JBColor(0xF57C00, 0xFFB74D))
            else -> JBColor.GRAY
        }
    }

    private fun setupListeners() {
        conversationService.addListener(conversationListener)
    }

    private fun loadConversation() {
        messageListPanel.clearMessages()
        conversation.messages.forEach { message ->
            messageListPanel.addMessage(message)
        }
        syncContextUsage() // Added this line based on the instruction
        updateChatTitleButton()
    }

    private fun switchToConversation(newConversation: Conversation) {
        conversation = newConversation
        conversationService.setCurrentConversation(newConversation)
        loadConversation()
    }

    private fun createNewConversation() {
        conversation = conversationService.createConversation()
        loadConversation()
    }

    private fun deleteConversation(conv: Conversation) {
        conversationService.deleteConversation(conv.id)
        // If deleted conversation was current, switch to another
        if (conversation.id == conv.id) {
            val remaining = conversationService.getAllConversations()
            conversation = remaining.firstOrNull() ?: conversationService.createConversation()
            loadConversation()
        }
    }

    private fun updateChatTitleButton() {
        val title = if (conversation.title == "New Conversation" || conversation.title.isEmpty()) {
            conversation.generateTitle()
        } else {
            conversation.title
        }
        
        chatTitleButton.text = title
        chatTitleButton.toolTipText = "Click to switch chats ($title)"
    }

    private fun showConversationHistoryDropdown() {
        val conversations = conversationService.getAllConversations()
            .sortedByDescending { it.updatedAt }
            .filter { it.messages.isNotEmpty() || it.id == conversation.id }

        if (conversations.isEmpty()) return

        // Create popup panel with search and list
        val popupPanel = JPanel(BorderLayout()).apply {
            preferredSize = Dimension(350, 400)
            border = JBUI.Borders.empty()
        }

        // Search field at top with proper padding
        val searchField = SearchTextField(false).apply {
            textEditor.emptyText.text = "Search conversations..."
            textEditor.border = JBUI.Borders.empty(8, 10)
        }
        val searchWrapper = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8, 8, 4, 8)
            isOpaque = false
            add(searchField, BorderLayout.CENTER)
        }
        popupPanel.add(searchWrapper, BorderLayout.NORTH)

        // List model and list
        val listModel = DefaultListModel<Conversation>()
        conversations.forEach { listModel.addElement(it) }

        val conversationList = JBList(listModel).apply {
            cellRenderer = ConversationListCellRenderer()
            selectionMode = ListSelectionModel.SINGLE_SELECTION
            background = JBColor.namedColor("PopupMenu.background", JBColor.background())
            
            // Enable hover selection
            com.intellij.ui.ScrollingUtil.installActions(this)
            val mouseAdapter = object : MouseAdapter() {
                override fun mouseMoved(e: MouseEvent) {
                    val index = locationToIndex(e.point)
                    if (index != -1 && index < model.size) {
                        selectedIndex = index
                    }
                }
            }
            addMouseMotionListener(mouseAdapter)
            addMouseListener(mouseAdapter)
        }

        // Filter on search
        searchField.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = filter()
            override fun removeUpdate(e: DocumentEvent?) = filter()
            override fun changedUpdate(e: DocumentEvent?) = filter()

            fun filter() {
                val query = searchField.text.lowercase()
                listModel.clear()
                conversations.filter { conv ->
                    query.isEmpty() ||
                    conv.title.lowercase().contains(query) ||
                    conv.messages.any { it.content.lowercase().contains(query) }
                }.forEach { listModel.addElement(it) }
            }
        })

        val scrollPane = JBScrollPane(conversationList).apply {
            border = JBUI.Borders.empty()
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        }
        popupPanel.add(scrollPane, BorderLayout.CENTER)

        // Create and show popup
        val popup = JBPopupFactory.getInstance()
            .createComponentPopupBuilder(popupPanel, searchField.textEditor)
            .setTitle("Conversations")
            .setMovable(true)
            .setResizable(true)
            .setRequestFocus(true)
            .setCancelOnClickOutside(true)
            .setCancelOnOtherWindowOpen(true)
            .createPopup()

        // Handle selection
        conversationList.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount == 1) {
                    val index = conversationList.locationToIndex(e.point)
                    if (index != -1) {
                        val cellBounds = conversationList.getCellBounds(index, index)
                        
                        // Check if click is on delete button (right side)
                        val deleteButtonX = cellBounds.x + cellBounds.width - 30
                        if (e.x > deleteButtonX) {
                            val selected = listModel.getElementAt(index)
                            popup.cancel()
                            deleteConversation(selected)
                            return
                        }
                        
                        // Otherwise open in new tab
                        val selected = listModel.getElementAt(index)
                        popup.cancel()
                        openConversationInTab(selected)
                    }
                }
            }
        })

        popup.showUnderneathOf(chatTitleButton)
    }

    private fun openConversationInTab(conv: Conversation) {
        val toolWindow = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
            .getToolWindow("AchaClaude") ?: return
        
        ClaudeToolWindowFactory.addChatTab(project, toolWindow, conv, true)
    }
    /**
     * Custom cell renderer for conversation list in dropdown
     */
    private inner class ConversationListCellRenderer : ListCellRenderer<Conversation> {
        override fun getListCellRendererComponent(
            list: JList<out Conversation>,
            value: Conversation,
            index: Int,
            isSelected: Boolean,
            cellHasFocus: Boolean
        ): Component {
            return JPanel(BorderLayout()).apply {
                isOpaque = true
                border = JBUI.Borders.empty(8, 12)

                val selectedBg = JBColor.namedColor("List.selectionBackground", JBColor(0xE3F2FD, 0x2D4F67))
                val hoverBg = JBColor.namedColor("List.hoverBackground", Color(0, 0, 0, 10))
                
                background = when {
                    value.id == conversation.id -> selectedBg
                    isSelected -> JBColor.namedColor("List.selectionInactiveBackground", JBColor(0xF5F5F5, 0x3B3B3B))
                    else -> JBColor.namedColor("PopupMenu.background", JBColor.background())
                }

                // Left side: Text
                val displayTitle = if (value.title == "New Conversation") value.generateTitle() else value.title
                val titleLabel = JLabel(displayTitle).apply {
                    font = font.deriveFont(if (value.id == conversation.id) Font.BOLD else Font.PLAIN, 12f)
                    foreground = JBColor.foreground()
                }

                val dateFormat = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
                val subtitle = "${value.messages.size} msgs • ${dateFormat.format(Date(value.updatedAt))}"
                val subtitleLabel = JLabel(subtitle).apply {
                    font = font.deriveFont(10f)
                    foreground = JBColor.GRAY
                }

                val textPanel = JPanel().apply {
                    isOpaque = false
                    layout = BoxLayout(this, BoxLayout.Y_AXIS)
                    add(titleLabel)
                    add(Box.createVerticalStrut(2))
                    add(subtitleLabel)
                }
                add(textPanel, BorderLayout.CENTER)

                // Right side: Delete button (only show when selected/hovered)
                if (isSelected) {
                    val deleteIcon = JLabel(AllIcons.Actions.GC).apply {
                        toolTipText = "Delete conversation"
                        horizontalAlignment = SwingConstants.RIGHT
                        border = JBUI.Borders.emptyLeft(8)
                    }
                    add(deleteIcon, BorderLayout.EAST)
                }

                // Current conversation indicator (always show if it's the current conversation)
                if (value.id == conversation.id) {
                    val indicator = JLabel(AllIcons.Actions.Checked).apply {
                        border = JBUI.Borders.emptyRight(8)
                    }
                    add(indicator, BorderLayout.WEST)
                }
            }
        }
    }

    private fun clearCurrentConversation() {
        conversationService.clearCurrentConversation()
        messageListPanel.clearMessages()
        updateChatTitleButton()
    }

    private fun sendMessage(content: String) {
        if (content.isBlank() || isProcessing) return

        isProcessing = true
        chatInputPanel.setProcessing(true)

        // Add user message
        val userMessage = Message(
            role = MessageRole.USER,
            content = content,
            fileReferences = emptyList()
        )
        conversationService.addMessage(conversation.id, userMessage)

        // Show typing indicator
        messageListPanel.showTypingIndicator()

        currentJob = scope.launch {
            try {
                val useCliMode = settings.state.useCliMode
                val useApi = settings.apiKey.isNotBlank() && !useCliMode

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

                val result = if (useApi) {
                    // Use API
                    apiService.sendMessage(
                        messages = conversation.messages,
                        systemPrompt = systemPrompt,
                        extendedThinking = settings.extendedThinkingDefault
                    ) { event ->
                        ApplicationManager.getApplication().invokeLater {
                            event.delta?.text?.let { text ->
                                messageListPanel.appendToLastMessage(text)
                            }
                            event.delta?.thinking?.let { thinking ->
                                messageListPanel.appendThinkingToLastMessage(thinking)
                            }
                        }
                    }
                } else {
                    // Use CLI
                    cliService.sendMessageInConversation(
                        messages = conversation.messages,
                        systemPrompt = systemPrompt
                    ) { text ->
                        ApplicationManager.getApplication().invokeLater {
                            messageListPanel.appendToLastMessage(text)
                        }
                    }
                }

                result.fold(
                    onSuccess = { response ->
                        ApplicationManager.getApplication().invokeLater {
                            messageListPanel.hideTypingIndicator()
                            conversationService.addMessage(conversation.id, response)
                            syncContextUsage()
                            // Ensure processing state is reset
                            isProcessing = false
                            currentJob = null
                            chatInputPanel.setProcessing(false)
                        }
                    },
                    onFailure = { error ->
                        ApplicationManager.getApplication().invokeLater {
                            messageListPanel.hideTypingIndicator()
                            showError(error.message ?: "Unknown error occurred")
                            // Ensure processing state is reset
                            isProcessing = false
                            currentJob = null
                            chatInputPanel.setProcessing(false)
                        }
                    }
                )
            } catch (e: CancellationException) {
                ApplicationManager.getApplication().invokeLater {
                    messageListPanel.hideTypingIndicator()
                    messageListPanel.addMessage(Message(
                        role = MessageRole.ASSISTANT,
                        content = "*Generation stopped*"
                    ))
                    // Ensure processing state is reset
                    isProcessing = false
                    currentJob = null
                    chatInputPanel.setProcessing(false)
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    messageListPanel.hideTypingIndicator()
                    showError(e.message ?: "Unknown error occurred")
                    // Ensure processing state is reset
                    isProcessing = false
                    currentJob = null
                    chatInputPanel.setProcessing(false)
                }
            }
        }
    }

    private fun stopGeneration() {
        currentJob?.cancel()
        cliService.stopCurrentProcess()
        isProcessing = false
        chatInputPanel.setProcessing(false)
    }

    private fun showError(message: String) {
        val errorMessage = Message(
            role = MessageRole.ASSISTANT,
            content = "**Error:** $message"
        )
        messageListPanel.addMessage(errorMessage)
    }

    private fun retryLastMessage() {
        // Find last user message and resend
        val lastUserMessage = conversation.messages.lastOrNull { it.role == MessageRole.USER }
        if (lastUserMessage != null && !isProcessing) {
            // Remove the last assistant message if it exists
            val messages = conversation.messages.toMutableList()
            if (messages.lastOrNull()?.role == MessageRole.ASSISTANT) {
                messages.removeAt(messages.size - 1)
            }
            // Resend the last user message
            sendMessage(lastUserMessage.content)
        }
    }

    private fun undoChanges(message: Message) {
        if (isProcessing) return

        val confirm = JOptionPane.showConfirmDialog(
            this,
            "Are you sure you want to undo changes made after this point?",
            "Undo Changes",
            JOptionPane.YES_NO_OPTION,
            JOptionPane.WARNING_MESSAGE
        )

        if (confirm == JOptionPane.YES_OPTION) {
            isProcessing = true
            chatInputPanel.setProcessing(true)
            messageListPanel.showTypingIndicator()

            scope.launch {
                try {
                    val result = cliService.executeUndo()
                    ApplicationManager.getApplication().invokeLater {
                        messageListPanel.hideTypingIndicator()
                        if (result.isSuccess) {
                            showError("Undo successful")
                        } else {
                            showError("Undo failed: ${result.exceptionOrNull()?.message}")
                        }
                        isProcessing = false
                        chatInputPanel.setProcessing(false)
                    }
                } catch (e: Exception) {
                    ApplicationManager.getApplication().invokeLater {
                        messageListPanel.hideTypingIndicator()
                        showError("Undo error: ${e.message}")
                        isProcessing = false
                        chatInputPanel.setProcessing(false)
                    }
                }
            }
        }
    }

    private fun deleteCurrentConversation() {
        val confirm = JOptionPane.showConfirmDialog(
            this,
            "Are you sure you want to delete this conversation?",
            "Delete Conversation",
            JOptionPane.YES_NO_OPTION,
            JOptionPane.WARNING_MESSAGE
        )

        if (confirm == JOptionPane.YES_OPTION) {
            val toDelete = conversation
            // If it's the last one, we just clear it
            if (conversationService.getAllConversations().size <= 1) {
                clearCurrentConversation()
            } else {
                // Otherwise delete and switch
                conversationService.deleteConversation(toDelete.id)
                val next = conversationService.getAllConversations().first()
                switchToConversation(next)
            }
        }
    }

    private fun handleFeedback(positive: Boolean) {
        // Could send feedback to analytics or store locally
        // For now, just show a notification
        val feedback = if (positive) "Thanks for the positive feedback!" else "Sorry the response wasn't helpful."
        ApplicationManager.getApplication().invokeLater {
            com.intellij.notification.NotificationGroupManager.getInstance()
                .getNotificationGroup("AchaClaude")
                .createNotification(
                    "Feedback",
                    feedback,
                    com.intellij.notification.NotificationType.INFORMATION
                )
                .notify(project)
        }
    }

    private fun showSettings() {
        com.intellij.openapi.options.ShowSettingsUtil.getInstance()
            .showSettingsDialog(project, "AchaClaude")
    }

    override fun dispose() {
        currentJob?.cancel()
        scope.cancel()
        conversationService.removeListener(conversationListener)
    }
}
