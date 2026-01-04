package com.achaclaude.ui.components

import com.achaclaude.util.DiffParser
import com.intellij.diff.DiffContentFactory
import com.intellij.diff.DiffManager
import com.intellij.diff.DiffRequestFactory
import com.intellij.diff.requests.SimpleDiffRequest
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.BorderLayout
import java.awt.FlowLayout
import javax.swing.*

class DiffPreviewPanel(
    private val project: Project,
    private val originalFile: VirtualFile?,
    private val originalContent: String,
    private val proposedContent: String,
    private val onAccept: () -> Unit = {},
    private val onReject: () -> Unit = {}
) : JPanel(BorderLayout()) {

    init {
        border = JBUI.Borders.empty(8)
        background = JBColor.background()

        add(createHeader(), BorderLayout.NORTH)
        add(createDiffView(), BorderLayout.CENTER)
        add(createButtonPanel(), BorderLayout.SOUTH)
    }

    private fun createHeader(): JPanel {
        return JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.emptyBottom(8)

            add(JLabel(AllIcons.Actions.Diff))
            add(JLabel("Proposed Changes").apply {
                font = font.deriveFont(java.awt.Font.BOLD)
            })

            if (originalFile != null) {
                add(JLabel(" - ${originalFile.name}").apply {
                    foreground = JBColor.GRAY
                })
            }
        }
    }

    private fun createDiffView(): JComponent {
        // Create a simple side-by-side diff view
        val splitPane = JSplitPane(JSplitPane.HORIZONTAL_SPLIT).apply {
            resizeWeight = 0.5
            border = JBUI.Borders.customLine(JBColor.border(), 1)
        }

        val originalPanel = createCodePanel("Original", originalContent)
        val proposedPanel = createCodePanel("Proposed", proposedContent)

        splitPane.leftComponent = originalPanel
        splitPane.rightComponent = proposedPanel

        return splitPane
    }

    private fun createCodePanel(title: String, content: String): JPanel {
        return JPanel(BorderLayout()).apply {
            add(JLabel(title).apply {
                border = JBUI.Borders.empty(4, 8)
                font = font.deriveFont(java.awt.Font.BOLD, 11f)
            }, BorderLayout.NORTH)

            add(JScrollPane(JTextArea(content).apply {
                isEditable = false
                font = java.awt.Font("JetBrains Mono", java.awt.Font.PLAIN, 12).let { f ->
                    if (f.family == "JetBrains Mono") f else java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12)
                }
            }), BorderLayout.CENTER)
        }
    }

    private fun createButtonPanel(): JPanel {
        return JPanel(FlowLayout(FlowLayout.RIGHT, 8, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.emptyTop(8)

            add(JButton("Accept All").apply {
                icon = AllIcons.Actions.Checked
                addActionListener {
                    applyChanges()
                    onAccept()
                }
            })

            add(JButton("Reject").apply {
                icon = AllIcons.Actions.Cancel
                addActionListener {
                    onReject()
                }
            })
        }
    }

    private fun applyChanges() {
        if (originalFile == null) return

        WriteCommandAction.runWriteCommandAction(project) {
            val document = FileDocumentManager.getInstance().getDocument(originalFile)
            document?.setText(proposedContent)
        }
    }

    fun openFullDiffView() {
        if (originalFile == null) return

        val diffContentFactory = DiffContentFactory.getInstance()
        val originalDiffContent = diffContentFactory.create(originalContent)
        val proposedDiffContent = diffContentFactory.create(proposedContent)

        val request = SimpleDiffRequest(
            "AchaClaude Changes: ${originalFile.name}",
            originalDiffContent,
            proposedDiffContent,
            "Original",
            "Proposed"
        )

        DiffManager.getInstance().showDiff(project, request)
    }
}
