package com.achaclaude.completion

import com.achaclaude.services.AchaClaudeSettings
import com.achaclaude.services.ClaudeApiService
import com.achaclaude.services.ClaudeCliService
import com.intellij.codeInsight.completion.*
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.components.service
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.PsiFile
import com.intellij.util.ProcessingContext
import kotlinx.coroutines.runBlocking
import javax.swing.Icon

class ClaudeCompletionContributor : CompletionContributor() {

    init {
        extend(
            CompletionType.BASIC,
            PlatformPatterns.psiElement(),
            ClaudeCompletionProvider()
        )
    }

    override fun fillCompletionVariants(parameters: CompletionParameters, result: CompletionResultSet) {
        // Quick exit - only provide completions when explicitly triggered and settings allow
        val settings = service<AchaClaudeSettings>()
        if (!settings.state.enableCodeCompletion) {
            return
        }

        // Only run on explicit invocation (Ctrl+Space pressed at least once), not auto-popup
        // This prevents Claude completions from running during normal typing
        if (parameters.invocationCount == 0) {
            return
        }

        super.fillCompletionVariants(parameters, result)
    }
}

class ClaudeCompletionProvider : CompletionProvider<CompletionParameters>() {

    override fun addCompletions(
        parameters: CompletionParameters,
        context: ProcessingContext,
        result: CompletionResultSet
    ) {
        val project = parameters.editor.project ?: return
        val settings = service<AchaClaudeSettings>()

        // Check if completion is enabled
        if (!settings.state.enableCodeCompletion) {
            return
        }

        val editor = parameters.editor
        val file = parameters.originalFile
        val offset = parameters.offset

        // Get context around cursor
        val contextInfo = getCompletionContext(editor, file, offset)
        if (contextInfo.prefix.isBlank() && contextInfo.linePrefix.length < 3) {
            return // Not enough context
        }

        // Add a placeholder while we fetch completions
        val prefix = result.prefixMatcher.prefix

        // Fetch completions asynchronously
        fetchClaudeCompletions(project, contextInfo, prefix) { completions ->
            ApplicationManager.getApplication().invokeLater {
                for (completion in completions) {
                    val element = LookupElementBuilder.create(completion.text)
                        .withIcon(ClaudeIcon.ICON)
                        .withTypeText("Claude", true)
                        .withTailText(if (completion.description.isNotEmpty()) " ${completion.description}" else "", true)
                        .withInsertHandler { ctx, _ ->
                            // Handle any post-insert actions
                        }

                    result.addElement(PrioritizedLookupElement.withPriority(element, 100.0))
                }
                result.stopHere()
            }
        }
    }

    private fun getCompletionContext(editor: Editor, file: PsiFile, offset: Int): CompletionContext {
        val document = editor.document
        val text = document.text

        // Get current line info
        val lineNumber = document.getLineNumber(offset)
        val lineStart = document.getLineStartOffset(lineNumber)
        val lineEnd = document.getLineEndOffset(lineNumber)
        val linePrefix = text.substring(lineStart, offset)
        val lineSuffix = text.substring(offset, lineEnd)

        // Get surrounding context (up to 50 lines before and 10 after)
        val contextStartLine = maxOf(0, lineNumber - 50)
        val contextEndLine = minOf(document.lineCount - 1, lineNumber + 10)
        val contextStart = document.getLineStartOffset(contextStartLine)
        val contextEnd = document.getLineEndOffset(contextEndLine)

        val prefix = text.substring(contextStart, offset)
        val suffix = text.substring(offset, contextEnd)

        return CompletionContext(
            fileName = file.name,
            language = file.language.displayName,
            prefix = prefix,
            suffix = suffix,
            linePrefix = linePrefix,
            lineSuffix = lineSuffix,
            lineNumber = lineNumber
        )
    }

    private fun fetchClaudeCompletions(
        project: Project,
        context: CompletionContext,
        prefix: String,
        callback: (List<CompletionSuggestion>) -> Unit
    ) {
        ProgressManager.getInstance().run(object : Task.Backgroundable(project, "Fetching Claude Completions", true) {
            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true

                val prompt = buildCompletionPrompt(context)
                val completions = mutableListOf<CompletionSuggestion>()

                try {
                    val settings = service<AchaClaudeSettings>()
                    val useCliMode = settings.state.useCliMode
                    val response = runBlocking {
                        if (useCliMode) {
                            // CLI mode is enabled - MUST use CLI only, never fall back to API
                            val cliService = project.service<ClaudeCliService>()
                            if (cliService.isCliAvailable()) {
                                val result = cliService.sendMessage(prompt, null) { }
                                result.getOrNull()?.content ?: ""
                            } else {
                                // CLI mode enabled but CLI not available - return empty, don't use API
                                ""
                            }
                        } else {
                            // CLI mode is disabled - use API if available
                            if (settings.state.apiKey.isNotEmpty() || 
                                (settings.authMethod == com.achaclaude.services.AuthMethod.CLAUDE_AI && settings.isOAuthTokenValid())) {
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
                            } else {
                                ""
                            }
                        }
                    }

                    // Parse completions from response
                    if (response.isNotEmpty()) {
                        parseCompletions(response, completions)
                    }
                } catch (e: Exception) {
                    // Silently fail for completions
                }

                callback(completions)
            }
        })
    }

    private fun buildCompletionPrompt(context: CompletionContext): String {
        return """You are a code completion assistant. Given the following code context, provide 1-3 short code completions that would logically continue from the cursor position.

File: ${context.fileName}
Language: ${context.language}

Code before cursor:
```
${context.prefix}
```

Code after cursor:
```
${context.suffix}
```

The cursor is at the end of the "Code before cursor" section.

Respond with ONLY the completion suggestions, one per line, prefixed with "COMPLETION:". Each completion should be a short, focused code snippet (1-2 lines typically). Do not include explanations.

Example format:
COMPLETION: .map { it.toString() }
COMPLETION: .filter { it != null }
COMPLETION: .forEach { println(it) }
"""
    }

    private fun parseCompletions(response: String, completions: MutableList<CompletionSuggestion>) {
        val lines = response.lines()
        for (line in lines) {
            if (line.startsWith("COMPLETION:")) {
                val text = line.removePrefix("COMPLETION:").trim()
                if (text.isNotEmpty()) {
                    completions.add(CompletionSuggestion(text, ""))
                }
            }
        }

        // If no structured completions found, try to extract from the response
        if (completions.isEmpty() && response.isNotBlank()) {
            val cleanResponse = response.trim()
            if (cleanResponse.length < 200) {
                completions.add(CompletionSuggestion(cleanResponse, ""))
            }
        }
    }
}

data class CompletionContext(
    val fileName: String,
    val language: String,
    val prefix: String,
    val suffix: String,
    val linePrefix: String,
    val lineSuffix: String,
    val lineNumber: Int
)

data class CompletionSuggestion(
    val text: String,
    val description: String
)

object ClaudeIcon {
    val ICON: Icon = AllIcons.Actions.Lightning
}
