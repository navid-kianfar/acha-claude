package com.achaclaude.ui.components

import com.achaclaude.models.*
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.*
import javax.swing.*

class MessageListPanel(
    private val project: Project,
    private val onRetry: (() -> Unit)? = null,
    private val onFeedback: ((Boolean) -> Unit)? = null
) : JPanel() {

    private val messagesContainer = JPanel().apply {
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        border = JBUI.Borders.empty(8)
        background = JBColor.background()
        isOpaque = false
    }

    private val scrollPane = JBScrollPane(messagesContainer).apply {
        border = null
        viewport.isOpaque = false
        isOpaque = false
        verticalScrollBar.unitIncrement = 16
        horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
    }

    private val persistentStepsPanel = StepsPanel().apply {
        isVisible = false
        border = JBUI.Borders.customLine(JBUI.CurrentTheme.CustomFrameDecorations.separatorForeground(), 1, 0, 0, 0)
    }

    private var typingIndicator: JPanel? = null
    private var streamingBubble: MessageBubble? = null
    private var currentActivityLabel: JLabel? = null

    // Activity phrases to cycle through while waiting
    private val activityPhrases = listOf(
        "Analyzing request",
        "Reading context",
        "Processing code",
        "Formulating response",
        "Generating solution",
        "Reviewing changes"
    )
    private var activityIndex = 0
    private var activityTimer: Timer? = null

    init {
        layout = BorderLayout()
        background = JBColor.background()
        isOpaque = false
        add(scrollPane, BorderLayout.CENTER)
        add(persistentStepsPanel, BorderLayout.SOUTH)
    }

    fun addMessage(message: Message) {
        hideTypingIndicator()

        val bubble = MessageBubble(project, message, onRetry, onFeedback)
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
        persistentStepsPanel.updateSteps(emptyList())
        persistentStepsPanel.isVisible = false
        revalidate()
        repaint()
    }

    fun showTypingIndicator() {
        if (typingIndicator == null) {
            typingIndicator = createTypingIndicator()
            messagesContainer.add(typingIndicator)

            // Also create a streaming bubble for incoming content
            val streamingMessage = Message(
                role = MessageRole.ASSISTANT,
                content = ""
            )
            streamingBubble = MessageBubble(project, streamingMessage).apply {
                alignmentX = Component.LEFT_ALIGNMENT
                isVisible = false  // Hidden until content starts arriving
            }
            messagesContainer.add(streamingBubble)
            messagesContainer.add(Box.createVerticalStrut(8))

            persistentStepsPanel.isVisible = true // Show steps panel when typing starts
            revalidate()
            repaint()
            scrollToBottom()
        }
    }

    fun hideTypingIndicator() {
        activityTimer?.stop()
        activityTimer = null
        currentActivityLabel = null
        typingIndicator?.let {
            messagesContainer.remove(it)
            typingIndicator = null
            // We keep the steps visible if they were present, or hide if desired.
            // Antigravity often keeps the last status or collapses.
            // For now, let's keep it visible until the next message starts or it is cleared.
            revalidate()
            repaint()
        }
    }

    fun appendToLastMessage(text: String) {
        streamingBubble?.let { bubble ->
            // Hide typing indicator and show streaming bubble when first content arrives
            if (!bubble.isVisible) {
                hideTypingIndicator()
                bubble.isVisible = true
            }
            bubble.appendContent(text)
        }
        scrollToBottom()
    }

    fun appendThinkingToLastMessage(thinking: String) {
        streamingBubble?.appendThinking(thinking)
        scrollToBottom()
    }

    fun updateStepsToLastMessage(steps: List<com.achaclaude.models.Step>) {
        persistentStepsPanel.updateSteps(steps)
        persistentStepsPanel.isVisible = steps.isNotEmpty()
        if (persistentStepsPanel.isVisible) {
            scrollToBottom()
        }
    }

    private fun createTypingIndicator(): JPanel {
        // Claude purple color
        val claudePurple = JBColor(Color(0x9B6DFF), Color(0xB794F6))

        return JPanel(BorderLayout()).apply {
            alignmentX = Component.LEFT_ALIGNMENT
            border = JBUI.Borders.empty(6, 16)
            isOpaque = false

            // Match the assistant bubble layout (left-aligned, with right spacer)
            val wrapper = JPanel(GridBagLayout()).apply {
                isOpaque = false

                val gbc = GridBagConstraints().apply {
                    fill = GridBagConstraints.HORIZONTAL
                    anchor = GridBagConstraints.WEST
                }

                // Typing bubble
                val typingBubble = JPanel(BorderLayout()).apply {
                    isOpaque = true
                    background = JBColor(Color(0xF9F9F9), Color(0x212121))
                    border = JBUI.Borders.compound(
                        RoundedBorder(12, JBColor(Color(0xEAEAEA), Color(0x303030))),
                        JBUI.Borders.empty(12, 14)
                    )

                    // Loading content with activity indicator
                    val loadingPanel = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
                        isOpaque = false

                        // Animated spinner
                        add(JLabel(AllIcons.Process.Step_1).apply {
                            val icons = arrayOf(
                                AllIcons.Process.Step_1,
                                AllIcons.Process.Step_2,
                                AllIcons.Process.Step_3,
                                AllIcons.Process.Step_4,
                                AllIcons.Process.Step_5,
                                AllIcons.Process.Step_6,
                                AllIcons.Process.Step_7,
                                AllIcons.Process.Step_8
                            )
                            var step = 0
                            Timer(100) {
                                step = (step + 1) % icons.size
                                icon = icons[step]
                            }.start()
                        })

                        // Activity label that cycles through different phrases
                        val activityLabel = JLabel(activityPhrases[0]).apply {
                            font = font.deriveFont(12f)
                            foreground = claudePurple
                        }
                        currentActivityLabel = activityLabel
                        add(activityLabel)

                        add(createDotsAnimation())
                    }
                    add(loadingPanel, BorderLayout.CENTER)
                }

                gbc.gridx = 0
                gbc.weightx = 0.85
                add(typingBubble, gbc)

                // Right spacer (like assistant messages)
                val spacer = JPanel().apply {
                    isOpaque = false
                    preferredSize = Dimension(60, 0)
                }
                gbc.gridx = 1
                gbc.weightx = 0.15
                add(spacer, gbc)
            }
            add(wrapper, BorderLayout.CENTER)

            // Start activity cycling timer
            activityIndex = 0
            activityTimer = Timer(2500) {
                activityIndex = (activityIndex + 1) % activityPhrases.size
                currentActivityLabel?.text = activityPhrases[activityIndex]
            }
            activityTimer?.start()
        }
    }

    private fun createDotsAnimation(): JLabel {
        val label = JLabel("")
        label.foreground = JBColor.GRAY
        label.font = label.font.deriveFont(12f)

        val timer = Timer(350) {
            val currentText = label.text
            label.text = when (currentText) {
                "" -> "."
                "." -> ".."
                ".." -> "..."
                else -> ""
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
