package com.achaclaude.editor

import com.achaclaude.models.DiffHunk
import com.achaclaude.models.FileChange
import com.achaclaude.ui.components.DiffPreviewPanel
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.ui.JBColor
import java.awt.Color
import javax.swing.Icon

/**
 * Gutter provider that shows pending Claude changes in the editor
 * Green: Addition, Red: Deletion, Blue: Modification
 */
class ClaudeEditorGutterProvider : LineMarkerProvider {

    companion object {
        private val pendingChanges = mutableMapOf<String, List<FileChange>>()
        
        fun registerChanges(file: VirtualFile, changes: List<FileChange>) {
            pendingChanges[file.path] = changes
        }
        
        fun clearChanges(file: VirtualFile) {
            pendingChanges.remove(file.path)
        }
        
        fun clearAllChanges() {
            pendingChanges.clear()
        }
    }

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
        val file = element.containingFile?.virtualFile ?: return null
        val changes = pendingChanges[file.path] ?: return null

        val document = element.containingFile?.viewProvider?.document ?: return null
        val lineNumber = document.getLineNumber(element.textRange.startOffset)

        // Find change for this line
        val change = changes.find { change ->
            when (change.changeType) {
                com.achaclaude.models.ChangeType.CREATE -> true // Show on first line for new files
                com.achaclaude.models.ChangeType.MODIFY -> {
                    // Parse diff to find affected lines
                    change.diff?.let { diff ->
                        parseDiffLines(diff).contains(lineNumber + 1) // +1 because diffs are 1-indexed
                    } ?: false
                }
                com.achaclaude.models.ChangeType.DELETE -> {
                    // Show on lines that will be deleted
                    change.diff?.let { diff ->
                        parseDiffLines(diff).contains(lineNumber + 1)
                    } ?: false
                }
                com.achaclaude.models.ChangeType.RENAME -> false
            }
        } ?: return null

        val icon = getChangeIcon(change.changeType)
        val tooltip = getChangeTooltip(change)

        val project = element.project
        return LineMarkerInfo(
            element,
            element.textRange,
            icon,
            { tooltip },
            { _, _ -> showChangePreview(project, file, change) },
            GutterIconRenderer.Alignment.LEFT,
            { "Claude Change" }
        )
    }

    private fun getChangeIcon(changeType: com.achaclaude.models.ChangeType): Icon {
        return when (changeType) {
            com.achaclaude.models.ChangeType.CREATE -> AllIcons.General.Add.createColoredIcon(JBColor(Color(0x4CAF50), Color(0x81C784))) // Green
            com.achaclaude.models.ChangeType.MODIFY -> AllIcons.Actions.Edit.createColoredIcon(JBColor(Color(0x2196F3), Color(0x64B5F6))) // Blue
            com.achaclaude.models.ChangeType.DELETE -> AllIcons.General.Remove.createColoredIcon(JBColor.RED) // Red
            com.achaclaude.models.ChangeType.RENAME -> AllIcons.Actions.RefactoringBulb
        }
    }

    private fun getChangeTooltip(change: FileChange): String {
        return when (change.changeType) {
            com.achaclaude.models.ChangeType.CREATE -> "Claude: New file will be created"
            com.achaclaude.models.ChangeType.MODIFY -> "Claude: File will be modified (click to preview)"
            com.achaclaude.models.ChangeType.DELETE -> "Claude: File will be deleted"
            com.achaclaude.models.ChangeType.RENAME -> "Claude: File will be renamed"
        }
    }

    private fun showChangePreview(project: Project, file: VirtualFile, change: FileChange) {
        // Show diff preview dialog
        val originalContent = com.intellij.openapi.fileEditor.FileDocumentManager.getInstance()
            .getDocument(file)?.text ?: ""
        val proposedContent = change.proposedContent ?: ""
        
        val dialog = object : com.intellij.openapi.ui.DialogWrapper(project) {
            private val diffPanel = DiffPreviewPanel(project, file, originalContent, proposedContent)

            init {
                title = "Claude Change Preview: ${file.name}"
                init()
            }

            override fun createCenterPanel() = diffPanel

            override fun doOKAction() {
                // Apply change - use public method
                diffPanel.applyAllChanges()
                super.doOKAction()
            }
        }
        dialog.show()
    }

    private fun parseDiffLines(diff: String): List<Int> {
        val lines = mutableListOf<Int>()
        diff.lines().forEach { line ->
            when {
                line.startsWith("@@") -> {
                    // Parse hunk header: @@ -start,count +start,count @@
                    val match = Regex("""@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@""").find(line)
                    match?.let {
                        val newStart = it.groupValues[3].toIntOrNull() ?: return@let
                        val newCount = it.groupValues[4].toIntOrNull() ?: 1
                        lines.addAll((newStart until newStart + newCount))
                    }
                }
            }
        }
        return lines
    }
}

// Extension to create colored icon
private fun Icon.createColoredIcon(color: Color): Icon {
    return com.intellij.util.IconUtil.colorize(this, color)
}

