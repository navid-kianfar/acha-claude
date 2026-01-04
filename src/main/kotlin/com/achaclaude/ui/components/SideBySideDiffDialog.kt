package com.achaclaude.ui.components

import com.intellij.icons.AllIcons
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.JBColor
import com.intellij.ui.components.JBScrollPane
import com.intellij.util.ui.JBUI
import java.awt.*
import java.awt.datatransfer.StringSelection
import java.awt.event.AdjustmentEvent
import java.awt.event.AdjustmentListener
import javax.swing.*
import javax.swing.text.html.HTMLEditorKit
import javax.swing.text.html.StyleSheet

/**
 * Side-by-side diff dialog with:
 * - Two columns: Removed (left) and Added (right)
 * - Line-by-line alignment with blank spaces for non-matching lines
 * - Synchronized scrolling between panels
 * - Line number gutters
 * - Syntax highlighting
 */
class SideBySideDiffDialog(
    private val project: Project,
    private val fileName: String,
    private val beforeContent: String,
    private val afterContent: String,
    private val language: String = "text"
) : DialogWrapper(project, true) {

    private lateinit var leftScrollPane: JBScrollPane
    private lateinit var rightScrollPane: JBScrollPane
    private var isSyncingScroll = false

    // Colors
    private val removedBg = JBColor(Color(0xFFEBE9), Color(0x3D2323))
    private val addedBg = JBColor(Color(0xE6FFEC), Color(0x1D3B27))
    private val removedHeaderBg = JBColor(Color(0xFFD7D5), Color(0x5D3333))
    private val addedHeaderBg = JBColor(Color(0xCCFFC4), Color(0x2D5B27))
    private val gutterBg = JBColor(Color(0xF6F8FA), Color(0x2D2D2D))
    private val borderColor = JBColor.border()

    init {
        title = "Diff: $fileName"
        setOKButtonText("Close")
        setCancelButtonText("Copy Left")
        init()
    }

    override fun createCenterPanel(): JComponent {
        val mainPanel = JPanel(BorderLayout()).apply {
            preferredSize = Dimension(900, 600)
            border = JBUI.Borders.empty()
        }

        // Align lines for side-by-side comparison
        val (leftLines, rightLines) = alignLines(beforeContent, afterContent)

        // Create left panel (Removed)
        val leftPanel = createDiffColumn("Removed", leftLines, isRemoved = true)
        leftScrollPane = JBScrollPane(leftPanel).apply {
            border = JBUI.Borders.empty()
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED
            verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS
        }

        // Create right panel (Added)
        val rightPanel = createDiffColumn("Added", rightLines, isRemoved = false)
        rightScrollPane = JBScrollPane(rightPanel).apply {
            border = JBUI.Borders.empty()
            horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_AS_NEEDED
            verticalScrollBarPolicy = ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS
        }

        // Synchronized scrolling
        setupSynchronizedScrolling()

        // Split pane
        val splitPane = JSplitPane(JSplitPane.HORIZONTAL_SPLIT).apply {
            resizeWeight = 0.5
            border = JBUI.Borders.customLine(borderColor, 1)
            leftComponent = createColumnWrapper("Removed (-)", leftScrollPane, removedHeaderBg)
            rightComponent = createColumnWrapper("Added (+)", rightScrollPane, addedHeaderBg)
            dividerSize = 3
        }

        mainPanel.add(splitPane, BorderLayout.CENTER)
        return mainPanel
    }

    private fun createColumnWrapper(title: String, scrollPane: JBScrollPane, headerBg: Color): JPanel {
        return JPanel(BorderLayout()).apply {
            // Header
            val header = JPanel(BorderLayout()).apply {
                background = headerBg
                border = JBUI.Borders.compound(
                    JBUI.Borders.customLine(borderColor, 0, 0, 1, 0),
                    JBUI.Borders.empty(6, 12)
                )
                add(JLabel(title).apply {
                    font = font.deriveFont(Font.BOLD, 11f)
                }, BorderLayout.WEST)
            }
            add(header, BorderLayout.NORTH)
            add(scrollPane, BorderLayout.CENTER)
        }
    }

    private fun createDiffColumn(@Suppress("UNUSED_PARAMETER") title: String, lines: List<DiffLine>, isRemoved: Boolean): JPanel {
        val panel = JPanel().apply {
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            background = JBColor.background()
        }

        for (line in lines) {
            val linePanel = createLinePanel(line, isRemoved)
            panel.add(linePanel)
        }

        return panel
    }

    private fun createLinePanel(line: DiffLine, isRemoved: Boolean): JPanel {
        val bgColor = when {
            line.isEmpty -> JBColor.background()
            isRemoved -> removedBg
            else -> addedBg
        }

        return JPanel(BorderLayout()).apply {
            background = bgColor
            maximumSize = Dimension(Int.MAX_VALUE, 22)
            preferredSize = Dimension(0, 22)
            border = JBUI.Borders.empty()

            // Line number gutter
            val lineNumText = if (line.lineNumber != null) String.format("%4d", line.lineNumber) else "    "
            val gutter = JLabel(lineNumText).apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, 11)
                foreground = JBColor.GRAY
                background = gutterBg
                isOpaque = true
                border = JBUI.Borders.empty(2, 6, 2, 8)
                preferredSize = Dimension(50, 22)
            }
            add(gutter, BorderLayout.WEST)

            // Content with syntax highlighting
            val content = JLabel(highlightLine(line.content, language)).apply {
                font = Font(Font.MONOSPACED, Font.PLAIN, 11)
                border = JBUI.Borders.empty(2, 4)
            }
            add(content, BorderLayout.CENTER)
        }
    }

    private fun highlightLine(line: String, language: String): String {
        // Basic syntax highlighting - HTML escape and apply simple rules
        val escaped = line
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

        // Apply keyword highlighting based on language
        val highlighted = applyBasicHighlighting(escaped, language)
        return "<html><body style='margin:0;padding:0;'>$highlighted</body></html>"
    }

    private fun applyBasicHighlighting(code: String, language: String): String {
        val keywords = when (language.lowercase()) {
            "kotlin", "kt" -> listOf("fun", "val", "var", "class", "object", "if", "else", "when", "for", "while", "return", "private", "public", "override", "import", "package")
            "java" -> listOf("public", "private", "protected", "class", "interface", "void", "int", "String", "boolean", "if", "else", "for", "while", "return", "import", "package")
            "javascript", "js", "typescript", "ts" -> listOf("function", "const", "let", "var", "class", "if", "else", "for", "while", "return", "import", "export", "async", "await")
            "python", "py" -> listOf("def", "class", "if", "elif", "else", "for", "while", "return", "import", "from", "as", "with", "try", "except", "finally")
            else -> emptyList()
        }

        var result = code

        // Highlight strings (simple pattern)
        result = result.replace(Regex(""""[^"]*"""")) { match ->
            "<span style='color:#067D17;'>${match.value}</span>"
        }
        result = result.replace(Regex("""'[^']*'""")) { match ->
            "<span style='color:#067D17;'>${match.value}</span>"
        }

        // Highlight keywords
        for (keyword in keywords) {
            result = result.replace(Regex("\\b$keyword\\b")) { match ->
                "<span style='color:#0033B3;font-weight:bold;'>${match.value}</span>"
            }
        }

        // Highlight numbers
        result = result.replace(Regex("\\b\\d+\\b")) { match ->
            "<span style='color:#1750EB;'>${match.value}</span>"
        }

        // Highlight comments
        result = result.replace(Regex("//.*$")) { match ->
            "<span style='color:#8C8C8C;font-style:italic;'>${match.value}</span>"
        }

        return result
    }

    private fun setupSynchronizedScrolling() {
        val leftBar = leftScrollPane.verticalScrollBar
        val rightBar = rightScrollPane.verticalScrollBar

        leftBar.addAdjustmentListener(object : AdjustmentListener {
            override fun adjustmentValueChanged(e: AdjustmentEvent) {
                if (!isSyncingScroll) {
                    isSyncingScroll = true
                    rightBar.value = e.value
                    isSyncingScroll = false
                }
            }
        })

        rightBar.addAdjustmentListener(object : AdjustmentListener {
            override fun adjustmentValueChanged(e: AdjustmentEvent) {
                if (!isSyncingScroll) {
                    isSyncingScroll = true
                    leftBar.value = e.value
                    isSyncingScroll = false
                }
            }
        })
    }

    /**
     * Align lines from before and after content for side-by-side comparison.
     * Uses a simple diff algorithm to match lines.
     */
    private fun alignLines(before: String, after: String): Pair<List<DiffLine>, List<DiffLine>> {
        val beforeLines = before.lines()
        val afterLines = after.lines()

        val leftResult = mutableListOf<DiffLine>()
        val rightResult = mutableListOf<DiffLine>()

        var leftLineNum = 1
        var rightLineNum = 1

        var i = 0
        var j = 0

        while (i < beforeLines.size || j < afterLines.size) {
            val leftLine = beforeLines.getOrNull(i)
            val rightLine = afterLines.getOrNull(j)

            when {
                leftLine == null && rightLine != null -> {
                    // Only right has content - addition
                    leftResult.add(DiffLine("", null, isEmpty = true))
                    rightResult.add(DiffLine(rightLine, rightLineNum++))
                    j++
                }
                rightLine == null && leftLine != null -> {
                    // Only left has content - removal
                    leftResult.add(DiffLine(leftLine, leftLineNum++))
                    rightResult.add(DiffLine("", null, isEmpty = true))
                    i++
                }
                leftLine == rightLine -> {
                    // Lines match - context
                    leftResult.add(DiffLine(leftLine ?: "", leftLineNum++))
                    rightResult.add(DiffLine(rightLine ?: "", rightLineNum++))
                    i++
                    j++
                }
                else -> {
                    // Lines differ - check if we can find a match ahead
                    val matchInAfter = afterLines.subList(j, minOf(j + 5, afterLines.size)).indexOf(leftLine)
                    val matchInBefore = beforeLines.subList(i, minOf(i + 5, beforeLines.size)).indexOf(rightLine)

                    when {
                        matchInAfter >= 0 && (matchInBefore < 0 || matchInAfter <= matchInBefore) -> {
                            // Lines were added
                            for (k in 0 until matchInAfter) {
                                leftResult.add(DiffLine("", null, isEmpty = true))
                                rightResult.add(DiffLine(afterLines[j + k], rightLineNum++))
                            }
                            j += matchInAfter
                        }
                        matchInBefore >= 0 -> {
                            // Lines were removed
                            for (k in 0 until matchInBefore) {
                                leftResult.add(DiffLine(beforeLines[i + k], leftLineNum++))
                                rightResult.add(DiffLine("", null, isEmpty = true))
                            }
                            i += matchInBefore
                        }
                        else -> {
                            // No match found - treat as replacement
                            leftResult.add(DiffLine(leftLine ?: "", leftLineNum++))
                            rightResult.add(DiffLine(rightLine ?: "", rightLineNum++))
                            i++
                            j++
                        }
                    }
                }
            }
        }

        return Pair(leftResult, rightResult)
    }

    override fun createActions(): Array<Action> {
        return arrayOf(
            object : DialogWrapperAction("Copy Left") {
                override fun doAction(e: java.awt.event.ActionEvent?) {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    clipboard.setContents(StringSelection(beforeContent), null)
                }
            },
            object : DialogWrapperAction("Copy Right") {
                override fun doAction(e: java.awt.event.ActionEvent?) {
                    val clipboard = Toolkit.getDefaultToolkit().systemClipboard
                    clipboard.setContents(StringSelection(afterContent), null)
                }
            },
            okAction
        )
    }

    private data class DiffLine(
        val content: String,
        val lineNumber: Int?,
        val isEmpty: Boolean = false
    )

    companion object {
        /**
         * Show the diff dialog
         */
        fun show(
            project: Project,
            fileName: String,
            beforeContent: String,
            afterContent: String,
            language: String = "text"
        ) {
            SideBySideDiffDialog(project, fileName, beforeContent, afterContent, language).show()
        }
    }
}
