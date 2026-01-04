package com.achaclaude.ui.components

import com.achaclaude.services.FileContextService
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseListPopupStep
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.JBUI
import java.awt.*
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * Modern chat input panel with VS Code-inspired design
 * - Enter to send, Shift+Enter for new lines
 * - Rounded corners with subtle shadow effect
 * - @ mentions for files
 */
class ChatInputPanel(
    private val project: Project,
    private val onSend: (String) -> Unit
) : JPanel(BorderLayout()) {

    private val textArea = JBTextArea().apply {
        lineWrap = true
        wrapStyleWord = true
        rows = 2
        border = JBUI.Borders.empty(10, 12)
        font = Font("JetBrains Mono", Font.PLAIN, 13).takeIf {
            GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.contains("JetBrains Mono")
        } ?: Font(Font.MONOSPACED, Font.PLAIN, 13)
        background = JBColor.namedColor("TextField.background", JBColor(0xFFFFFF, 0x1E1E1E))
        foreground = JBColor.foreground()
        caretColor = JBColor.foreground()
        margin = Insets(0, 0, 0, 0)
    }

    private val placeholderText = "Message Claude... (@ to mention files)"
    private var showingPlaceholder = true

    private val sendButton = createSendButton()
    private val attachButton = createAttachButton()
    private val stopButton = createStopButton()

    private val fileContextService = FileContextService.getInstance(project)
    private var isShowingPopup = false
    private var isProcessing = false

    var onStop: (() -> Unit)? = null

    init {
        isOpaque = false
        border = JBUI.Borders.empty(6, 12, 12, 12)

        setupTextArea()
        layoutComponents()
        showPlaceholder()
    }

    private fun createSendButton(): JButton {
        return JButton().apply {
            icon = AllIcons.Actions.Execute
            toolTipText = "Send message (Enter)"
            preferredSize = JBUI.size(32, 32)
            minimumSize = JBUI.size(32, 32)
            maximumSize = JBUI.size(32, 32)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            isEnabled = false
        }
    }

    private fun createStopButton(): JButton {
        return JButton().apply {
            icon = AllIcons.Actions.Suspend
            toolTipText = "Stop generation (Esc)"
            preferredSize = JBUI.size(32, 32)
            minimumSize = JBUI.size(32, 32)
            maximumSize = JBUI.size(32, 32)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            isVisible = false
        }
    }

    private fun createAttachButton(): JButton {
        return JButton().apply {
            icon = AllIcons.Actions.AddFile
            toolTipText = "Attach files (@)"
            preferredSize = JBUI.size(32, 32)
            minimumSize = JBUI.size(32, 32)
            maximumSize = JBUI.size(32, 32)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        }
    }

    private fun setupTextArea() {
        textArea.addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent?) {
                if (showingPlaceholder) {
                    hidePlaceholder()
                }
            }

            override fun focusLost(e: FocusEvent?) {
                if (textArea.text.isEmpty()) {
                    showPlaceholder()
                }
            }
        })

        textArea.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when {
                    // Shift+Enter = new line (must check first before plain Enter)
                    e.keyCode == KeyEvent.VK_ENTER && e.isShiftDown -> {
                        e.consume()
                        if (showingPlaceholder) hidePlaceholder()
                        // Insert newline at caret position
                        val caretPos = textArea.caretPosition
                        val text = textArea.text
                        textArea.text = text.substring(0, caretPos) + "\n" + text.substring(caretPos)
                        textArea.caretPosition = caretPos + 1
                    }
                    // Enter without Shift = send
                    e.keyCode == KeyEvent.VK_ENTER && !e.isShiftDown && !e.isControlDown && !e.isMetaDown -> {
                        e.consume()
                        send()
                    }
                    e.keyCode == KeyEvent.VK_ESCAPE -> {
                        if (isProcessing) {
                            onStop?.invoke()
                        } else {
                            textArea.text = ""
                            showPlaceholder()
                        }
                    }
                }
            }

            override fun keyTyped(e: KeyEvent) {
                if (showingPlaceholder && e.keyChar != KeyEvent.CHAR_UNDEFINED && !e.keyChar.isISOControl()) {
                    hidePlaceholder()
                }

                // Handle @ for file mentions - trigger after character is typed
                if (e.keyChar == '@') {
                    SwingUtilities.invokeLater {
                        showFileMentionPopup()
                    }
                }

                // Handle / for slash commands - only at start of line or after whitespace
                if (e.keyChar == '/') {
                    val text = if (showingPlaceholder) "" else textArea.text
                    val caretPos = textArea.caretPosition
                    // Trigger if at start or after newline/whitespace
                    if (text.isEmpty() || caretPos == 0 ||
                        (caretPos > 0 && (text.getOrNull(caretPos - 1) == '\n' || text.getOrNull(caretPos - 1)?.isWhitespace() == true))) {
                        SwingUtilities.invokeLater {
                            showSlashCommandsPopup()
                        }
                    }
                }
            }
        })

        textArea.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = updateSendButton()
            override fun removeUpdate(e: DocumentEvent?) = updateSendButton()
            override fun changedUpdate(e: DocumentEvent?) = updateSendButton()
        })

        sendButton.addActionListener { send() }
        stopButton.addActionListener { onStop?.invoke() }
        attachButton.addActionListener { showAttachMenu() }
    }

    private fun showPlaceholder() {
        showingPlaceholder = true
        textArea.text = placeholderText
        textArea.foreground = JBColor.GRAY
    }

    private fun hidePlaceholder() {
        if (showingPlaceholder) {
            showingPlaceholder = false
            textArea.text = ""
            textArea.foreground = JBColor.foreground()
        }
    }

    private fun updateSendButton() {
        val hasText = !showingPlaceholder && textArea.text.isNotBlank()
        sendButton.isEnabled = hasText && !isProcessing
    }

    private fun layoutComponents() {
        // Main container with modern rounded design
        val inputContainer = ModernInputContainer().apply {
            layout = BorderLayout()
        }

        // Text area in scroll pane with dynamic height
        val scrollPane = JBScrollPane(textArea).apply {
            border = JBUI.Borders.empty()
            isOpaque = false
            viewport.isOpaque = false
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
            verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
            preferredSize = Dimension(0, 70) // Min height
            maximumSize = Dimension(Int.MAX_VALUE, 150) // Max height
        }

        // Action bar with buttons aligned right
        val actionBar = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(4, 8, 6, 8)

            // Left side - attach button
            val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 2, 0)).apply {
                isOpaque = false
                add(attachButton)
            }

            // Right side - send/stop button
            val rightPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 2, 0)).apply {
                isOpaque = false
                add(stopButton)
                add(sendButton)
            }

            add(leftPanel, BorderLayout.WEST)
            add(rightPanel, BorderLayout.EAST)
        }

        inputContainer.add(scrollPane, BorderLayout.CENTER)
        inputContainer.add(actionBar, BorderLayout.SOUTH)

        // Keyboard hint
        val hintPanel = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.emptyTop(4)

            add(JLabel("Enter").apply {
                font = font.deriveFont(10f)
                foreground = JBColor.GRAY
            })
            add(JLabel("send").apply {
                font = font.deriveFont(10f)
                foreground = JBColor.namedColor("Label.disabledForeground", JBColor(0x999999, 0x666666))
            })
            add(JLabel("Shift+Enter").apply {
                font = font.deriveFont(10f)
                foreground = JBColor.GRAY
                border = JBUI.Borders.emptyLeft(8)
            })
            add(JLabel("new line").apply {
                font = font.deriveFont(10f)
                foreground = JBColor.namedColor("Label.disabledForeground", JBColor(0x999999, 0x666666))
            })
        }

        val wrapper = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(inputContainer, BorderLayout.CENTER)
            add(hintPanel, BorderLayout.SOUTH)
        }

        add(wrapper, BorderLayout.CENTER)
    }

    private fun showFileMentionPopup(query: String = "") {
        if (isShowingPopup) return
        isShowingPopup = true

        // Run file search on background thread
        ApplicationManager.getApplication().executeOnPooledThread {
            val files = try {
                fileContextService.searchFiles(query, 15)
            } catch (e: Exception) {
                emptyList()
            }

            // Show popup on EDT
            ApplicationManager.getApplication().invokeLater {
                if (files.isEmpty()) {
                    isShowingPopup = false
                    return@invokeLater
                }

                // Use the relative path (stored in name field) for display and insertion
                val popup = JBPopupFactory.getInstance().createListPopup(
                    object : BaseListPopupStep<String>("Files", files.map { it.name }) {
                        override fun onChosen(selectedValue: String?, finalChoice: Boolean): PopupStep<*>? {
                            if (selectedValue != null && finalChoice) {
                                SwingUtilities.invokeLater {
                                    insertFileMention(selectedValue)
                                }
                            }
                            return FINAL_CHOICE
                        }

                        override fun canceled() {
                            isShowingPopup = false
                        }
                    }
                )

                try {
                    val caretRect = textArea.modelToView2D(textArea.caretPosition)?.bounds
                    if (caretRect != null) {
                        val point = Point(caretRect.x, caretRect.y + caretRect.height)
                        SwingUtilities.convertPointToScreen(point, textArea)
                        popup.showInScreenCoordinates(textArea, point)
                    } else {
                        popup.showUnderneathOf(textArea)
                    }
                } catch (e: Exception) {
                    popup.showUnderneathOf(textArea)
                }

                popup.addListener(object : com.intellij.openapi.ui.popup.JBPopupListener {
                    override fun onClosed(event: com.intellij.openapi.ui.popup.LightweightWindowEvent) {
                        isShowingPopup = false
                    }
                })
            }
        }
    }

    private fun insertFileMention(relativePath: String) {
        if (showingPlaceholder) hidePlaceholder()
        val text = textArea.text
        val caretPos = textArea.caretPosition

        // Check if there's already an @ before the caret position (user typed it)
        val hasAtSign = caretPos > 0 && text.getOrNull(caretPos - 1) == '@'

        val insertText = if (hasAtSign) {
            // @ already exists, just insert the path
            "$relativePath "
        } else {
            // No @, include it
            "@$relativePath "
        }

        val newText = text.substring(0, caretPos) + insertText + text.substring(caretPos)
        textArea.text = newText
        textArea.caretPosition = caretPos + insertText.length
    }

    private fun send() {
        if (showingPlaceholder) return
        val text = textArea.text.trim()
        if (text.isNotEmpty()) {
            onSend(text)
            textArea.text = ""
            showPlaceholder()
        }
    }

    private fun showAttachMenu() {
        val basePath = project.basePath ?: ""

        val popup = JBPopupFactory.getInstance().createListPopup(
            object : BaseListPopupStep<String>(
                "Attach",
                listOf("Current File", "Selection", "Open Files")
            ) {
                override fun onChosen(selectedValue: String?, finalChoice: Boolean): PopupStep<*>? {
                    if (selectedValue != null && finalChoice) {
                        when (selectedValue) {
                            "Current File" -> {
                                fileContextService.getCurrentFile()?.let { file ->
                                    val relativePath = getRelativePath(file.path, basePath)
                                    insertFileMention(relativePath)
                                }
                            }
                            "Selection" -> {
                                fileContextService.getSelectedText()?.let { selection ->
                                    if (showingPlaceholder) hidePlaceholder()
                                    textArea.text = textArea.text + "\n```\n$selection\n```\n"
                                }
                            }
                            "Open Files" -> {
                                val files = fileContextService.getOpenFiles()
                                files.forEach { file ->
                                    val relativePath = getRelativePath(file.path, basePath)
                                    insertFileMention(relativePath)
                                }
                            }
                        }
                    }
                    return FINAL_CHOICE
                }
            }
        )
        popup.showUnderneathOf(attachButton)
    }

    private fun getRelativePath(absolutePath: String, basePath: String): String {
        return if (basePath.isNotEmpty() && absolutePath.startsWith(basePath)) {
            absolutePath.removePrefix(basePath).removePrefix("/")
        } else {
            absolutePath.substringAfterLast("/")
        }
    }

    /**
     * Slash commands for quick actions
     */
    private data class SlashCommand(
        val name: String,
        val description: String,
        val action: () -> String  // Returns text to insert
    )

    private val slashCommands = listOf(
        SlashCommand("/explain", "Explain the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Explain this code:\n```\n$selection\n```" else "/explain "
        },
        SlashCommand("/fix", "Fix bugs in the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Fix any bugs in this code:\n```\n$selection\n```" else "/fix "
        },
        SlashCommand("/refactor", "Refactor the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Refactor this code to be cleaner and more maintainable:\n```\n$selection\n```" else "/refactor "
        },
        SlashCommand("/test", "Generate tests for the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Generate unit tests for this code:\n```\n$selection\n```" else "/test "
        },
        SlashCommand("/doc", "Generate documentation") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Generate documentation for this code:\n```\n$selection\n```" else "/doc "
        },
        SlashCommand("/optimize", "Optimize the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Optimize this code for performance:\n```\n$selection\n```" else "/optimize "
        },
        SlashCommand("/review", "Code review the selected code") {
            val selection = fileContextService.getSelectedText()
            if (selection != null) "Review this code and suggest improvements:\n```\n$selection\n```" else "/review "
        },
        SlashCommand("/clear", "Clear the conversation") {
            "/clear"  // Special - will be handled in ClaudeMainPanel
        }
    )

    private fun showSlashCommandsPopup() {
        if (isShowingPopup) return
        isShowingPopup = true

        val commandNames = slashCommands.map { "${it.name} - ${it.description}" }

        val popup = JBPopupFactory.getInstance().createListPopup(
            object : BaseListPopupStep<String>("Commands", commandNames) {
                override fun onChosen(selectedValue: String?, finalChoice: Boolean): PopupStep<*>? {
                    if (selectedValue != null && finalChoice) {
                        val commandName = selectedValue.substringBefore(" - ")
                        val command = slashCommands.find { it.name == commandName }
                        if (command != null) {
                            SwingUtilities.invokeLater {
                                insertSlashCommand(command)
                            }
                        }
                    }
                    return FINAL_CHOICE
                }

                override fun canceled() {
                    isShowingPopup = false
                }
            }
        )

        try {
            val caretRect = textArea.modelToView2D(textArea.caretPosition)?.bounds
            if (caretRect != null) {
                val point = Point(caretRect.x, caretRect.y + caretRect.height)
                SwingUtilities.convertPointToScreen(point, textArea)
                popup.showInScreenCoordinates(textArea, point)
            } else {
                popup.showUnderneathOf(textArea)
            }
        } catch (e: Exception) {
            popup.showUnderneathOf(textArea)
        }

        popup.addListener(object : com.intellij.openapi.ui.popup.JBPopupListener {
            override fun onClosed(event: com.intellij.openapi.ui.popup.LightweightWindowEvent) {
                isShowingPopup = false
            }
        })
    }

    private fun insertSlashCommand(command: SlashCommand) {
        if (showingPlaceholder) hidePlaceholder()

        val text = textArea.text
        val caretPos = textArea.caretPosition

        // Remove the / that was typed
        val hasSlash = caretPos > 0 && text.getOrNull(caretPos - 1) == '/'
        val startPos = if (hasSlash) caretPos - 1 else caretPos

        val commandText = command.action()

        // Replace from startPos to caretPos with command text
        val newText = text.substring(0, startPos) + commandText + text.substring(caretPos)
        textArea.text = newText
        textArea.caretPosition = startPos + commandText.length
    }

    fun setProcessing(processing: Boolean) {
        isProcessing = processing
        sendButton.isVisible = !processing
        stopButton.isVisible = processing
        textArea.isEnabled = !processing
        updateSendButton()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        textArea.isEnabled = enabled
        sendButton.isEnabled = enabled && !showingPlaceholder && textArea.text.isNotBlank()
        attachButton.isEnabled = enabled
    }

    fun focus() {
        textArea.requestFocusInWindow()
        if (showingPlaceholder) {
            hidePlaceholder()
        }
    }

    fun setText(text: String) {
        hidePlaceholder()
        textArea.text = text
        updateSendButton()
    }

    fun getText(): String = if (showingPlaceholder) "" else textArea.text
}

