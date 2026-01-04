package com.achaclaude.ui.toolwindow

import com.achaclaude.services.ConversationService
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

class ClaudeToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        try {
            val conversationService = ConversationService.getInstance(project)
            val conversation = conversationService.getCurrentConversation()
                ?: conversationService.getAllConversations().firstOrNull()
                ?: conversationService.createConversation()

            addChatTab(project, toolWindow, conversation, true)
            setupToolbar(project, toolWindow)
        } catch (e: Exception) {
            // Log error with full stack trace
            val logger = com.intellij.openapi.diagnostic.Logger.getInstance(ClaudeToolWindowFactory::class.java)
            logger.error("Failed to create tool window content", e)
            e.printStackTrace()

            // Create a simple error panel with detailed error info
            val errorPanel = javax.swing.JPanel(java.awt.BorderLayout()).apply {
                border = com.intellij.util.ui.JBUI.Borders.empty(20)

                val errorText = """
                    |Failed to initialize AchaClaude
                    |
                    |Error: ${e.javaClass.simpleName}
                    |Message: ${e.message ?: "Unknown error"}
                    |
                    |Please check the IDE logs for more details.
                    |Help > Show Log in Finder/Explorer
                """.trimMargin()

                add(javax.swing.JTextArea(errorText).apply {
                    isEditable = false
                    lineWrap = true
                    wrapStyleWord = true
                    foreground = com.intellij.ui.JBColor.RED
                    background = null
                    border = null
                }, java.awt.BorderLayout.CENTER)
            }

            val contentFactory = ContentFactory.getInstance()
            val content = contentFactory.createContent(errorPanel, "Error", false)
            toolWindow.contentManager.addContent(content)
        }
    }

    private fun setupToolbar(project: Project, toolWindow: ToolWindow) {
        // Create individual actions for the toolbar
        val newChatAction = object : com.intellij.openapi.actionSystem.AnAction("New Chat", "Create a new conversation", com.intellij.icons.AllIcons.General.Add) {
            override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                val service = ConversationService.getInstance(project)
                val newConv = service.createConversation()
                addChatTab(project, toolWindow, newConv, true)
            }
        }

        val historyAction = object : com.intellij.openapi.actionSystem.AnAction("History", "Show conversation history", com.intellij.icons.AllIcons.General.ChevronDown) {
            override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                val currentPanel = toolWindow.contentManager.selectedContent?.component as? ClaudeMainPanel
                currentPanel?.showConversationHistoryDropdown()
            }
        }

        val settingsAction = object : com.intellij.openapi.actionSystem.AnAction("Settings", "Open AchaClaude settings", com.intellij.icons.AllIcons.General.Settings) {
            override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                com.intellij.openapi.options.ShowSettingsUtil.getInstance()
                    .showSettingsDialog(project, "AchaClaude")
            }
        }

        // Set title actions directly as a list of individual actions
        toolWindow.setTitleActions(listOf(newChatAction, historyAction, settingsAction))
    }

    override fun shouldBeAvailable(project: Project): Boolean = true

    companion object {
        fun addChatTab(project: Project, toolWindow: ToolWindow, conversation: com.achaclaude.models.Conversation, select: Boolean = true) {
            try {
                val contentManager = toolWindow.contentManager
                
                // Check if tab already exists
                val existing = contentManager.contents.find { 
                    (it.component as? ClaudeMainPanel)?.conversationId == conversation.id
                }

                if (existing != null) {
                    if (select) contentManager.setSelectedContent(existing)
                    return
                }

                val panel = ClaudeMainPanel(project, conversation)
                val contentFactory = ContentFactory.getInstance()
                
                val title = if (conversation.title == "New Conversation") {
                    conversation.generateTitle()
                } else {
                    conversation.title
                }
                val content = contentFactory.createContent(panel, title, false)
                content.isCloseable = true
                content.setDisposer(panel)
                
                contentManager.addContent(content)
                if (select) {
                    contentManager.setSelectedContent(content)
                }
            } catch (e: Exception) {
                com.intellij.openapi.diagnostic.Logger.getInstance(ClaudeToolWindowFactory::class.java).error("Failed to add chat tab", e)
                throw e
            }
        }
    }
}
