package com.achaclaude.ui.toolwindow

import com.achaclaude.services.ConversationService
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

class ClaudeToolWindowFactory : ToolWindowFactory, DumbAware {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val contentManager = toolWindow.contentManager
        val contentFactory = ContentFactory.getInstance()

        // Create initial chat tab
        addNewConversationTab(project, toolWindow)

        // Add "+" button for new tabs
        toolWindow.setTitleActions(listOf(
            object : AnAction("New Conversation", "Start a new conversation", AllIcons.General.Add) {
                override fun actionPerformed(e: AnActionEvent) {
                    addNewConversationTab(project, toolWindow)
                }
            }
        ))
    }

    private fun addNewConversationTab(project: Project, toolWindow: ToolWindow) {
        val contentManager = toolWindow.contentManager
        val contentFactory = ContentFactory.getInstance()

        val conversationService = ConversationService.getInstance(project)
        val conversation = conversationService.createConversation()

        val panel = ClaudeMainPanel(project, conversation)
        val tabNumber = contentManager.contentCount + 1

        val content = contentFactory.createContent(
            panel,
            "Chat $tabNumber",
            false
        )
        content.isCloseable = tabNumber > 1
        content.setDisposer(panel)

        contentManager.addContent(content)
        contentManager.setSelectedContent(content)
    }

    override fun shouldBeAvailable(project: Project): Boolean = true
}
