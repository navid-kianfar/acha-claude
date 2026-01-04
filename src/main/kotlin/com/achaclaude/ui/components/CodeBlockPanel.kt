package com.achaclaude.ui.components

import com.intellij.icons.AllIcons
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.editor.highlighter.EditorHighlighterFactory
import com.intellij.openapi.fileTypes.FileTypeManager
import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.*
import java.awt.datatransfer.StringSelection
import javax.swing.*

class CodeBlockPanel(
    private val project: Project,
    private val code: String,
    private val language: String?,
    private val fileName: String? = null
) : JPanel(BorderLayout()) {

    init {
        border = JBUI.Borders.empty(4)
        background = JBColor.namedColor("EditorPane.background", JBColor(0xF5F5F5, 0x2B2B2B))

        val header = createHeader()
        add(header, BorderLayout.NORTH)

        val codeArea = createCodeArea()
        add(codeArea, BorderLayout.CENTER)
    }

    private fun createHeader(): JPanel {
        return JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.emptyBottom(4)

            // Language label
            val langLabel = JLabel(language ?: "plaintext").apply {
                foreground = JBColor.GRAY
                font = font.deriveFont(11f)
            }

            // Buttons
            val buttonPanel = JPanel(FlowLayout(FlowLayout.RIGHT, 4, 0)).apply {
                isOpaque = false

                add(createIconButton(AllIcons.Actions.Copy, "Copy code") {
                    copyToClipboard()
                })

                if (fileName != null) {
                    add(createIconButton(AllIcons.Actions.MenuPaste, "Apply to file") {
                        applyToFile()
                    })
                }

                add(createIconButton(AllIcons.Actions.Diff, "Open in diff view") {
                    openInDiff()
                })
            }

            add(langLabel, BorderLayout.WEST)
            add(buttonPanel, BorderLayout.EAST)
        }
    }

    private fun createCodeArea(): JComponent {
        // Use a simple text area for now
        // In a full implementation, you'd use an Editor with syntax highlighting
        val textArea = JTextArea(code).apply {
            isEditable = false
            font = Font("JetBrains Mono", Font.PLAIN, 12).let { f ->
                if (f.family == "JetBrains Mono") f else Font(Font.MONOSPACED, Font.PLAIN, 12)
            }
            background = JBColor.namedColor("EditorPane.background", JBColor(0xF5F5F5, 0x2B2B2B))
            foreground = JBColor.foreground()
            border = JBUI.Borders.empty(4)
            caretColor = JBColor.foreground()
        }

        return JScrollPane(textArea).apply {
            border = JBUI.Borders.customLine(JBColor.border(), 1)
            preferredSize = Dimension(0, minOf(code.lines().size * 18 + 16, 300))
        }
    }

    private fun createIconButton(icon: Icon, tooltip: String, action: () -> Unit): JButton {
        return JButton(icon).apply {
            toolTipText = tooltip
            preferredSize = JBUI.size(20, 20)
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = false
            addActionListener { action() }
        }
    }

    private fun copyToClipboard() {
        val clipboard = Toolkit.getDefaultToolkit().systemClipboard
        clipboard.setContents(StringSelection(code), null)
    }

    private fun applyToFile() {
        // TODO: Implement apply to file functionality
        // This would need to identify the target file and apply the code
    }

    private fun openInDiff() {
        // TODO: Implement diff view functionality
        // This would open a diff viewer comparing original vs proposed code
    }
}
