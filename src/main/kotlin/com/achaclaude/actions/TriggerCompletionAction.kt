package com.achaclaude.actions

import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.ClaudeApiService
import com.achaclaude.services.ClaudeCliService
import com.intellij.codeInsight.hint.HintManager
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.openapi.ui.popup.PopupStep
import com.intellij.openapi.ui.popup.util.BaseListPopupStep
import com.intellij.psi.PsiFile
import kotlinx.coroutines.runBlocking

class TriggerCompletionAction : AnAction() {

    override fun actionPerformed(e: AnActionEvent) {
        val project = e.project ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        val psiFile = e.getData(CommonDataKeys.PSI_FILE) ?: return

        val settings = service<AchaClaudeSettings>()

        // Check if we have a way to call Claude
        if (!settings.state.useCliMode && settings.state.apiKey.isEmpty()) {
            HintManager.getInstance().showErrorHint(
                editor,
                "Please configure Claude API key or enable CLI mode in Settings > Tools > AchaClaude"
            )
            return
        }

        fetchAndShowCompletions(project, editor, psiFile)
    }

    private fun fetchAndShowCompletions(project: Project, editor: Editor, file: PsiFile) {
        val offset = editor.caretModel.offset
        val document = editor.document
        val text = document.text

        // Get context
        val lineNumber = document.getLineNumber(offset)
        val lineStart = document.getLineStartOffset(lineNumber)
        val linePrefix = text.substring(lineStart, offset)

        // Get surrounding context
        val contextStartLine = maxOf(0, lineNumber - 30)
        val contextEndLine = minOf(document.lineCount - 1, lineNumber + 5)
        val contextStart = document.getLineStartOffset(contextStartLine)
        val contextEnd = document.getLineEndOffset(contextEndLine)

        val prefix = text.substring(contextStart, offset)
        val suffix = text.substring(offset, contextEnd)

        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "Claude Code Completion", true) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                indicator.text = "Generating completions..."

                val prompt = buildPrompt(file.name, file.language.displayName, prefix, suffix)

                try {
                    val settings = service<AchaClaudeSettings>()
                    val response = runBlocking {
                        if (settings.state.useCliMode) {
                            val cliService = project.service<ClaudeCliService>()
                            if (cliService.isCliAvailable()) {
                                val result = cliService.sendMessage(prompt, null) { }
                                result.getOrNull()?.content ?: ""
                            } else {
                                ""
                            }
                        } else {
                            val apiService = project.service<ClaudeApiService>()
                            var responseText = ""
                            val messages = listOf(com.achaclaude.models.Message(
                                role = com.achaclaude.models.MessageRole.USER,
                                content = prompt
                            ))
                            val result = apiService.sendMessage(messages, null, false) { event ->
                                event.delta?.text?.let { responseText += it }
                            }
                            if (result.isSuccess) responseText else ""
                        }
                    }

                    if (response.isNotEmpty()) {
                        val completions = parseCompletions(response)
                        if (completions.isNotEmpty()) {
                            ApplicationManager.getApplication().invokeLater {
                                showCompletionPopup(project, editor, completions)
                            }
                        } else {
                            ApplicationManager.getApplication().invokeLater {
                                HintManager.getInstance().showInformationHint(
                                    editor,
                                    "No completions available"
                                )
                            }
                        }
                    }
                } catch (e: Exception) {
                    ApplicationManager.getApplication().invokeLater {
                        HintManager.getInstance().showErrorHint(
                            editor,
                            "Failed to get completions: ${e.message}"
                        )
                    }
                }
            }
        })
    }

    private fun buildPrompt(fileName: String, language: String, prefix: String, suffix: String): String {
        return """You are a code completion assistant. Given the following code context, provide 3-5 code completions that would logically continue from the cursor position.

File: $fileName
Language: $language

Code before cursor:
```
$prefix
```

Code after cursor:
```
$suffix
```

The cursor is at the end of the "Code before cursor" section.

Respond with ONLY the completion suggestions, one per line, prefixed with "COMPLETION:". Each completion should be a focused code snippet that makes sense in context. Include completions of varying lengths (single expression, single line, multi-line block).

Example format:
COMPLETION: .map { it.toString() }
COMPLETION: if (result != null) { return result }
COMPLETION: fun processData(input: String): Result<Data> {
    return try {
        Result.success(parseData(input))
    } catch (e: Exception) {
        Result.failure(e)
    }
}
"""
    }

    private fun parseCompletions(response: String): List<String> {
        val completions = mutableListOf<String>()
        val lines = response.lines()
        var currentCompletion = StringBuilder()
        var inCompletion = false

        for (line in lines) {
            if (line.startsWith("COMPLETION:")) {
                if (inCompletion && currentCompletion.isNotEmpty()) {
                    completions.add(currentCompletion.toString().trim())
                }
                currentCompletion = StringBuilder(line.removePrefix("COMPLETION:").trim())
                inCompletion = true
            } else if (inCompletion) {
                // Check if this is a continuation of a multi-line completion
                if (line.isNotBlank() && !line.startsWith("COMPLETION:")) {
                    currentCompletion.append("\n").append(line)
                } else if (line.isBlank() && currentCompletion.isNotEmpty()) {
                    // End of multi-line completion
                    completions.add(currentCompletion.toString().trim())
                    currentCompletion = StringBuilder()
                    inCompletion = false
                }
            }
        }

        // Add last completion if any
        if (currentCompletion.isNotEmpty()) {
            completions.add(currentCompletion.toString().trim())
        }

        return completions.filter { it.isNotEmpty() }.take(5)
    }

    private fun showCompletionPopup(project: Project, editor: Editor, completions: List<String>) {
        val step = object : BaseListPopupStep<String>("Claude Completions", completions) {
            override fun getTextFor(value: String): String {
                // Show first line for multi-line completions
                val firstLine = value.lines().first()
                return if (value.lines().size > 1) {
                    "$firstLine ..."
                } else {
                    firstLine
                }
            }

            override fun onChosen(selectedValue: String, finalChoice: Boolean): PopupStep<*>? {
                if (finalChoice) {
                    ApplicationManager.getApplication().invokeLater {
                        WriteCommandAction.runWriteCommandAction(project) {
                            val offset = editor.caretModel.offset
                            editor.document.insertString(offset, selectedValue)
                            editor.caretModel.moveToOffset(offset + selectedValue.length)
                        }
                    }
                }
                return FINAL_CHOICE
            }

            override fun isSpeedSearchEnabled(): Boolean = true
        }

        JBPopupFactory.getInstance()
            .createListPopup(step)
            .showInBestPositionFor(editor)
    }

    override fun update(e: AnActionEvent) {
        val editor = e.getData(CommonDataKeys.EDITOR)
        e.presentation.isEnabledAndVisible = editor != null
    }
}
