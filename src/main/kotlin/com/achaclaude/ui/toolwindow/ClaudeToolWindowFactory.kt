package com.achaclaude.ui.toolwindow

import com.achaclaude.services.ConversationService
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.content.ContentFactory

class ClaudeToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val conversationService = ConversationService.getInstance(project)
        val conversation = conversationService.getCurrentConversation()
            ?: conversationService.getAllConversations().firstOrNull()
            ?: conversationService.createConversation()

        addChatTab(project, toolWindow, conversation, true)
    }

    override fun shouldBeAvailable(project: Project): Boolean = true

    companion object {
        fun addChatTab(project: Project, toolWindow: ToolWindow, conversation: com.achaclaude.models.Conversation, select: Boolean = true) {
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
            
            val title = conversation.title.ifEmpty { 
                conversation.messages.firstOrNull { it.role == com.achaclaude.models.MessageRole.USER }
                    ?.content?.take(15) ?: "New Chat" 
            }
            val content = contentFactory.createContent(panel, title, false)
            content.isCloseable = true
            content.setDisposer(panel)
            
            contentManager.addContent(content)
            if (select) {
                contentManager.setSelectedContent(content)
            }
        }
    }
}
