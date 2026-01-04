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
        setupToolbar(project, toolWindow)
    }

    private fun setupToolbar(project: Project, toolWindow: ToolWindow) {
        val actionGroup = com.intellij.openapi.actionSystem.DefaultActionGroup()
        
        // New Chat Action
        actionGroup.add(object : com.intellij.openapi.actionSystem.AnAction("New Chat", "Create a new conversation", com.intellij.icons.AllIcons.General.Add) {
            override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                val service = ConversationService.getInstance(project)
                val newConv = service.createConversation()
                addChatTab(project, toolWindow, newConv, true)
            }
        })

        // History Action
        actionGroup.add(object : com.intellij.openapi.actionSystem.AnAction("History", "Show conversation history", com.intellij.icons.AllIcons.General.ChevronDown) {
            override fun actionPerformed(e: com.intellij.openapi.actionSystem.AnActionEvent) {
                val currentPanel = toolWindow.contentManager.selectedContent?.component as? ClaudeMainPanel
                currentPanel?.showConversationHistoryDropdown()
            }
        })

        toolWindow.setTitleActions(listOf(actionGroup.getChildren(null).first(), actionGroup.getChildren(null).last()))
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
        }
    }
}
