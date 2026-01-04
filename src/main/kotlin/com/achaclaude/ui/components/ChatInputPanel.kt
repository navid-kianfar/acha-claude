package com.achaclaude.ui.components

import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.FileContextService
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseListPopupStep
import com.intellij.ui.JBColor
import com.intellij.ui.SearchTextField
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.util.ui.JBUI
import kotlinx.coroutines.*
import java.awt.*
import java.awt.event.*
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
    private val onModelChange: (String) -> Unit = {},
    private val onSend: (String) -> Unit
) : JPanel(BorderLayout()) {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    private val textPane = JTextPane().apply {
        border = JBUI.Borders.empty(10, 12, 10, 12)
        font = Font("JetBrains Mono", Font.PLAIN, 13).takeIf {
            GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.contains("JetBrains Mono")
        } ?: Font(Font.MONOSPACED, Font.PLAIN, 13)
        background = Color(0, 0, 0, 0)
        foreground = JBColor.foreground()
        caretColor = JBColor.foreground()
        margin = Insets(0, 0, 0, 0)
        
        // Disable rich text pasting by default to keep it simple
        (document as? javax.swing.text.AbstractDocument)?.putProperty("filterNewlines", false)
    }

    private val placeholderText = "Message Claude... (@ to mention files)"
    private var showingPlaceholder = true

    private val settings = AchaClaudeSettings.getInstance()
    private val sendButton = createSendButton()
    private val attachButton = createAttachButton()
    private val stopButton = createStopButton()
    private val micButton = createMicButton()

    // Integrated feature toggles
    private val thinkingToggle = createCompactToggle(AllIcons.Actions.Lightning, "Thinking mode", settings.extendedThinkingDefault) {
        settings.extendedThinkingDefault = it
    }
    private val contextToggle = createCompactToggle(AllIcons.General.ContextHelp, "Share file context", settings.shareFileContext) {
        settings.shareFileContext = it
    }
    private val autoAcceptToggle = createCompactToggle(AllIcons.Actions.Checked, "Auto-accept edits", settings.autoAcceptDefault) {
        settings.autoAcceptDefault = it
    }

    private val contextIndicator = ContextUsageCircle()
    
    private val modelButton = JButton().apply {
        isBorderPainted = false
        isContentAreaFilled = false
        isFocusPainted = false
        font = JBUI.Fonts.label(10f)
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        icon = AllIcons.General.ChevronDown
        horizontalTextPosition = SwingConstants.LEADING
        addActionListener { showModelPopup() }
    }

    private val errorLabel = JLabel().apply {
        foreground = JBColor.RED
        font = JBUI.Fonts.label(10f)
        isVisible = false
    }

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

    private fun createMicButton(): JButton {
        return JButton().apply {
            // Using Profile icon (rounded) for voice
            icon = AllIcons.Actions.Profile
            toolTipText = "Voice Prompt (Dictation)"
            preferredSize = JBUI.size(32, 32)
            minimumSize = JBUI.size(32, 32)
            maximumSize = JBUI.size(32, 32)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            margin = JBUI.emptyInsets()
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            
            // Tint icon based on theme
            addHierarchyListener { 
                if (it.changeFlags and java.awt.event.HierarchyEvent.SHOWING_CHANGED.toLong() != 0L && isShowing) {
                    val baseIcon = AllIcons.Actions.Profile
                    icon = if (!JBColor.isBright()) {
                        baseIcon // Default standard gray/white
                    } else {
                        // Purple for light mode
                        try {
                            // If colorize is tricky across versions, we'll just use a themed JBColor for now or fallback
                            com.intellij.ui.JBColor(Color(155, 109, 255), Color(155, 109, 255))
                            baseIcon
                        } catch (e: Exception) {
                            baseIcon
                        }
                    }
                }
            }
            
            addActionListener { triggerDictation() }
        }
    }

    private fun triggerDictation() {
        focus()
        scope.launch(Dispatchers.IO) {
            try {
                val os = System.getProperty("os.name").lowercase()
                if (os.contains("mac")) {
                    // Optimized AppleScript to trigger dictation via menu bar
                    // We try to click "Start Dictation" from the Edit menu
                    val script = """
                        tell application "System Events"
                            tell process "IntelliJ IDEA"
                                set frontmost to true
                                if menu item "Start Dictation" of menu "Edit" of menu bar 1 exists then
                                    click menu item "Start Dictation" of menu "Edit" of menu bar 1
                                else if menu item "Stop Dictation" of menu "Edit" of menu bar 1 exists then
                                    click menu item "Stop Dictation" of menu "Edit" of menu bar 1
                                end if
                            end tell
                        end tell
                    """.trimIndent()
                    Runtime.getRuntime().exec(arrayOf("osascript", "-e", script))
                }
            } catch (e: Exception) {
                ApplicationManager.getApplication().invokeLater {
                    errorLabel.text = "Press Fn twice to start dictation"
                    errorLabel.isVisible = true
                }
            }
        }
    }

    private fun showModelPopup() {
        val models = listOf("Sonnet", "Opus", "Haiku")
        JBPopupFactory.getInstance()
            .createListPopup(object : BaseListPopupStep<String>("Select Model", models) {
                override fun onChosen(selectedValue: String, finalChoice: Boolean): PopupStep<*>? {
                    modelButton.text = selectedValue
                    onModelChange(selectedValue)
                    return FINAL_CHOICE
                }
            })
            .showUnderneathOf(modelButton)
    }

    private fun createAttachButton(): JButton {
        return JButton().apply {
            icon = AllIcons.General.Add
            toolTipText = "Attach files (@)"
            preferredSize = JBUI.size(24, 24)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        }
    }

    private fun createCompactToggle(icon: Icon, tooltip: String, initialValue: Boolean, onToggle: (Boolean) -> Unit): JToggleButton {
        return object : JToggleButton(icon) {
            override fun paintComponent(g: Graphics) {
                val g2 = g.create() as Graphics2D
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                
                if (isSelected) {
                    val purpleAlpha = if (JBColor.isBright()) 30 else 50
                    g2.color = Color(155, 109, 255, purpleAlpha)
                    g2.fillRoundRect(2, 2, width - 4, height - 4, 6, 6)
                    
                    // Small indicator dot
                    g2.color = Color(155, 109, 255)
                    g2.fillOval(width / 2 - 2, height - 4, 4, 4)
                }
                
                super.paintComponent(g2)
                g2.dispose()
            }
        }.apply {
            toolTipText = tooltip
            isSelected = initialValue
            preferredSize = JBUI.size(28, 28)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { 
                onToggle(isSelected)
                repaint()
            }
        }
    }

    private fun setupTextArea() {
        textPane.addFocusListener(object : FocusAdapter() {
            override fun focusGained(e: FocusEvent?) {
                if (showingPlaceholder) {
                    hidePlaceholder()
                }
            }

            override fun focusLost(e: FocusEvent?) {
                if (textPane.text.isEmpty()) {
                    showPlaceholder()
                }
            }
        })

        textPane.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when {
                    // Shift+Enter = new line
                    e.keyCode == KeyEvent.VK_ENTER && e.isShiftDown -> {
                        // JTextPane handles Enter as newline by default, 
                        // but we need to ensure we don't trigger send()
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
                            textPane.text = ""
                            showPlaceholder()
                        }
                    }
                }
            }

            override fun keyTyped(e: KeyEvent) {
                if (showingPlaceholder && e.keyChar != KeyEvent.CHAR_UNDEFINED && !e.keyChar.isISOControl()) {
                    hidePlaceholder()
                }

                // Handle @ for file mentions
                if (e.keyChar == '@') {
                    val text = textPane.text
                    val caretPos = textPane.caretPosition
                    if (caretPos == 0 || (caretPos > 0 && text.getOrNull(caretPos - 1)?.isWhitespace() == true)) {
                        SwingUtilities.invokeLater {
                            showFileMentionPicker()
                        }
                    }
                }

                // Handle / for slash commands
                if (e.keyChar == '/') {
                    val text = textPane.text
                    val caretPos = textPane.caretPosition
                    if (caretPos == 0 || (caretPos > 0 && text.getOrNull(caretPos - 1) == '\n')) {
                        SwingUtilities.invokeLater {
                            showSlashCommandsPopup()
                        }
                    }
                }
            }
        })

        textPane.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) {
                updateSendButton()
                handlePopupFilter(e)
            }

            override fun removeUpdate(e: DocumentEvent) {
                updateSendButton()
                handlePopupFilter(e)
            }

            override fun changedUpdate(e: DocumentEvent) {}
        })

        sendButton.addActionListener { send() }
        stopButton.addActionListener { onStop?.invoke() }
        attachButton.addActionListener { showAttachMenu() }
    }

    private var activePopup: com.intellij.openapi.ui.popup.JBPopup? = null

    private fun handlePopupFilter(e: DocumentEvent) {
        if (!isShowingPopup) return
        
        val text = textPane.text
        val caretPos = textPane.caretPosition
        
        // Find the trigger character before caret
        var triggerPos = -1
        for (i in (caretPos - 1 downTo 0)) {
            if (i >= text.length) continue // Safety check
            val c = try { text[i] } catch (e: Exception) { break }
            if (c == '@' || c == '/') {
                triggerPos = i
                break
            }
            if (c.isWhitespace()) break
        }
        
        if (triggerPos != -1 && triggerPos < text.length) {
            val query = text.substring(triggerPos + 1, caretPos.coerceAtMost(text.length))
            if (text[triggerPos] == '@') {
                // We no longer trigger re-creation of @ popup from here
                // as the searchable picker handles its own filtering.
            } else {
                updateSlashCommandPopup(query)
            }
        } else {
            // If trigger character is no longer present, close the popup
            activePopup?.cancel()
            isShowingPopup = false
        }
    }

    private fun showPlaceholder() {
        showingPlaceholder = true
        textPane.text = placeholderText
        textPane.foreground = JBColor.GRAY
    }

    private fun hidePlaceholder() {
        if (showingPlaceholder) {
            showingPlaceholder = false
            textPane.text = ""
            textPane.foreground = JBColor.foreground()
        }
    }

    private fun updateSendButton() {
        val hasText = !showingPlaceholder && textPane.text.isNotBlank()
        sendButton.isEnabled = hasText && !isProcessing
    }

    private fun layoutComponents() {
        // Main container with modern rounded design
        val inputContainer = ModernInputContainer().apply {
            layout = BorderLayout()
        }

        // Text area in scroll pane with dynamic height
        val scrollPane = JBScrollPane(textPane).apply {
            border = JBUI.Borders.empty()
            isOpaque = false
            viewport.isOpaque = false
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
            verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
            preferredSize = Dimension(0, 70) // Min height
            maximumSize = Dimension(Int.MAX_VALUE, 150) // Max height
        }

        // Action bar with buttons
        val actionBar = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(4, 8, 6, 8)

            // Left side - feature toggles and attach
            val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                isOpaque = false
                add(attachButton)
                add(Box.createHorizontalStrut(6))
                add(thinkingToggle)
                add(contextToggle)
                add(autoAcceptToggle)
                add(Box.createHorizontalStrut(8))
                add(contextIndicator)
            }

            // Right side - send/stop/mic button
            val rightPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 6, 0)).apply {
                isOpaque = false
                add(modelButton)
                add(Box.createHorizontalStrut(8))
                add(micButton)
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
            
            val bottomPanel = JPanel(BorderLayout()).apply {
                isOpaque = false
                add(errorLabel, BorderLayout.NORTH)
                add(hintPanel, BorderLayout.SOUTH)
            }
            add(bottomPanel, BorderLayout.SOUTH)
        }

        add(wrapper, BorderLayout.CENTER)
    }

    /**
     * Set the selected model display
     */
    fun setSelectedModel(modelId: String) {
        val displayName = when {
            modelId.contains("sonnet") -> "Sonnet"
            modelId.contains("opus") -> "Opus"
            modelId.contains("haiku") -> "Haiku"
            else -> "Sonnet"
        }
        modelButton.text = displayName
    }

    /**
     * Update the context usage indicator
     */
    fun updateContextUsage(usedTokens: Int, maxTokens: Int) {
        val percentage = (usedTokens.toDouble() / maxTokens.toDouble()).coerceIn(0.0, 1.0)
        contextIndicator.usage = percentage
        contextIndicator.toolTipText = "Context usage: $usedTokens / $maxTokens tokens (${(percentage * 100).toInt()}%)"
        contextIndicator.repaint()
        
        if (percentage >= 1.0) {
            showContextLimitError("Context limit reached ($maxTokens tokens). Consider clearing the chat.")
        } else if (percentage >= 0.9) {
            showContextLimitError("Approaching context limit...")
        } else {
            errorLabel.isVisible = false
        }
    }

    fun showContextLimitError(message: String) {
        errorLabel.text = message
        errorLabel.isVisible = true
        revalidate()
        repaint()
    }

    /**
     * Beautiful circular progress indicator for context usage
     */
    private class ContextUsageCircle : JComponent() {
        var usage: Double = 0.0 // 0.0 to 1.0
        
        init {
            preferredSize = Dimension(18, 18)
        }
        
        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            
            val size = 14
            val x = (width - size) / 2
            val y = (height - size) / 2
            
            // Background track
            g2.color = JBColor(Color(0, 0, 0, 15), Color(255, 255, 255, 15))
            g2.setStroke(BasicStroke(2.5f))
            g2.drawOval(x, y, size, size)
            
            // Usage arc
            val color = when {
                usage >= 1.0 -> JBColor.RED
                usage >= 0.8 -> JBColor.ORANGE
                else -> Color(155, 109, 255) // Claude Purple
            }
            
            g2.color = color
            val angle = -(usage * 360).toInt()
            g2.drawArc(x, y, size, size, 90, angle)
            
            g2.dispose()
        }
    }

    private fun showFileMentionPicker(initialQuery: String = "") {
        if (isShowingPopup && activePopup?.isDisposed == false) {
            activePopup?.cancel()
        }
        isShowingPopup = true

        val picker = FileMentionPicker(project, initialQuery) { relativePath, isDir ->
            insertFileMention(relativePath, isDir)
            if (!isDir) {
                activePopup?.cancel()
            }
        }

        val popup = JBPopupFactory.getInstance().createComponentPopupBuilder(picker, picker.searchField)
            .setFocusable(true)
            .setRequestFocus(true)
            .setResizable(true)
            .setMovable(true)
            .setCancelOnClickOutside(true)
            .addListener(object : com.intellij.openapi.ui.popup.JBPopupListener {
                override fun onClosed(event: com.intellij.openapi.ui.popup.LightweightWindowEvent) {
                    isShowingPopup = false
                    activePopup = null
                }
            })
            .createPopup()

        activePopup = popup

        try {
            val caretRect = textPane.modelToView2D(textPane.caretPosition)?.bounds
            if (caretRect != null) {
                val point = Point(caretRect.x, caretRect.y + caretRect.height)
                SwingUtilities.convertPointToScreen(point, textPane)
                popup.showInScreenCoordinates(textPane, point)
            } else {
                popup.showUnderneathOf(textPane)
            }
        } catch (e: Exception) {
            popup.showUnderneathOf(textPane)
        }
    }

    /**
     * Searchable file picker component
     */
    private inner class FileMentionPicker(
        val project: Project,
        initialQuery: String,
        val onSelect: (String, Boolean) -> Unit
    ) : JPanel(BorderLayout()) {
        val searchField = com.intellij.ui.SearchTextField(false)
        val fileList = com.intellij.ui.components.JBList<String>()
        val listModel = DefaultListModel<String>()
        var searchJob: Job? = null

        init {
            preferredSize = Dimension(350, 400)
            background = JBColor.background()
            
            searchField.text = initialQuery
            searchField.addDocumentListener(object : DocumentListener {
                override fun insertUpdate(e: DocumentEvent) { updateResults() }
                override fun removeUpdate(e: DocumentEvent) { updateResults() }
                override fun changedUpdate(e: DocumentEvent) {}
            })

            fileList.model = listModel
            fileList.selectionMode = ListSelectionModel.SINGLE_SELECTION
            fileList.cellRenderer = object : DefaultListCellRenderer() {
                override fun getListCellRendererComponent(list: JList<*>?, value: Any?, index: Int, isSelected: Boolean, cellHasFocus: Boolean): Component {
                    val c = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
                    if (c is JLabel) {
                        c.border = JBUI.Borders.empty(6, 12)
                        val text = value as? String ?: ""
                        if (text.endsWith("/")) {
                            c.icon = AllIcons.Nodes.Folder
                            c.foreground = JBColor.namedColor("Label.infoForeground", JBColor(0x9B6DFF, 0xB794F6)) // Claude Purple
                        } else {
                            c.icon = AllIcons.FileTypes.Text
                            c.foreground = JBColor.foreground()
                        }
                    }
                    return c
                }
            }
            
            fileList.addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    if (SwingUtilities.isLeftMouseButton(e)) {
                        val index = fileList.locationToIndex(e.point)
                        if (index != -1) {
                            val selected = listModel.getElementAt(index)
                            val isDir = selected.endsWith("/")
                            onSelect(selected, isDir)
                            if (isDir) {
                                searchField.text = selected.removeSuffix("/")
                                updateResults()
                            }
                        }
                    }
                }
            })

            // Support Enter key for selection
            fileList.addKeyListener(object : KeyAdapter() {
                override fun keyPressed(e: KeyEvent) {
                    if (e.keyCode == KeyEvent.VK_ENTER) {
                        val selected = fileList.selectedValue
                        if (selected != null) {
                            val isDir = selected.endsWith("/")
                            onSelect(selected, isDir)
                            if (isDir) {
                                searchField.text = selected.removeSuffix("/")
                                updateResults()
                            }
                        }
                    }
                }
            })

            val header = JPanel(BorderLayout()).apply {
                isOpaque = false
                border = JBUI.Borders.empty(8)
                add(JLabel("Mention File or Folder (@)").apply {
                    font = font.deriveFont(Font.BOLD, 12f)
                    border = JBUI.Borders.emptyBottom(6)
                }, BorderLayout.NORTH)
                add(searchField, BorderLayout.CENTER)
            }

            // Keyboard navigation for search field to list
            searchField.textEditor.addKeyListener(object : KeyAdapter() {
                override fun keyPressed(e: KeyEvent) {
                    when (e.keyCode) {
                        KeyEvent.VK_DOWN -> {
                            if (fileList.model.size > 0) {
                                fileList.selectedIndex = (fileList.selectedIndex + 1) % fileList.model.size
                                fileList.ensureIndexIsVisible(fileList.selectedIndex)
                            }
                        }
                        KeyEvent.VK_UP -> {
                            if (fileList.model.size > 0) {
                                fileList.selectedIndex = (fileList.selectedIndex - 1 + fileList.model.size) % fileList.model.size
                                fileList.ensureIndexIsVisible(fileList.selectedIndex)
                            }
                        }
                        KeyEvent.VK_ENTER -> {
                            val selected = fileList.selectedValue
                            if (selected != null) {
                                val isDir = selected.endsWith("/")
                                onSelect(selected, isDir)
                                if (isDir) {
                                    searchField.text = selected.removeSuffix("/")
                                    updateResults()
                                }
                                e.consume()
                            }
                        }
                    }
                }
            })

            val scrollPane = JBScrollPane(fileList).apply {
                border = JBUI.Borders.customLine(JBColor.border(), 1, 0, 0, 0)
            }

            add(header, BorderLayout.NORTH)
            add(scrollPane, BorderLayout.CENTER)

            updateResults()
        }

        private fun updateResults() {
            val query = searchField.text
            searchJob?.cancel()
            searchJob = scope.launch {
                delay(150) // Debounce
                val files = try {
                    fileContextService.searchFiles(query, 30)
                } catch (e: Exception) {
                    emptyList()
                }

                withContext(Dispatchers.Main) {
                    listModel.clear()
                    files.forEach { listModel.addElement(it.name) }
                    if (!listModel.isEmpty) {
                        fileList.selectedIndex = 0
                    }
                }
            }
        }
    }

    private fun updateFileMentionPopup(query: String) {
        // Redundant with new picker
    }

    private fun showFileMentionPopup(query: String = "") {
        // Redundant with new picker
    }

    private class FileChip(val fullPath: String, displayName: String) : JPanel(BorderLayout()) {
        init {
            isOpaque = false
            val label = JLabel(displayName).apply {
                font = JBUI.Fonts.label(13f)
                foreground = Color(155, 109, 255) // Claude Purple
                border = JBUI.Borders.empty(1, 4)
            }
            
            val content = object : JPanel(BorderLayout()) {
                override fun paintComponent(g: Graphics) {
                    val g2 = g.create() as Graphics2D
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                    g2.color = Color(155, 109, 255, 30)
                    g2.fillRoundRect(0, 0, width, height, 8, 8)
                    g2.dispose()
                }
            }.apply {
                isOpaque = false
                border = JBUI.Borders.empty(1, 4)
                add(label, BorderLayout.CENTER)
            }
            
            add(content, BorderLayout.CENTER)
            border = JBUI.Borders.empty(0, 2)
            setAlignmentY(0.85f) // Adjust vertical alignment in text flow
        }
        
        override fun getPreferredSize(): Dimension {
            val d = super.getPreferredSize()
            return Dimension(d.width, 18)
        }
    }

    private fun insertFileMention(relativePath: String, isDir: Boolean = false) {
        if (showingPlaceholder) hidePlaceholder()
        
        val doc = textPane.styledDocument
        val caretPos = textPane.caretPosition
        
        // Find and remove the trigger character and search query
        var startPos = caretPos - 1
        while (startPos >= 0) {
            val char = doc.getText(startPos, 1)[0]
            if (char == '@') break
            if (char.isWhitespace()) break
            startPos--
        }
        
        if (startPos >= 0 && doc.getText(startPos, 1)[0] == '@') {
            doc.remove(startPos, caretPos - startPos)
            
            // Insert the chip
            textPane.caretPosition = startPos
            val chip = FileChip(relativePath, relativePath.substringAfterLast("/"))
            textPane.insertComponent(chip)
            
            // Add a space after if it's a file
            if (!isDir) {
                doc.insertString(textPane.caretPosition, " ", null)
            }
        }
    }

    private fun getFullText(): String {
        if (showingPlaceholder) return ""
        
        val doc = textPane.styledDocument
        val sb = StringBuilder()
        
        for (i in 0 until doc.length) {
            val element = doc.getCharacterElement(i)
            val attr = element.attributes
            val component = javax.swing.text.StyleConstants.getComponent(attr)
            
            if (component is FileChip) {
                sb.append("@${component.fullPath}")
            } else {
                sb.append(doc.getText(i, 1))
            }
        }
        return sb.toString()
    }

    private fun send() {
        if (showingPlaceholder) return
        val text = getFullText().trim()
        if (text.isNotEmpty()) {
            onSend(text)
            textPane.text = ""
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
                                    val doc = textPane.styledDocument
                                    doc.insertString(doc.length, "\n```\n$selection\n```\n", null)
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

    private fun updateSlashCommandPopup(query: String) {
        ApplicationManager.getApplication().invokeLater {
            if (!isShowingPopup) return@invokeLater
            activePopup?.cancel()
            showSlashCommandsPopup(query)
        }
    }

    private fun showSlashCommandsPopup(query: String = "") {
        if (isShowingPopup && activePopup?.isDisposed == false) {
            if (activePopup != null) activePopup?.cancel()
        }
        isShowingPopup = true

        val filteredCommands = if (query.isEmpty()) {
            slashCommands
        } else {
            slashCommands.filter { it.name.startsWith("/$query", ignoreCase = true) || it.name.startsWith(query, ignoreCase = true) }
        }

        if (filteredCommands.isEmpty()) {
            isShowingPopup = false
            return
        }

        val commandNames = filteredCommands.map { "${it.name} - ${it.description}" }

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

        activePopup = popup

        try {
            val caretRect = textPane.modelToView2D(textPane.caretPosition)?.bounds
            if (caretRect != null) {
                val point = Point(caretRect.x.toInt(), (caretRect.y + caretRect.height).toInt())
                SwingUtilities.convertPointToScreen(point, textPane)
                popup.showInScreenCoordinates(textPane, point)
            } else {
                popup.showUnderneathOf(textPane)
            }
        } catch (e: Exception) {
            popup.showUnderneathOf(textPane)
        }

        popup.addListener(object : com.intellij.openapi.ui.popup.JBPopupListener {
            override fun onClosed(event: com.intellij.openapi.ui.popup.LightweightWindowEvent) {
                isShowingPopup = false
            }
        })
    }

    private fun insertSlashCommand(command: SlashCommand) {
        if (showingPlaceholder) hidePlaceholder()
        
        val textToAdd = command.action()
        
        // Replace the /command with the action text
        val doc = textPane.styledDocument
        val caretPos = textPane.caretPosition
        var startPos = caretPos - 1
        while (startPos >= 0) {
            if (doc.getText(startPos, 1) == "/") break
            startPos--
        }
        
        if (startPos >= 0) {
            doc.remove(startPos, caretPos - startPos)
            doc.insertString(startPos, textToAdd, null)
        }
        
        activePopup?.cancel()
    }

    fun setProcessing(processing: Boolean) {
        isProcessing = processing
        sendButton.isVisible = !processing
        stopButton.isVisible = processing
        textPane.isEnabled = !processing
        updateSendButton()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        textPane.isEnabled = enabled
        sendButton.isEnabled = enabled && !showingPlaceholder && textPane.text.isNotBlank()
        attachButton.isEnabled = enabled
    }

    fun focus() {
        textPane.requestFocusInWindow()
        if (showingPlaceholder) {
            hidePlaceholder()
        }
    }

    fun setText(text: String) {
        hidePlaceholder()
        textPane.text = text
        updateSendButton()
    }


    fun getText(): String = if (showingPlaceholder) "" else getFullText()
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

        // Draw very subtle shadow
        val shadowColor = JBColor(Color(0, 0, 0, 8), Color(0, 0, 0, 35))
        g2.color = shadowColor
        g2.filterDetailShadow(this)

        // Draw background
        val bgColor = JBColor.namedColor("Editor.background", JBColor(0xFFFFFF, 0x2B2D30))
        g2.color = bgColor
        g2.fillRoundRect(shadowSize, shadowSize, width - shadowSize * 2 - 1, height - shadowSize * 2 - 1, cornerRadius, cornerRadius)

        // Draw hairline border
        val borderColor = if (hasFocus()) 
            JBColor(Color(0x9B6DFF), Color(0xB794F6)) 
        else 
            JBColor(Color(0xE0E0E0), Color(0x323232))
        
        g2.color = borderColor
        g2.setStroke(BasicStroke(if (hasFocus()) 1.2f else 1.0f))
        g2.drawRoundRect(shadowSize, shadowSize, width - shadowSize * 2 - 1, height - shadowSize * 2 - 1, cornerRadius, cornerRadius)

        g2.dispose()
    }

    private fun Graphics2D.filterDetailShadow(c: Component) {
        val shadowColor = JBColor(Color(0, 0, 0, 5), Color(0, 0, 0, 25))
        for (i in 0 until shadowSize) {
            color = shadowColor
            drawRoundRect(i, i, c.width - i * 2 - 1, c.height - i * 2 - 1, cornerRadius + i, cornerRadius + i)
        }
    }

    override fun getBackground(): Color {
        return JBColor.namedColor("TextField.background", JBColor(0xFFFFFF, 0x2B2D30))
    }
}

