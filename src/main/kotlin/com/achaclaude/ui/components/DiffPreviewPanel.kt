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
import com.intellij.ui.components.JBScrollPane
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

    private var viewMode: ViewMode = ViewMode.SIDE_BY_SIDE
    private val acceptedHunks = mutableSetOf<Int>()
    private val hunks = DiffParser.parse(DiffParser.createUnifiedDiff(originalContent, proposedContent, originalFile?.name ?: "file"))

    enum class ViewMode {
        SIDE_BY_SIDE,
        UNIFIED
    }

    init {
        border = JBUI.Borders.empty(8)
        background = JBColor.background()

        add(createHeader(), BorderLayout.NORTH)
        add(createDiffView(), BorderLayout.CENTER)
        add(createButtonPanel(), BorderLayout.SOUTH)
    }

    private fun createHeader(): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.emptyBottom(8)

            val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
                isOpaque = false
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
            add(leftPanel, BorderLayout.WEST)

            val rightPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 8, 0)).apply {
                isOpaque = false
                val toggleButton = JButton(if (viewMode == ViewMode.SIDE_BY_SIDE) "Unified View" else "Side-by-Side").apply {
                    addActionListener {
                        viewMode = if (viewMode == ViewMode.SIDE_BY_SIDE) ViewMode.UNIFIED else ViewMode.SIDE_BY_SIDE
                        text = if (viewMode == ViewMode.SIDE_BY_SIDE) "Unified View" else "Side-by-Side"
                        // Recreate diff view
                        val centerComponent = getComponent(1) // BorderLayout.CENTER is index 1
                        if (centerComponent != null) {
                            remove(centerComponent)
                        }
                        add(createDiffView(), BorderLayout.CENTER)
                        revalidate()
                        repaint()
                    }
                }
                add(toggleButton)
            }
            add(rightPanel, BorderLayout.EAST)
        }
    }

    private fun createDiffView(): JComponent {
        return when (viewMode) {
            ViewMode.SIDE_BY_SIDE -> createSideBySideView()
            ViewMode.UNIFIED -> createUnifiedView()
        }
    }

    private fun createSideBySideView(): JComponent {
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

    private fun createUnifiedView(): JComponent {
        val container = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = JBUI.Borders.customLine(JBColor.border(), 1)
        }

        hunks.forEachIndexed { index, hunk ->
            val hunkPanel = createHunkPanel(index, hunk)
            container.add(hunkPanel)
            container.add(Box.createVerticalStrut(4))
        }

        return JBScrollPane(container)
    }

    private fun createHunkPanel(index: Int, hunk: com.achaclaude.models.DiffHunk): JPanel {
        val panel = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.compound(
                JBUI.Borders.customLine(JBColor.border(), 1),
                JBUI.Borders.empty(8)
            )
            background = if (acceptedHunks.contains(index)) {
                JBColor.namedColor("List.selectionBackground", JBColor(0xE3F2FD, 0x2D4F67))
            } else {
                JBColor.background()
            }
        }

        // Hunk header with line numbers
        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(JLabel("Lines ${hunk.startLine}-${hunk.endLine}").apply {
                font = font.deriveFont(java.awt.Font.BOLD, 11f)
            }, BorderLayout.WEST)

            if (!acceptedHunks.contains(index)) {
                val acceptButton = JButton("Accept").apply {
                    preferredSize = java.awt.Dimension(80, 24)
                    addActionListener {
                        acceptedHunks.add(index)
                        panel.background = JBColor.namedColor("List.selectionBackground", JBColor(0xE3F2FD, 0x2D4F67))
                        revalidate()
                        repaint()
                    }
                }
                add(acceptButton, BorderLayout.EAST)
            } else {
                val rejectButton = JButton("Reject").apply {
                    preferredSize = java.awt.Dimension(80, 24)
                    addActionListener {
                        acceptedHunks.remove(index)
                        panel.background = JBColor.background()
                        revalidate()
                        repaint()
                    }
                }
                add(rejectButton, BorderLayout.EAST)
            }
        }
        panel.add(header, BorderLayout.NORTH)

        // Hunk content
        val content = buildString {
            hunk.originalLines.forEach { line ->
                append("-$line\n")
            }
            hunk.newLines.forEach { line ->
                append("+$line\n")
            }
        }
        val textArea = JTextArea(content).apply {
            isEditable = false
            font = java.awt.Font("JetBrains Mono", java.awt.Font.PLAIN, 12).let { f ->
                if (f.family == "JetBrains Mono") f else java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, 12)
            }
        }
        panel.add(JBScrollPane(textArea), BorderLayout.CENTER)

        return panel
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

    fun applyAllChanges() {
        applyChanges()
    }
    
    private fun applyChanges() {
        if (originalFile == null) return

        WriteCommandAction.runWriteCommandAction(project) {
            val document = FileDocumentManager.getInstance().getDocument(originalFile)
            if (document == null) return@runWriteCommandAction

            // If some hunks are accepted, apply only those
            if (acceptedHunks.isNotEmpty() && acceptedHunks.size < hunks.size) {
                applySelectedHunks(document)
            } else {
                // Apply all changes
                document.setText(proposedContent)
            }
        }
    }

    private fun applySelectedHunks(document: com.intellij.openapi.editor.Document) {
        // Apply only accepted hunks
        val text = document.text
        val lines = text.lines().toMutableList()

        // Apply hunks in reverse order to maintain line numbers
        acceptedHunks.sortedDescending().forEach { index ->
            val hunk = hunks[index]
            val startIdx = hunk.startLine - 1 // Convert to 0-based
            val endIdx = hunk.endLine.coerceAtMost(lines.size)

            // Replace lines with new content
            lines.subList(startIdx, endIdx).clear()
            lines.addAll(startIdx, hunk.newLines)
        }

        document.setText(lines.joinToString("\n"))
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
