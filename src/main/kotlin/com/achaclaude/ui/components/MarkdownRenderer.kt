package com.achaclaude.ui.components

import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import org.commonmark.node.*
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.commonmark.ext.gfm.tables.TablesExtension

class MarkdownRenderer(private val project: Project) {

    private val extensions = listOf(TablesExtension.create())
    private val parser: Parser = Parser.builder().extensions(extensions).build()
    private val htmlRenderer: HtmlRenderer = HtmlRenderer.builder().extensions(extensions).build()

    fun renderToHtml(markdown: String): String {
        val document = parser.parse(markdown)
        val htmlContent = htmlRenderer.render(document)

        // Wrap in styled HTML
        return buildString {
            append("<html><head><style>")
            append(getStyles())
            append("</style></head><body>")
            append(htmlContent)
            append("</body></html>")
        }
    }

    private fun getStyles(): String {
        val textColor = colorToHex(JBColor.foreground())
        val linkColor = colorToHex(JBColor.namedColor("Link.activeForeground", JBColor.BLUE))
        val codeBackground = colorToHex(JBColor.namedColor("EditorPane.background", JBColor(0xF5F5F5, 0x2B2B2B)))
        val codeBorder = colorToHex(JBColor.border())

        // Diff colors
        val addedBg = colorToHex(JBColor(java.awt.Color(0xE6FFEC), java.awt.Color(0x1D3B27)))
        val removedBg = colorToHex(JBColor(java.awt.Color(0xFFEBE9), java.awt.Color(0x3D2323)))
        val addedColor = colorToHex(JBColor(java.awt.Color(0x22863A), java.awt.Color(0x7EE787)))
        val removedColor = colorToHex(JBColor(java.awt.Color(0xCB2431), java.awt.Color(0xF85149)))

        // Use Swing-compatible CSS (limited CSS1/CSS2 subset)
        // Avoid: border-radius, line-height with decimals, modern shorthand
        return """
            body {
                font-family: sans-serif;
                font-size: 13pt;
                color: $textColor;
                margin: 0;
                padding: 0;
            }
            p {
                margin-top: 0;
                margin-bottom: 8px;
            }
            h1 {
                font-size: 18pt;
                font-weight: bold;
                margin-top: 16px;
                margin-bottom: 8px;
            }
            h2 {
                font-size: 16pt;
                font-weight: bold;
                margin-top: 16px;
                margin-bottom: 8px;
            }
            h3 {
                font-size: 14pt;
                font-weight: bold;
                margin-top: 16px;
                margin-bottom: 8px;
            }
            a {
                color: $linkColor;
            }
            code {
                font-family: monospace;
                font-size: 12pt;
                background-color: $codeBackground;
                padding: 2px;
            }
            pre {
                font-family: monospace;
                font-size: 12pt;
                background-color: $codeBackground;
                border-width: 1px;
                border-style: solid;
                border-color: $codeBorder;
                padding: 12px;
                margin-top: 8px;
                margin-bottom: 8px;
            }
            ul {
                margin-top: 8px;
                margin-bottom: 8px;
                margin-left: 24px;
            }
            ol {
                margin-top: 8px;
                margin-bottom: 8px;
                margin-left: 24px;
            }
            li {
                margin-top: 4px;
                margin-bottom: 4px;
            }
            blockquote {
                margin-top: 8px;
                margin-bottom: 8px;
                padding: 8px;
                border-left-width: 4px;
                border-left-style: solid;
                border-left-color: $codeBorder;
                background-color: $codeBackground;
            }
            table {
                margin-top: 8px;
                margin-bottom: 8px;
                width: 100%;
            }
            th {
                border-width: 1px;
                border-style: solid;
                border-color: $codeBorder;
                padding: 8px;
                text-align: left;
                background-color: $codeBackground;
                font-weight: bold;
            }
            td {
                border-width: 1px;
                border-style: solid;
                border-color: $codeBorder;
                padding: 8px;
                text-align: left;
            }
            strong {
                font-weight: bold;
            }
            em {
                font-style: italic;
            }
            .diff-added {
                background-color: $addedBg;
                color: $addedColor;
                padding: 1px 4px;
            }
            .diff-removed {
                background-color: $removedBg;
                color: $removedColor;
                padding: 1px 4px;
                text-decoration: line-through;
            }
            .diff-line {
                font-family: monospace;
                font-size: 11pt;
                padding: 2px 4px;
                margin: 0;
            }
            .diff-line-added {
                background-color: $addedBg;
            }
            .diff-line-removed {
                background-color: $removedBg;
            }
        """.trimIndent()
    }

    private fun colorToHex(color: java.awt.Color): String {
        return String.format("#%02x%02x%02x", color.red, color.green, color.blue)
    }

    fun extractCodeBlocks(markdown: String): List<CodeBlockInfo> {
        val document = parser.parse(markdown)
        val codeBlocks = mutableListOf<CodeBlockInfo>()

        document.accept(object : AbstractVisitor() {
            override fun visit(fencedCodeBlock: FencedCodeBlock) {
                codeBlocks.add(
                    CodeBlockInfo(
                        language = fencedCodeBlock.info.takeIf { it.isNotEmpty() },
                        code = fencedCodeBlock.literal.trimEnd()
                    )
                )
            }

            override fun visit(indentedCodeBlock: IndentedCodeBlock) {
                codeBlocks.add(
                    CodeBlockInfo(
                        language = null,
                        code = indentedCodeBlock.literal.trimEnd()
                    )
                )
            }
        })

        return codeBlocks
    }

    data class CodeBlockInfo(
        val language: String?,
        val code: String
    )
}
