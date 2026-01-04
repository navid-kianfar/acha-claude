package com.achaclaude.actions

import com.achaclaude.services.ConversationService
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.wm.ToolWindowManager

class NewConversationAction : AnAction(), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return

        // Create a new conversation
        val conversationService = ConversationService.getInstance(project)
        conversationService.createConversation()

        // Show the tool window
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow("AchaClaude")
        toolWindow?.show()
    }

    override fun update(e: AnActionEvent) {
        e.presentation.isEnabledAndVisible = e.project != null
    }
}