/**
 * Modern input container with rounded corners and subtle shadow
 */
class ModernInputContainer : JPanel() {
    private val cornerRadius = 16
    private val shadowSize = 2

    init {
        isOpaque = false
        border = JBUI.Borders.empty(shadowSize)
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        // Draw subtle shadow
        val shadowColor = JBColor(Color(0, 0, 0, 15), Color(0, 0, 0, 30))
        g2.color = shadowColor
        g2.fillRoundRect(shadowSize, shadowSize + 1, width - shadowSize * 2, height - shadowSize * 2, cornerRadius, cornerRadius)

        // Draw background
        val bgColor = JBColor.namedColor("TextField.background", JBColor(0xFFFFFF, 0x2B2D30))
        g2.color = bgColor
        g2.fillRoundRect(shadowSize, shadowSize, width - shadowSize * 2 - 1, height - shadowSize * 2 - 1, cornerRadius, cornerRadius)

        // Draw border
        val borderColor = JBColor.namedColor("Component.borderColor", JBColor(0xD0D0D0, 0x43454A))
        g2.color = borderColor
        g2.drawRoundRect(shadowSize, shadowSize, width - shadowSize * 2 - 1, height - shadowSize * 2 - 1, cornerRadius, cornerRadius)

        g2.dispose()
        super.paintComponent(g)
    }

    override fun getBackground(): Color {
        return JBColor.namedColor("TextField.background", JBColor(0xFFFFFF, 0x2B2D30))
    }
}

