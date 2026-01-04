package com.achaclaude.ui.components

import com.achaclaude.models.Message
import com.achaclaude.models.MessageRole
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import java.awt.*
import java.text.SimpleDateFormat
import java.util.*
import javax.swing.*

class MessageBubble(
    private val project: Project,
    private val message: Message
) : JPanel() {

    private val contentLabel: JEditorPane
    private var thinkingPanel: JPanel? = null
    private val contentBuilder = StringBuilder(message.content)
    private val thinkingBuilder = StringBuilder(message.thinking ?: "")

    private val markdownRenderer = MarkdownRenderer(project)

    init {
        layout = BorderLayout()
        border = JBUI.Borders.empty(8, 12)
        isOpaque = true

        background = when (message.role) {
            MessageRole.USER -> JBColor.namedColor("EditorPane.selectionBackground", JBColor(0xE3F2FD, 0x2D4F67))
            MessageRole.ASSISTANT -> JBColor.namedColor("Panel.background", JBColor(0xF5F5F5, 0x3C3F41))
            MessageRole.SYSTEM -> JBColor.namedColor("Panel.background", JBColor(0xFFF3E0, 0x4A3728))
        }

        // Header with role and timestamp
        val header = createHeader()
        add(header, BorderLayout.NORTH)

        // Thinking section (for assistant messages with thinking)
        if (message.role == MessageRole.ASSISTANT && !message.thinking.isNullOrEmpty()) {
            thinkingPanel = createThinkingPanel(message.thinking)
            add(thinkingPanel, BorderLayout.CENTER)
        }

        // Content
        contentLabel = createContentPane()
        updateContent()

        val contentWrapper = JPanel(BorderLayout()).apply {
            isOpaque = false
            if (thinkingPanel != null) {
                add(thinkingPanel!!, BorderLayout.NORTH)
            }
            add(contentLabel, BorderLayout.CENTER)
        }

        add(contentWrapper, BorderLayout.CENTER)
    }

    private fun createHeader(): JPanel {
        return JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.emptyBottom(4)

            val roleLabel = JBLabel(getRoleName()).apply {
                font = font.deriveFont(Font.BOLD, 12f)
                foreground = JBColor.foreground()
            }

            val timeLabel = JBLabel(formatTimestamp(message.timestamp)).apply {
                font = font.deriveFont(10f)
                foreground = JBColor.GRAY
            }

            add(roleLabel)
            add(Box.createHorizontalStrut(8))
            add(timeLabel)

            if (message.role == MessageRole.ASSISTANT) {
                add(Box.createHorizontalGlue())
                add(createCopyButton())
            }
        }
    }

    private fun getRoleName(): String {
        return when (message.role) {
            MessageRole.USER -> "You"
            MessageRole.ASSISTANT -> "AchaClaude"
            MessageRole.SYSTEM -> "System"
        }
    }

    private fun formatTimestamp(timestamp: Long): String {
        val formatter = SimpleDateFormat("HH:mm", Locale.getDefault())
        return formatter.format(Date(timestamp))
    }

    private fun createCopyButton(): JButton {
        return JButton(AllIcons.Actions.Copy).apply {
            toolTipText = "Copy to clipboard"
            preferredSize = JBUI.size(20, 20)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            addActionListener {
                val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                clipboard.setContents(java.awt.datatransfer.StringSelection(message.content), null)
            }
        }
    }

    private fun createThinkingPanel(thinking: String): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(4, 0, 8, 0)

            val header = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                isOpaque = false
                add(JLabel(AllIcons.Actions.Lightning))
                add(JLabel("Thinking").apply {
                    font = font.deriveFont(Font.ITALIC, 11f)
                    foreground = JBColor.GRAY
                })
                if (message.thinkingTokens > 0) {
                    add(JLabel("(${message.thinkingTokens} tokens)").apply {
                        font = font.deriveFont(10f)
                        foreground = JBColor.GRAY
                    })
                }
            }

            val thinkingText = JTextArea(thinking).apply {
                isEditable = false
                lineWrap = true
                wrapStyleWord = true
                font = Font(Font.MONOSPACED, Font.PLAIN, 11)
                foreground = JBColor.GRAY
                background = background.darker()
                border = JBUI.Borders.empty(4)
                isOpaque = true
            }

            add(header, BorderLayout.NORTH)
            add(thinkingText, BorderLayout.CENTER)

            isVisible = false // Collapsed by default, could add toggle
        }
    }

    private fun createContentPane(): JEditorPane {
        return JEditorPane().apply {
            contentType = "text/html"
            isEditable = false
            isOpaque = false
            border = JBUI.Borders.empty()
            putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, true)
            font = Font(Font.SANS_SERIF, Font.PLAIN, 13)
        }
    }

    private fun updateContent() {
        val html = markdownRenderer.renderToHtml(contentBuilder.toString())
        contentLabel.text = html
        revalidate()
        repaint()
    }

    fun appendContent(text: String) {
        contentBuilder.append(text)
        updateContent()
    }

    fun appendThinking(thinking: String) {
        thinkingBuilder.append(thinking)
        // Could update thinking panel here if needed
    }

    override fun getMaximumSize(): Dimension {
        return Dimension(Int.MAX_VALUE, super.getPreferredSize().height)
    }
}
