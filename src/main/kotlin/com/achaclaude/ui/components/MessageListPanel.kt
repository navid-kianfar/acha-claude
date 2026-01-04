package com.achaclaude.ui.components

import com.achaclaude.models.Message
import com.achaclaude.models.MessageRole
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.Component
import javax.swing.*

class MessageListPanel(private val project: Project) : JPanel() {

    private val messagesContainer = JPanel().apply {
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        border = JBUI.Borders.empty(8)
        background = JBColor.background()
    }

    private var typingIndicator: JPanel? = null
    private var streamingBubble: MessageBubble? = null

    init {
        layout = BorderLayout()
        background = JBColor.background()
        add(messagesContainer, BorderLayout.NORTH)
    }

    fun addMessage(message: Message) {
        hideTypingIndicator()

        val bubble = MessageBubble(project, message)
        bubble.alignmentX = Component.LEFT_ALIGNMENT
        messagesContainer.add(bubble)
        messagesContainer.add(Box.createVerticalStrut(8))

        if (message.role == MessageRole.ASSISTANT) {
            streamingBubble = bubble
        }

        revalidate()
        repaint()
        scrollToBottom()
    }

    fun clearMessages() {
        messagesContainer.removeAll()
        streamingBubble = null
        revalidate()
        repaint()
    }

    fun showTypingIndicator() {
        if (typingIndicator != null) return

        typingIndicator = createTypingIndicator()
        messagesContainer.add(typingIndicator)
        revalidate()
        repaint()
        scrollToBottom()
    }

    fun hideTypingIndicator() {
        typingIndicator?.let {
            messagesContainer.remove(it)
            typingIndicator = null
            revalidate()
            repaint()
        }
    }

    fun appendToLastMessage(text: String) {
        streamingBubble?.appendContent(text)
        scrollToBottom()
    }

    fun appendThinkingToLastMessage(thinking: String) {
        streamingBubble?.appendThinking(thinking)
        scrollToBottom()
    }

    private fun createTypingIndicator(): JPanel {
        return JPanel().apply {
            layout = BoxLayout(this, BoxLayout.X_AXIS)
            alignmentX = Component.LEFT_ALIGNMENT
            border = JBUI.Borders.empty(8, 12)
            background = JBColor.namedColor("Panel.background", JBColor(0xF5F5F5, 0x3C3F41))
            isOpaque = true

            add(JLabel("Claude is thinking").apply {
                foreground = JBColor.GRAY
            })
            add(Box.createHorizontalStrut(8))
            add(createDotsAnimation())
        }
    }

    private fun createDotsAnimation(): JLabel {
        val label = JLabel("...")
        label.foreground = JBColor.GRAY

        // Simple animation using a timer
        val timer = Timer(500) {
            val currentText = label.text
            label.text = when (currentText) {
                "." -> ".."
                ".." -> "..."
                else -> "."
            }
        }
        timer.start()

        return label
    }

    private fun scrollToBottom() {
        SwingUtilities.invokeLater {
            val parent = parent
            if (parent is JScrollPane) {
                val scrollBar = parent.verticalScrollBar
                scrollBar.value = scrollBar.maximum
            } else {
                // Walk up to find scroll pane
                var comp: Component? = this
                while (comp != null) {
                    if (comp.parent is JScrollPane) {
                        val scrollPane = comp.parent as JScrollPane
                        val scrollBar = scrollPane.verticalScrollBar
                        scrollBar.value = scrollBar.maximum
                        break
                    }
                    comp = comp.parent
                }
            }
        }
    }
}
