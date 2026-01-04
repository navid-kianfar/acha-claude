package com.achaclaude.ui.components

import com.intellij.icons.AllIcons
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.*
import java.awt.datatransfer.StringSelection
import javax.swing.*

/**
 * Inline diff panel that shows code changes with red/green highlighting
 * Similar to Claude Code VS Code extension
 */
class InlineDiffPanel(
    private val project: Project,
    private val filePath: String?,
    private val diffContent: String,
    private val onAccept: (() -> Unit)? = null,
    private val onReject: (() -> Unit)? = null
) : JPanel(BorderLayout()) {

    // Colors for diff highlighting
    private val addedLineColor = JBColor(Color(0xE6FFEC), Color(0x1D3B27))
    private val removedLineColor = JBColor(Color(0xFFEBE9), Color(0x3D2323))
    private val addedLineBorderColor = JBColor(Color(0xACE8AC), Color(0x2D6B3D))
    private val removedLineBorderColor = JBColor(Color(0xF5B7B1), Color(0x6B2D2D))
    private val headerColor = JBColor.namedColor("Panel.background", JBColor(0xF5F5F5, 0x3C3F41))
    private val borderColor = JBColor.namedColor("Component.borderColor", JBColor(0xE0E0E0, 0x43454A))

    init {
        isOpaque = true
        background = JBColor.background()
        border = JBUI.Borders.compound(
            RoundedBorder(8, borderColor),
            JBUI.Borders.empty(0)
        )

        add(createHeader(), BorderLayout.NORTH)
        add(createDiffContent(), BorderLayout.CENTER)
        if (onAccept != null || onReject != null) {
            add(createActionBar(), BorderLayout.SOUTH)
        }
    }

    private fun createHeader(): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = true
            background = headerColor
            border = JBUI.Borders.compound(
                JBUI.Borders.customLine(borderColor, 0, 0, 1, 0),
                JBUI.Borders.empty(6, 10)
            )

            val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 6, 0)).apply {
                isOpaque = false

                add(JLabel(AllIcons.Actions.Diff).apply {
                    toolTipText = "Code changes"
                })

                if (filePath != null) {
                    add(JLabel(filePath.substringAfterLast("/")).apply {
                        font = font.deriveFont(Font.BOLD, 11f)
                        foreground = JBColor.foreground()
                    })
                    add(JLabel(filePath.substringBeforeLast("/", "")).apply {
                        font = font.deriveFont(10f)
                        foreground = JBColor.GRAY
                    })
                } else {
                    add(JLabel("Code Changes").apply {
                        font = font.deriveFont(Font.BOLD, 11f)
                    })
                }
            }

            val rightPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                isOpaque = false

                // Copy button
                add(createSmallButton(AllIcons.Actions.Copy, "Copy changes") {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    clipboard.setContents(StringSelection(extractNewCode()), null)
                })

                // Open file button
                if (filePath != null) {
                    add(createSmallButton(AllIcons.Actions.OpenNewTab, "Open file") {
                        openFile()
                    })
                }
            }

            add(leftPanel, BorderLayout.WEST)
            add(rightPanel, BorderLayout.EAST)
        }
    }

    private fun createDiffContent(): JComponent {
        val lines = diffContent.lines()
        val panel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            isOpaque = true
            background = JBColor.background()
        }

        var lineNumber = 1
        for (line in lines) {
            val linePanel = createDiffLine(line, lineNumber)
            panel.add(linePanel)
            if (!line.startsWith("-")) {
                lineNumber++
            }
        }

        return JScrollPane(panel).apply {
            border = JBUI.Borders.empty()
            preferredSize = Dimension(0, minOf(lines.size * 20 + 20, 300))
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED
            verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
        }
    }

    private fun createDiffLine(line: String, lineNum: Int): JPanel {
        val isAdded = line.startsWith("+") && !line.startsWith("+++")
        val isRemoved = line.startsWith("-") && !line.startsWith("---")
        val isHeader = line.startsWith("@@") || line.startsWith("+++") || line.startsWith("---")

        return JPanel(BorderLayout()).apply {
            isOpaque = true
            maximumSize = Dimension(Int.MAX_VALUE, 20)
            preferredSize = Dimension(0, 20)

            background = when {
                isAdded -> addedLineColor
                isRemoved -> removedLineColor
                isHeader -> headerColor
                else -> JBColor.background()
            }

            // Line number gutter
            val gutter = JLabel(if (!isRemoved && !isHeader) String.format("%4d", lineNum) else "    ").apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, 11)
                foreground = JBColor.GRAY
                border = JBUI.Borders.empty(0, 4, 0, 8)
                isOpaque = true
                background = when {
                    isAdded -> addedLineBorderColor
                    isRemoved -> removedLineBorderColor
                    else -> headerColor
                }
            }

            // Sign indicator (+/-)
            val sign = JLabel(
                when {
                    isAdded -> "+"
                    isRemoved -> "-"
                    else -> " "
                }
            ).apply {
                font = Font(Font.MONOSPACED, Font.BOLD, 11)
                foreground = when {
                    isAdded -> JBColor(Color(0x22863A), Color(0x7EE787))
                    isRemoved -> JBColor(Color(0xCB2431), Color(0xF85149))
                    else -> JBColor.GRAY
                }
                border = JBUI.Borders.empty(0, 2)
            }

            // Code content
            val content = JLabel(
                when {
                    isAdded -> line.substring(1)
                    isRemoved -> line.substring(1)
                    isHeader -> line
                    else -> line
                }
            ).apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, 11)
                foreground = if (isHeader) JBColor.GRAY else JBColor.foreground()
            }

            val leftPanel = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
                isOpaque = false
                add(gutter)
                add(sign)
                add(content)
            }

            add(leftPanel, BorderLayout.WEST)
        }
    }

    private fun createActionBar(): JPanel {
        return JPanel(FlowLayout(FlowLayout.LEFT, 8, 0)).apply {
            isOpaque = true
            background = headerColor
            border = JBUI.Borders.compound(
                JBUI.Borders.customLine(borderColor, 1, 0, 0, 0),
                JBUI.Borders.empty(8, 10)
            )

            if (onAccept != null) {
                add(JButton("Accept").apply {
                    icon = AllIcons.Actions.Checked
                    font = font.deriveFont(11f)
                    addActionListener {
                        applyChanges()
                        onAccept.invoke()
                    }
                })
            }

            if (onReject != null) {
                add(JButton("Reject").apply {
                    icon = AllIcons.Actions.Cancel
                    font = font.deriveFont(11f)
                    addActionListener {
                        onReject.invoke()
                    }
                })
            }
        }
    }

    private fun createSmallButton(icon: Icon, tooltip: String, action: () -> Unit): JButton {
        return JButton(icon).apply {
            toolTipText = tooltip
            preferredSize = JBUI.size(20, 20)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { action() }
        }
    }

    private fun extractNewCode(): String {
        // Extract only the new code (lines starting with + or unchanged lines)
        return diffContent.lines()
            .filter { !it.startsWith("-") && !it.startsWith("@@") && !it.startsWith("---") && !it.startsWith("+++") }
            .map { if (it.startsWith("+")) it.substring(1) else it }
            .joinToString("\n")
    }

    private fun openFile() {
        if (filePath == null) return
        val file = LocalFileSystem.getInstance().findFileByPath(filePath) ?: return
        FileEditorManager.getInstance(project).openFile(file, true)
    }

    private fun applyChanges() {
        if (filePath == null) return
        val file = LocalFileSystem.getInstance().findFileByPath(filePath) ?: return
        val newContent = extractNewCode()

        WriteCommandAction.runWriteCommandAction(project) {
            val document = FileDocumentManager.getInstance().getDocument(file)
            document?.setText(newContent)
        }
    }

    companion object {
        /**
         * Parse a unified diff string and create an InlineDiffPanel
         */
        fun fromUnifiedDiff(
            project: Project,
            diffText: String,
            onAccept: (() -> Unit)? = null,
            onReject: (() -> Unit)? = null
        ): InlineDiffPanel {
            // Try to extract file path from diff header
            val filePath = diffText.lines()
                .find { it.startsWith("+++ ") || it.startsWith("--- ") }
                ?.substringAfter(" ")
                ?.removePrefix("a/")
                ?.removePrefix("b/")

            return InlineDiffPanel(project, filePath, diffText, onAccept, onReject)
        }

        /**
         * Check if text looks like a diff
         */
        fun isDiff(text: String): Boolean {
            val lines = text.lines()
            val hasAdditions = lines.any { it.startsWith("+") && !it.startsWith("+++") }
            val hasRemovals = lines.any { it.startsWith("-") && !it.startsWith("---") }
            val hasDiffHeaders = lines.any { it.startsWith("@@") || it.startsWith("diff ") }
            return (hasAdditions || hasRemovals) && (hasDiffHeaders || (hasAdditions && hasRemovals))
        }
    }
}
