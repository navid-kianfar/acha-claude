package com.achaclaude.ui.components

import com.achaclaude.models.Message
import com.achaclaude.models.MessageRole
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.IconLoader
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBLabel
import com.intellij.util.ui.JBUI
import java.awt.*
import java.text.SimpleDateFormat
import java.util.*
import javax.swing.*
import javax.swing.Timer

/**
 * Clean, minimal message bubble design
 * - User messages aligned right with blue accent background
 * - Assistant messages aligned left with neutral background
 * - Same style for both, differentiated by color and alignment
 */
class MessageBubble(
    private val project: Project,
    private val message: Message,
    private val onRetry: (() -> Unit)? = null,
    private val onFeedback: ((Boolean) -> Unit)? = null
) : JPanel() {

    private lateinit var contentLabel: JEditorPane
    private var thinkingPanel: JPanel? = null
    private val contentBuilder = StringBuilder(message.content)
    private val thinkingBuilder = StringBuilder(message.thinking ?: "")

    private val markdownRenderer = MarkdownRenderer(project)

    // Colors - "Intelligent" Google Antigravity palette (neutral and clean)
    private val userBgColor = JBColor(Color(0xF0F4F9), Color(0x2E3135)) // Subtle Google Blue/Gray tint
    private val userBorderColor = JBColor(Color(0xD1E3F8), Color(0x3E444D))
    private val assistantBgColor = JBColor(Color(0xF9F9F9), Color(0x212121))
    private val assistantBorderColor = JBColor(Color(0xEAEAEA), Color(0x303030))

    // Claude purple for assistant icon and name
    private val claudePurple = JBColor(Color(0x9B6DFF), Color(0xB794F6))

    init {
        layout = BorderLayout()
        border = JBUI.Borders.empty(4, 12)
        isOpaque = false

        add(createMessagePanel(), BorderLayout.CENTER)
    }

    private fun createMessagePanel(): JPanel {
        val isUser = message.role == MessageRole.USER

        return JPanel(BorderLayout()).apply {
            isOpaque = false

            // Use GridBagLayout to control alignment
            layout = GridBagLayout()
            val gbc = GridBagConstraints().apply {
                fill = GridBagConstraints.HORIZONTAL
                weightx = 1.0
                anchor = if (isUser) GridBagConstraints.EAST else GridBagConstraints.WEST
            }

            val bubblePanel = createBubblePanel(isUser)

            // Constraints: All messages left-aligned (stacked) with 85% max width
            // GridBagLayout with weights ensures it doesn't expand past 85%
            gbc.gridx = 0
            gbc.weightx = 0.85
            gbc.fill = GridBagConstraints.BOTH // Allow internal components to wrap based on this width
            add(bubblePanel, gbc)

            gbc.gridx = 1
            gbc.weightx = 0.15
            gbc.fill = GridBagConstraints.NONE
            add(Box.createHorizontalGlue(), gbc)
        }
    }

    private fun createBubblePanel(isUser: Boolean): JPanel {
        val bgColor = if (isUser) userBgColor else assistantBgColor
        val borderColor = if (isUser) userBorderColor else assistantBorderColor

        return BubblePanel(16, bgColor, borderColor).apply {
            border = JBUI.Borders.empty(8, 12)

            // Main content wrapper
            val contentWrapper = JPanel(BorderLayout()).apply {
                isOpaque = false

                if (thinkingPanel != null) {
                    add(thinkingPanel!!, BorderLayout.NORTH)
                }

                // Main content
                this@MessageBubble.contentLabel = createContentPane()
                updateContent()
                add(this@MessageBubble.contentLabel, BorderLayout.CENTER)

                // Action bar for assistant messages only
                if (message.role == MessageRole.ASSISTANT) {
                    add(createActionBar(), BorderLayout.SOUTH)
                }
            }
            add(contentWrapper, BorderLayout.CENTER)
        }
    }

    /**
     * Custom panel for smooth rounded bubbles without square backgrounds
     */
    private inner class BubblePanel(val radius: Int, val bgColor: Color, val borderColor: Color) : JPanel(BorderLayout()) {
        init {
            isOpaque = false
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            
            // Fill background
            g2.color = bgColor
            g2.fillRoundRect(0, 0, width - 1, height - 1, radius, radius)
            
            // Draw border
            g2.color = borderColor
            g2.setStroke(BasicStroke(1f))
            g2.drawRoundRect(0, 0, width - 1, height - 1, radius, radius)
            
            g2.dispose()
            super.paintComponent(g)
        }
    }

    private fun createHeader(isUser: Boolean): JPanel {
        return JPanel(FlowLayout(FlowLayout.LEFT, 6, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.emptyBottom(8)

            val roleLabel = JBLabel(if (isUser) "You" else "Claude").apply {
                font = font.deriveFont(Font.BOLD, 11f)
                foreground = if (isUser) JBColor.foreground() else claudePurple
            }

            val timeLabel = JBLabel(formatTimestamp(message.timestamp)).apply {
                font = font.deriveFont(10f)
                foreground = JBColor.GRAY
            }

            add(roleLabel)
            add(timeLabel)
        }
    }

    private fun createActionBar(): JPanel {
        return JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.emptyTop(10)

            // Copy button
            val copyButton = createActionButton(AllIcons.Actions.Copy, "Copy") {}
            copyButton.addActionListener {
                val textToCopy = contentBuilder.toString()
                val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                clipboard.setContents(java.awt.datatransfer.StringSelection(textToCopy), null)
                showCopyFeedback(copyButton)
            }
            add(copyButton)

            // Thumbs up
            add(createActionButton(AllIcons.Actions.Checked, "Good") {
                onFeedback?.invoke(true)
            })

            // Thumbs down
            add(createActionButton(AllIcons.Actions.Cancel, "Bad") {
                onFeedback?.invoke(false)
            })

            // Retry button
            if (onRetry != null) {
                add(createActionButton(AllIcons.Actions.Refresh, "Retry") {
                    onRetry.invoke()
                })
            }

            // Code block copy buttons
            val codeBlocks = markdownRenderer.extractCodeBlocks(contentBuilder.toString())
            if (codeBlocks.isNotEmpty()) {
                add(Box.createHorizontalStrut(8))
                add(createSeparator())
                add(Box.createHorizontalStrut(4))

                codeBlocks.forEachIndexed { index, codeBlock ->
                    val label = codeBlock.language?.take(10) ?: "code"
                    add(createCodeCopyButton(label, codeBlock.code))
                }
            }
        }
    }

    private fun createSeparator(): JComponent {
        return JPanel().apply {
            preferredSize = Dimension(1, 14)
            maximumSize = Dimension(1, 14)
            background = JBColor.border()
            isOpaque = true
        }
    }

    private fun createCodeCopyButton(label: String, code: String): JButton {
        return JButton(label).apply {
            icon = AllIcons.Actions.Copy
            toolTipText = "Copy $label"
            preferredSize = null
            minimumSize = JBUI.size(50, 22)
            font = font.deriveFont(9f)
            isBorderPainted = true
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            margin = JBUI.insets(1, 4)
            addActionListener {
                val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                clipboard.setContents(java.awt.datatransfer.StringSelection(code), null)
                showCopyFeedback(this)
            }
        }
    }

    private fun showCopyFeedback(button: JButton?) {
        button?.let { btn ->
            val originalIcon = btn.icon
            btn.icon = AllIcons.Actions.Checked
            Timer(1200) { btn.icon = originalIcon }.apply {
                isRepeats = false
                start()
            }
        }
    }

    private fun createActionButton(icon: Icon, tooltip: String, action: () -> Unit): JButton {
        return JButton(icon).apply {
            toolTipText = tooltip
            preferredSize = JBUI.size(26, 26)
            minimumSize = JBUI.size(26, 26)
            maximumSize = JBUI.size(26, 26)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            
            // Add subtle hover effect
            addMouseListener(object : java.awt.event.MouseAdapter() {
                override fun mouseEntered(e: java.awt.event.MouseEvent?) {
                    isContentAreaFilled = true
                    background = JBColor(Color(0, 0, 0, 10), Color(255, 255, 255, 10))
                }
                override fun mouseExited(e: java.awt.event.MouseEvent?) {
                    isContentAreaFilled = false
                }
            })
            
            addActionListener { action() }
        }
    }

    private fun formatTimestamp(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val diff = now - timestamp

        return when {
            diff < 60_000 -> "now"
            diff < 3_600_000 -> "${diff / 60_000}m"
            diff < 86_400_000 -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestamp))
        }
    }

    private fun createThinkingPanel(thinking: String): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = true
            background = JBColor.namedColor("EditorPanel.background", JBColor(0xF0F0F0, 0x3C3F41))
            border = JBUI.Borders.compound(
                JBUI.Borders.emptyBottom(10),
                JBUI.Borders.compound(
                    RoundedBorder(12, assistantBorderColor),
                    JBUI.Borders.empty(12)
                )
            )

            val header = JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                isOpaque = false
                add(JLabel(AllIcons.Actions.Lightning))
                add(JLabel("Thinking").apply {
                    font = font.deriveFont(Font.ITALIC, 10f)
                    foreground = JBColor.GRAY
                })
                if (message.thinkingTokens > 0) {
                    add(JLabel("• ${message.thinkingTokens} tokens").apply {
                        font = font.deriveFont(9f)
                        foreground = JBColor.GRAY
                    })
                }
            }

            val thinkingText = JTextArea(thinking).apply {
                isEditable = false
                lineWrap = true
                wrapStyleWord = true
                font = Font(Font.MONOSPACED, Font.PLAIN, 10)
                foreground = JBColor.GRAY
                background = this@apply.background
                border = JBUI.Borders.emptyTop(4)
                isOpaque = false
                rows = minOf(thinking.lines().size, 4)
            }

            add(header, BorderLayout.NORTH)
            add(thinkingText, BorderLayout.CENTER)
        }
    }

    private fun createContentPane(): JEditorPane {
        return JEditorPane().apply {
            contentType = "text/html"
            isEditable = false
            isOpaque = false
            border = JBUI.Borders.empty()
            putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, true)
            font = Font(Font.SANS_SERIF, Font.PLAIN, 14)
        }
    }

    private fun updateContent() {
        try {
            val html = markdownRenderer.renderToHtml(contentBuilder.toString())
            contentLabel.text = html
        } catch (e: Exception) {
            contentLabel.contentType = "text/plain"
            contentLabel.text = contentBuilder.toString()
        }
        revalidate()
        repaint()
    }

    fun appendContent(text: String) {
        contentBuilder.append(text)
        updateContent()
    }

    fun appendThinking(thinking: String) {
        thinkingBuilder.append(thinking)
    }

    override fun getMaximumSize(): Dimension {
        return Dimension(Int.MAX_VALUE, super.getPreferredSize().height)
    }
}

/**
 * Rounded border for message bubbles
 */
class RoundedBorder(private val radius: Int, private val color: Color) : javax.swing.border.Border {
    override fun paintBorder(c: Component, g: Graphics, x: Int, y: Int, width: Int, height: Int) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.color = color
        g2.drawRoundRect(x, y, width - 1, height - 1, radius, radius)
        g2.dispose()
    }

    override fun getBorderInsets(c: Component) = Insets(1, 1, 1, 1)
    override fun isBorderOpaque() = false
}
