package com.achaclaude.actions

import com.achaclaude.services.ConversationService
import com.achaclaude.services.FileContextService
import com.achaclaude.models.Message
import com.achaclaude.models.MessageRole
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.wm.ToolWindowManager

class SendSelectionAction : AnAction(), DumbAware {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return

        val selection = editor.selectionModel.selectedText
        if (selection.isNullOrBlank()) {
            // No selection, show tool window anyway
            val toolWindow = ToolWindowManager.getInstance(project).getToolWindow("AchaClaude")
            toolWindow?.show()
            return
        }

        val fileContextService = FileContextService.getInstance(project)
        val currentFile = fileContextService.getCurrentFile()
        val context = fileContextService.getCurrentContext()

        // Build a message with the selection
        val messageContent = buildString {
            if (currentFile != null) {
                append("From file: ${currentFile.name}")
                if (context.selection != null) {
                    append(" (lines ${context.selection.startLine}-${context.selection.endLine})")
                }
                append("\n\n")
            }
            append("```\n")
            append(selection)
            append("\n```\n\n")
            append("Please help me with this code.")
        }

        // Open tool window
        val toolWindow = ToolWindowManager.getInstance(project).getToolWindow("AchaClaude")
        toolWindow?.show()

        // Add the message to the current conversation
        val conversationService = ConversationService.getInstance(project)
        var conversation = conversationService.getCurrentConversation()
        if (conversation == null) {
            conversation = conversationService.createConversation()
        }

        // The panel will pick up this message through the listener
        val message = Message(
            role = MessageRole.USER,
            content = messageContent
        )
        conversationService.addMessage(conversation.id, message)
    }

    override fun update(e: AnActionEvent) {
        val project = e.project
        val editor = e.getData(CommonDataKeys.EDITOR)

        e.presentation.isEnabledAndVisible = project != null && editor != null
    }
}
