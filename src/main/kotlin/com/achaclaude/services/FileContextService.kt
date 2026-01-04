package com.achaclaude.services

import com.achaclaude.models.Diagnostic
import com.achaclaude.models.EditorContext
import com.achaclaude.models.FileReference
import com.achaclaude.models.SelectionContext
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.components.Service
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope

@Service(Service.Level.PROJECT)
class FileContextService(private val project: Project) {

    fun getCurrentContext(): EditorContext {
        return ReadAction.compute<EditorContext, Throwable> {
            val editor = FileEditorManager.getInstance(project).selectedTextEditor
            val file = editor?.document?.let { FileDocumentManager.getInstance().getFile(it) }
            val selection = editor?.selectionModel?.selectedText

            EditorContext(
                currentFile = file?.let { FileReference(it.path, it.name) },
                selection = if (selection != null && editor != null) {
                    SelectionContext(
                        text = selection,
                        startLine = editor.document.getLineNumber(editor.selectionModel.selectionStart) + 1,
                        endLine = editor.document.getLineNumber(editor.selectionModel.selectionEnd) + 1,
                        filePath = file?.path
                    )
                } else null,
                openFiles = FileEditorManager.getInstance(project).openFiles.map {
                    FileReference(it.path, it.name)
                },
                diagnostics = getDiagnostics(file)
            )
        }
    }

    fun getSelectedText(): String? {
        return ReadAction.compute<String?, Throwable> {
            FileEditorManager.getInstance(project).selectedTextEditor?.selectionModel?.selectedText
        }
    }

    fun getCurrentFile(): VirtualFile? {
        return ReadAction.compute<VirtualFile?, Throwable> {
            val editor = FileEditorManager.getInstance(project).selectedTextEditor
            editor?.document?.let { FileDocumentManager.getInstance().getFile(it) }
        }
    }

    fun getOpenFiles(): List<VirtualFile> {
        return FileEditorManager.getInstance(project).openFiles.toList()
    }

    fun readFile(path: String): String? {
        val file = LocalFileSystem.getInstance().findFileByPath(path) ?: return null
        return ReadAction.compute<String?, Throwable> {
            FileDocumentManager.getInstance().getDocument(file)?.text
        }
    }

    fun readFileLines(path: String, startLine: Int, endLine: Int): String? {
        val content = readFile(path) ?: return null
        val lines = content.lines()
        val start = (startLine - 1).coerceIn(0, lines.size)
        val end = endLine.coerceIn(start, lines.size)
        return lines.subList(start, end).joinToString("\n")
    }

    fun searchFiles(query: String, maxResults: Int = 20): List<FileReference> {
        return ReadAction.compute<List<FileReference>, Throwable> {
            val scope = GlobalSearchScope.projectScope(project)
            val basePath = project.basePath ?: ""
            val results = mutableListOf<FileReference>()
            
            // 1. Add matching open files first (high priority)
            val openFiles = getOpenFiles()
            openFiles.forEach { file ->
                val relativePath = getRelativePath(file.path, basePath)
                if (query.isBlank() || relativePath.contains(query, ignoreCase = true)) {
                    results.add(FileReference(file.path, relativePath))
                }
            }
            
            if (results.size >= maxResults) return@compute results.take(maxResults)

            // 2. Search project-wide using ProjectFileIndex for path-aware matching
            val fileIndex = com.intellij.openapi.roots.ProjectFileIndex.getInstance(project)
            fileIndex.iterateContent { fileOrDir ->
                if (fileOrDir.isValid) {
                    val path = fileOrDir.path
                    // Skip build, .gradle, and .git directories
                    if (!path.contains("/build/") && !path.contains("/.gradle/") && !path.contains("/.git/")) {
                        var relativePath = getRelativePath(path, basePath)
                        if (fileOrDir.isDirectory) {
                            relativePath = "$relativePath/"
                        }
                        
                        if (query.isBlank() || relativePath.contains(query, ignoreCase = true)) {
                            // Avoid duplicates with open files
                            if (results.none { it.path == path }) {
                                results.add(FileReference(path, relativePath))
                            }
                        }
                    }
                }
                // Continue iteration until we have enough results
                results.size < maxResults * 2
            }

            results.distinctBy { it.path }.take(maxResults)
        }
    }

    private fun getRelativePath(absolutePath: String, basePath: String): String {
        return if (basePath.isNotEmpty() && absolutePath.startsWith(basePath)) {
            absolutePath.removePrefix(basePath).removePrefix("/")
        } else {
            absolutePath.substringAfterLast("/")
        }
    }

    fun resolveFileReference(reference: FileReference): String? {
        val content = readFile(reference.path) ?: return null

        return when {
            reference.startLine != null && reference.endLine != null -> {
                readFileLines(reference.path, reference.startLine, reference.endLine)
            }
            reference.startLine != null -> {
                readFileLines(reference.path, reference.startLine, reference.startLine)
            }
            reference.symbolName != null -> {
                // Could implement symbol lookup here
                content
            }
            else -> content
        }
    }

    private fun getDiagnostics(file: VirtualFile?): List<Diagnostic> {
        if (file == null) return emptyList()

        // Simplified - in a real implementation, you'd use DaemonCodeAnalyzer
        // to get actual diagnostics
        return emptyList()
    }

    fun buildContextPrompt(includeSelection: Boolean = true, includeOpenFiles: Boolean = false): String {
        val context = getCurrentContext()
        val parts = mutableListOf<String>()

        // Add current file info
        context.currentFile?.let { file ->
            parts.add("Current file: ${file.path}")
        }

        // Add selection if present
        if (includeSelection && context.selection != null) {
            parts.add("\nSelected code (lines ${context.selection.startLine}-${context.selection.endLine}):")
            parts.add("```")
            parts.add(context.selection.text)
            parts.add("```")
        }

        // Add open files summary
        if (includeOpenFiles && context.openFiles.isNotEmpty()) {
            parts.add("\nOpen files:")
            context.openFiles.take(AchaClaudeSettings.getInstance().maxContextFiles).forEach { file ->
                parts.add("- ${file.name}")
            }
        }

        // Add diagnostics
        if (AchaClaudeSettings.getInstance().shareDiagnostics && context.diagnostics.isNotEmpty()) {
            parts.add("\nDiagnostics:")
            context.diagnostics.forEach { diagnostic ->
                parts.add("- [${diagnostic.severity}] ${diagnostic.message}")
            }
        }

        return parts.joinToString("\n")
    }

    companion object {
        fun getInstance(project: Project): FileContextService {
            return project.getService(FileContextService::class.java)
        }
    }
}
