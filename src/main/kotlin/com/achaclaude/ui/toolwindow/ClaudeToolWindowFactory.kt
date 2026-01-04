package com.achaclaude.ui.toolwindow

import com.achaclaude.services.ConversationService
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

class ClaudeToolWindowFactory : ToolWindowFactory, DumbAware {

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val contentManager = toolWindow.contentManager
        val contentFactory = ContentFactory.getInstance()

        val conversationService = ConversationService.getInstance(project)

        // Use existing conversation or create new one only if none exist
        val conversation = conversationService.getCurrentConversation()
            ?: conversationService.getAllConversations().firstOrNull()
            ?: conversationService.createConversation()

        conversationService.setCurrentConversation(conversation)

        val panel = ClaudeMainPanel(project, conversation)

        val content = contentFactory.createContent(
            panel,
            "Chat",
            false
        )
        content.isCloseable = false
        content.setDisposer(panel)

        contentManager.addContent(content)
    }

    override fun shouldBeAvailable(project: Project): Boolean = true
}
