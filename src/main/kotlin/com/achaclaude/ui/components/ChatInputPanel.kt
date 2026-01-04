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
import javax.swing.*
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

class ChatInputPanel(
    private val project: Project,
    private val onSend: (String) -> Unit
) : JPanel(BorderLayout()) {

    private val textArea = JBTextArea().apply {
        lineWrap = true
        wrapStyleWord = true
        rows = 3
        border = JBUI.Borders.empty(8)
        font = Font(Font.MONOSPACED, Font.PLAIN, 13)
    }

    private val sendButton = JButton(AllIcons.Actions.Execute).apply {
        toolTipText = "Send (Cmd/Ctrl + Enter)"
        preferredSize = JBUI.size(32, 32)
        isBorderPainted = false
        isContentAreaFilled = false
    }

    private val attachButton = JButton(AllIcons.General.Add).apply {
        toolTipText = "Attach file"
        preferredSize = JBUI.size(24, 24)
        isBorderPainted = false
        isContentAreaFilled = false
    }

    private val fileContextService = FileContextService.getInstance(project)
    private var isShowingPopup = false

    init {
        border = JBUI.Borders.customLine(JBColor.border(), 1, 0, 0, 0)
        background = JBColor.background()

        setupTextArea()
        setupButtons()
        layoutComponents()
    }

    private fun setupTextArea() {
        textArea.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when {
                    // Cmd/Ctrl + Enter to send
                    e.keyCode == KeyEvent.VK_ENTER && (e.isMetaDown || e.isControlDown) -> {
                        e.consume()
                        send()
                    }
                    // Escape to cancel
                    e.keyCode == KeyEvent.VK_ESCAPE -> {
                        textArea.text = ""
                    }
                    // @ triggers file autocomplete
                    e.keyChar == '@' -> {
                        ApplicationManager.getApplication().invokeLater {
                            showFileMentionPopup()
                        }
                    }
                }
            }
        })

        textArea.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent?) = checkForMention()
            override fun removeUpdate(e: DocumentEvent?) {}
            override fun changedUpdate(e: DocumentEvent?) {}
        })
    }

    private fun checkForMention() {
        val text = textArea.text
        val caretPos = textArea.caretPosition
        if (caretPos == 0) return

        // Check if we're in the middle of typing a mention
        val textBeforeCaret = text.substring(0, caretPos)
        val lastAtIndex = textBeforeCaret.lastIndexOf('@')

        if (lastAtIndex >= 0 && !isShowingPopup) {
            val query = textBeforeCaret.substring(lastAtIndex + 1)
            if (query.isNotEmpty() && !query.contains(' ')) {
                showFileMentionPopup(query)
            }
        }
    }

    private fun showFileMentionPopup(query: String = "") {
        if (isShowingPopup) return
        isShowingPopup = true

        val files = fileContextService.searchFiles(query, 10)
        if (files.isEmpty()) {
            isShowingPopup = false
            return
        }

        val popup = JBPopupFactory.getInstance().createListPopup(
            object : BaseListPopupStep<String>("Files", files.map { it.name }) {
                override fun onChosen(selectedValue: String?, finalChoice: Boolean): PopupStep<*>? {
                    if (selectedValue != null && finalChoice) {
                        insertFileMention(selectedValue, query)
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
                popup.showInCenterOf(textArea)
            }
        } catch (e: Exception) {
            popup.showInCenterOf(textArea)
        }

        popup.addListener(object : com.intellij.openapi.ui.popup.JBPopupListener {
            override fun onClosed(event: com.intellij.openapi.ui.popup.LightweightWindowEvent) {
                isShowingPopup = false
            }
        })
    }

    private fun insertFileMention(fileName: String, query: String) {
        val text = textArea.text
        val caretPos = textArea.caretPosition
        val textBeforeCaret = text.substring(0, caretPos)
        val lastAtIndex = textBeforeCaret.lastIndexOf('@')

        if (lastAtIndex >= 0) {
            val newText = text.substring(0, lastAtIndex) + "@$fileName " + text.substring(caretPos)
            textArea.text = newText
            textArea.caretPosition = lastAtIndex + fileName.length + 2
        }
    }

    private fun setupButtons() {
        sendButton.addActionListener { send() }
        attachButton.addActionListener { showAttachMenu() }
    }

    private fun layoutComponents() {
        val scrollPane = JBScrollPane(textArea).apply {
            border = JBUI.Borders.empty()
            preferredSize = Dimension(0, 80)
        }

        val buttonPanel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            isOpaque = false
            border = JBUI.Borders.empty(4)
            add(sendButton)
            add(Box.createVerticalGlue())
        }

        val bottomBar = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.empty(0, 4, 4, 4)
            add(attachButton)
            add(JLabel("Cmd+Enter to send").apply {
                foreground = JBColor.GRAY
                font = font.deriveFont(11f)
            })
        }

        val inputWrapper = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(scrollPane, BorderLayout.CENTER)
            add(buttonPanel, BorderLayout.EAST)
        }

        add(inputWrapper, BorderLayout.CENTER)
        add(bottomBar, BorderLayout.SOUTH)
    }

    private fun send() {
        val text = textArea.text.trim()
        if (text.isNotEmpty()) {
            onSend(text)
            textArea.text = ""
        }
    }

    private fun showAttachMenu() {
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
                                    insertFileMention(file.name, "")
                                }
                            }
                            "Selection" -> {
                                fileContextService.getSelectedText()?.let { selection ->
                                    textArea.text = textArea.text + "\n```\n$selection\n```\n"
                                }
                            }
                            "Open Files" -> {
                                val files = fileContextService.getOpenFiles()
                                files.forEach { file ->
                                    insertFileMention(file.name, "")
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

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        textArea.isEnabled = enabled
        sendButton.isEnabled = enabled
        attachButton.isEnabled = enabled
    }

    fun focus() {
        textArea.requestFocusInWindow()
    }

    fun setText(text: String) {
        textArea.text = text
    }

    fun getText(): String = textArea.text
}
