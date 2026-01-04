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
    private var isStreaming = false  // Track if we're actively streaming a response
    
    init {
        try {
            border = JBUI.Borders.empty()
            background = JBColor.background()

            // Set a minimum size to ensure the panel is visible
            minimumSize = java.awt.Dimension(300, 400)
            preferredSize = java.awt.Dimension(400, 600)

            // Initialize message list with callbacks
            messageListPanel = MessageListPanel(
                project = project,
                onRetry = { retryLastMessage() },
                onFeedback = { positive -> handleFeedback(positive) },
                onUndo = { message -> undoChanges(message) }
            )

            chatInputPanel = ChatInputPanel(
                project = project,
                onModelChange = { model ->
                    val modelId = when (model) {
                        "Sonnet" -> "claude-sonnet-4-5-20250929"
                        "Opus" -> "claude-3-5-opus-20241022"
                        "Haiku" -> "claude-3-5-haiku-20241022"
                        else -> "claude-sonnet-4-5-20250929"
                    }
                    settings.selectedModel = modelId
                },
                onVoiceError = { errorMessage, installCommand ->
                    // Display voice error in message list with copy button for install command
                    showVoiceRecordingError(errorMessage, installCommand)
                },
                onSend = { message ->
                    sendMessage(message)
                }
            )
            chatInputPanel.onStop = { stopGeneration() }

            // Setup chat title button click to show history dropdown
            chatTitleButton.addActionListener { showConversationHistoryDropdown() }

            conversationListener = object : ConversationService.ConversationListener {
                override fun onMessageAdded(conversation: com.achaclaude.models.Conversation, message: com.achaclaude.models.Message) {
                    if (conversation.id == this@ClaudeMainPanel.conversation.id) {
                        ApplicationManager.getApplication().invokeLater {
                            // Don't add assistant messages through listener during streaming -
                            // they are already displayed via the streaming bubble
                            if (message.role == MessageRole.ASSISTANT && isStreaming) {
                                // Just update context usage, message is already shown via streaming
                                syncContextUsage()
                            } else {
                                messageListPanel.addMessage(message)
                                syncContextUsage()
                            }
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

            // Log successful initialization
            com.intellij.openapi.diagnostic.Logger.getInstance(ClaudeMainPanel::class.java)
                .info("ClaudeMainPanel initialized successfully for conversation: ${conversation.id}")
        } catch (e: Exception) {
            com.intellij.openapi.diagnostic.Logger.getInstance(ClaudeMainPanel::class.java)
                .error("Failed to initialize ClaudeMainPanel", e)
            throw e
        }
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

            // Header with chat title and close button
            val headerPanel = JPanel(BorderLayout()).apply {
                isOpaque = true
                background = JBColor.namedColor("ToolWindow.Header.background", JBColor(0xF7F8FA, 0x2B2D30))
                border = JBUI.Borders.compound(
                    JBUI.Borders.customLine(JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground(), 0, 0, 1, 0),
                    JBUI.Borders.empty(4, 8)
                )
                preferredSize = Dimension(0, 32)

                // Left: Chat title button (clickable for history)
                chatTitleButton.apply {
                    font = font.deriveFont(Font.BOLD, 12f)
                    icon = AllIcons.General.ChevronDown
                    horizontalTextPosition = SwingConstants.LEADING
                    iconTextGap = 4
                }
                add(chatTitleButton, BorderLayout.CENTER)

                // Right: Close tab button
                val closeButton = JButton(AllIcons.Actions.Close).apply {
                    toolTipText = "Close this tab"
                    preferredSize = JBUI.size(24, 24)
                    isBorderPainted = false
                    isContentAreaFilled = false
                    isFocusPainted = false
                    cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                    addActionListener { closeCurrentTab() }
                }
                add(closeButton, BorderLayout.EAST)
            }
            add(headerPanel, BorderLayout.NORTH)

            // Message list panel (already has its own scroll pane internally)
            add(messageListPanel, BorderLayout.CENTER)

            // Bottom area with controls and input
            add(chatInputPanel, BorderLayout.SOUTH)
        }

        add(mainContent, BorderLayout.CENTER)
        updateChatTitleButton()
    }

    private fun closeCurrentTab() {
        val toolWindow = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
            .getToolWindow("AchaClaude") ?: return

        val contentToClose = toolWindow.contentManager.contents.find {
            (it.component as? ClaudeMainPanel)?.conversationId == conversation.id
        }

        if (contentToClose != null) {
            toolWindow.contentManager.removeContent(contentToClose, true)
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
            val useCliMode = settings.state.useCliMode
            val cliAvailable = cliService.isCliAvailable()
            val cliLoggedIn = if (cliAvailable && useCliMode) cliService.isCliLoggedIn() else false
            // Only use API if CLI mode is disabled AND API key exists
            val useApi = !useCliMode && settings.apiKey.isNotBlank()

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
        // First, close the tab if it exists
        val toolWindow = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
            .getToolWindow("AchaClaude")
        toolWindow?.contentManager?.contents?.find {
            (it.component as? ClaudeMainPanel)?.conversationId == conv.id
        }?.let { content ->
            toolWindow.contentManager.removeContent(content, true)
        }

        // Then delete from service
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

    fun showConversationHistoryDropdown() {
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
                        val selected = listModel.getElementAt(index)

                        // Button area is on the right side (~60px for two icons)
                        val buttonsAreaStart = cellBounds.x + cellBounds.width - 60

                        if (e.x > buttonsAreaStart) {
                            // Check which button was clicked
                            val deleteButtonX = cellBounds.x + cellBounds.width - 30
                            if (e.x > deleteButtonX) {
                                // Delete button clicked
                                popup.cancel()
                                deleteConversation(selected)
                            } else {
                                // Close tab button clicked (just close the tab, don't delete)
                                popup.cancel()
                                closeConversationTab(selected)
                            }
                            return
                        }

                        // Otherwise open in new tab
                        popup.cancel()
                        openConversationInTab(selected)
                    }
                }
            }
        })

        // Show popup in the center of the tool window panel, not under chatTitleButton
        // because chatTitleButton may not be visible or properly positioned
        popup.showInCenterOf(this)
    }

    private fun openConversationInTab(conv: Conversation) {
        val toolWindow = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
            .getToolWindow("AchaClaude") ?: return

        ClaudeToolWindowFactory.addChatTab(project, toolWindow, conv, true)
    }

    /**
     * Close a conversation tab without deleting the conversation
     */
    private fun closeConversationTab(conv: Conversation) {
        val toolWindow = com.intellij.openapi.wm.ToolWindowManager.getInstance(project)
            .getToolWindow("AchaClaude") ?: return

        val contentToClose = toolWindow.contentManager.contents.find {
            (it.component as? ClaudeMainPanel)?.conversationId == conv.id
        }

        if (contentToClose != null) {
            toolWindow.contentManager.removeContent(contentToClose, true)
        }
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
                val displayTitle = if (value.title == "New Conversation" || value.title.isEmpty()) {
                    value.generateTitle()
                } else {
                    value.title
                }
                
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

                // Right side: Close (X) and Delete buttons (only show when selected/hovered)
                if (isSelected) {
                    val buttonsPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                        isOpaque = false

                        // Close tab button (just closes the tab, doesn't delete)
                        val closeIcon = JLabel(AllIcons.Actions.Close).apply {
                            toolTipText = "Close tab"
                            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                        }
                        add(closeIcon)

                        // Delete conversation button
                        val deleteIcon = JLabel(AllIcons.Actions.GC).apply {
                            toolTipText = "Delete conversation"
                            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                        }
                        add(deleteIcon)
                    }
                    add(buttonsPanel, BorderLayout.EAST)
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
        isStreaming = true  // Mark that we're starting to stream

        currentJob = scope.launch {
            try {
                // Read settings once at the start to avoid race conditions
                val useCliMode = settings.state.useCliMode

                // Log the mode being used for debugging
                val logger = com.intellij.openapi.diagnostic.Logger.getInstance(ClaudeMainPanel::class.java)
                logger.info("sendMessage: useCliMode=$useCliMode")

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

                val result = if (useCliMode) {
                    // CLI mode is enabled - MUST use CLI only, NEVER fall back to API
                    logger.info("Using CLI mode")
                    val cliAvailable = cliService.isCliAvailable()
                    logger.info("CLI available: $cliAvailable, path: ${cliService.getCliPath()}")

                    if (!cliAvailable) {
                        Result.failure(Exception(
                            "Claude CLI mode is enabled but CLI is not available. " +
                            "Please install Claude CLI from https://claude.com/claude-code " +
                            "or disable CLI mode and configure an API key in Settings > Tools > AchaClaude."
                        ))
                    } else {
                        // Use CLI - do NOT fall back to API even on error
                        cliService.sendMessageInConversation(
                            messages = conversation.messages,
                            systemPrompt = systemPrompt
                        ) { text ->
                            ApplicationManager.getApplication().invokeLater {
                                messageListPanel.appendToLastMessage(text)
                            }
                        }
                    }
                } else {
                    // CLI mode is disabled - use API if available
                    logger.info("Using API mode")
                    val apiKey = settings.apiKey
                    val oauthToken = if (settings.authMethod == com.achaclaude.services.AuthMethod.CLAUDE_AI && settings.isOAuthTokenValid()) {
                        settings.oauthAccessToken
                    } else null

                    logger.info("API key present: ${apiKey.isNotBlank()}, OAuth token present: ${oauthToken != null}")

                    if (apiKey.isBlank() && oauthToken == null) {
                        Result.failure(Exception(
                            "API key or OAuth token not configured. " +
                            "Please configure authentication in Settings > Tools > AchaClaude " +
                            "or enable CLI mode."
                        ))
                    } else {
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
                    }
                }

                // Log the result
                logger.info("=== MESSAGE RESULT ===")
                result.fold(
                    onSuccess = { response ->
                        logger.info("SUCCESS: Response content length: ${response.content.length}")
                        logger.info("SUCCESS: Response preview: ${response.content.take(200)}")
                        ApplicationManager.getApplication().invokeLater {
                            messageListPanel.hideTypingIndicator()
                            // Save response to conversation history
                            // Note: listener won't show it again since isStreaming is still true
                            conversationService.addMessage(conversation.id, response)
                            syncContextUsage()
                            // Ensure processing state is reset
                            isProcessing = false
                            isStreaming = false
                            currentJob = null
                            chatInputPanel.setProcessing(false)
                        }
                    },
                    onFailure = { error ->
                        logger.error("FAILURE: ${error.message}", error)
                        ApplicationManager.getApplication().invokeLater {
                            messageListPanel.hideTypingIndicator()
                            showError(error.message ?: "Unknown error occurred")
                            // Ensure processing state is reset
                            isProcessing = false
                            isStreaming = false
                            currentJob = null
                            chatInputPanel.setProcessing(false)
                        }
                    }
                )
            } catch (e: CancellationException) {
                ApplicationManager.getApplication().invokeLater {
                    messageListPanel.hideTypingIndicator()
                    isStreaming = false  // Reset before adding message so listener shows it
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
                    isStreaming = false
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
        isStreaming = false
        chatInputPanel.setProcessing(false)
    }

    private fun showError(message: String) {
        val errorMessage = Message(
            role = MessageRole.ASSISTANT,
            content = "**Error:** $message"
        )
        messageListPanel.addMessage(errorMessage)
    }

    /**
     * Show voice recording error in message list with copyable install command
     */
    private fun showVoiceRecordingError(errorMessage: String, installCommand: String?) {
        val content = buildString {
            append("**Voice Recording Error:** $errorMessage\n\n")
            if (installCommand != null) {
                append("To install the required tool, run:\n")
                append("```\n")
                append(installCommand)
                append("\n```\n")
                append("*Click the copy button on the code block above to copy the install command.*")
            }
        }
        val voiceErrorMessage = Message(
            role = MessageRole.ASSISTANT,
            content = content
        )
        messageListPanel.addMessage(voiceErrorMessage)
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
