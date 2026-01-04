package com.achaclaude.ui.components

import com.achaclaude.models.Conversation
import com.achaclaude.services.ConversationService
import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.*
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.text.SimpleDateFormat
import java.util.*
import javax.swing.*

/**
 * Sidebar panel showing conversation history with delete functionality
 */
class ConversationHistoryPanel(
    private val project: Project,
    private val onConversationSelected: (Conversation) -> Unit,
    private val onNewConversation: () -> Unit,
    private val onConversationDeleted: (Conversation) -> Unit = {}
) : JPanel(BorderLayout()) {

    private val conversationService = ConversationService.getInstance(project)
    private val listModel = DefaultListModel<Conversation>()
    private val conversationList = JBList(listModel)
    private var hoveredIndex = -1

    init {
        preferredSize = Dimension(220, 0)
        minimumSize = Dimension(180, 0)
        background = JBColor.namedColor("ToolWindow.background", JBColor(0xF7F8FA, 0x2B2D30))
        border = JBUI.Borders.customLine(JBColor.border(), 0, 0, 0, 1)

        setupHeader()
        setupList()
        loadConversations()

        // Listen for changes
        conversationService.addListener(object : ConversationService.ConversationListener {
            override fun onConversationCreated(conversation: Conversation) {
                SwingUtilities.invokeLater { loadConversations() }
            }

            override fun onConversationDeleted(conversation: Conversation) {
                SwingUtilities.invokeLater { loadConversations() }
            }

            override fun onMessageAdded(conversation: Conversation, message: com.achaclaude.models.Message) {
                SwingUtilities.invokeLater { loadConversations() }
            }
        })
    }

    private fun setupHeader() {
        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.empty(12, 12, 8, 12)

            val titleLabel = JLabel("Chats").apply {
                font = font.deriveFont(Font.BOLD, 13f)
                foreground = JBColor.foreground()
            }

            val newButton = JButton(AllIcons.General.Add).apply {
                toolTipText = "New Chat"
                preferredSize = JBUI.size(24, 24)
                isBorderPainted = false
                isContentAreaFilled = false
                isFocusPainted = false
                cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                addActionListener { onNewConversation() }
            }

            add(titleLabel, BorderLayout.WEST)
            add(newButton, BorderLayout.EAST)
        }

        add(header, BorderLayout.NORTH)
    }

    private fun setupList() {
        conversationList.apply {
            cellRenderer = ConversationListCellRenderer()
            selectionMode = ListSelectionModel.SINGLE_SELECTION
            background = JBColor.namedColor("ToolWindow.background", JBColor(0xF7F8FA, 0x2B2D30))

            addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    val index = locationToIndex(e.point)
                    if (index >= 0) {
                        val cellBounds = getCellBounds(index, index)
                        if (cellBounds != null) {
                            // Check if click is on the delete button area (right side)
                            val deleteButtonX = cellBounds.x + cellBounds.width - 30
                            if (e.x > deleteButtonX && hoveredIndex == index) {
                                // Delete button clicked
                                val conversation = listModel.getElementAt(index)
                                onConversationDeleted(conversation)
                                return
                            }
                        }
                        val conversation = listModel.getElementAt(index)
                        onConversationSelected(conversation)
                    }
                }

                override fun mouseExited(e: MouseEvent) {
                    if (hoveredIndex != -1) {
                        hoveredIndex = -1
                        repaint()
                    }
                }
            })

            addMouseMotionListener(object : MouseAdapter() {
                override fun mouseMoved(e: MouseEvent) {
                    val index = locationToIndex(e.point)
                    if (index != hoveredIndex) {
                        hoveredIndex = index
                        repaint()
                    }
                }
            })
        }

        val scrollPane = JBScrollPane(conversationList).apply {
            border = JBUI.Borders.empty()
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
        }

        add(scrollPane, BorderLayout.CENTER)
    }

    fun loadConversations() {
        listModel.clear()
        val currentConv = conversationService.getCurrentConversation()
        val conversations = conversationService.getAllConversations()
            .sortedByDescending { it.updatedAt }
            // Filter out empty conversations, except current one
            .filter { it.messages.isNotEmpty() || it.id == currentConv?.id }

        conversations.forEach { listModel.addElement(it) }

        // Select current conversation
        currentConv?.let { current ->
            val index = conversations.indexOfFirst { it.id == current.id }
            if (index >= 0) {
                conversationList.selectedIndex = index
            }
        }
    }

    fun selectConversation(conversation: Conversation) {
        for (i in 0 until listModel.size()) {
            if (listModel.getElementAt(i).id == conversation.id) {
                conversationList.selectedIndex = i
                break
            }
        }
    }

    /**
     * Custom cell renderer for conversation list items with delete button on hover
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

                background = when {
                    isSelected -> JBColor.namedColor("List.selectionBackground", JBColor(0xE8E8E8, 0x4B6EAF))
                    else -> JBColor.namedColor("ToolWindow.background", JBColor(0xF7F8FA, 0x2B2D30))
                }

                // Title
                val title = value.title.ifEmpty {
                    value.messages.firstOrNull { it.role == com.achaclaude.models.MessageRole.USER }
                        ?.content?.take(30)?.let { if (it.length == 30) "$it..." else it }
                        ?: "New Chat"
                }

                val titleLabel = JLabel(title).apply {
                    font = font.deriveFont(12f)
                    foreground = if (isSelected) {
                        JBColor.namedColor("List.selectionForeground", JBColor.foreground())
                    } else {
                        JBColor.foreground()
                    }
                }

                // Subtitle with date and message count
                val dateFormat = SimpleDateFormat("MMM d", Locale.getDefault())
                val subtitle = "${value.messages.size} messages • ${dateFormat.format(Date(value.updatedAt))}"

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

                // Delete button - only show on hover
                if (hoveredIndex == index) {
                    val deleteButton = JLabel(AllIcons.Actions.Close).apply {
                        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                        toolTipText = "Delete conversation"
                        border = JBUI.Borders.empty(0, 4)
                    }
                    add(deleteButton, BorderLayout.EAST)
                }
            }
        }
    }
}
