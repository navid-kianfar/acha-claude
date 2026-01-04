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

        return """
            body {
                font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
                font-size: 13px;
                color: $textColor;
                margin: 0;
                padding: 0;
                line-height: 1.5;
            }
            p {
                margin: 0 0 8px 0;
            }
            h1, h2, h3, h4, h5, h6 {
                margin: 16px 0 8px 0;
                font-weight: 600;
            }
            h1 { font-size: 1.5em; }
            h2 { font-size: 1.3em; }
            h3 { font-size: 1.1em; }
            a {
                color: $linkColor;
                text-decoration: none;
            }
            a:hover {
                text-decoration: underline;
            }
            code {
                font-family: 'JetBrains Mono', Menlo, Monaco, Consolas, monospace;
                font-size: 12px;
                background-color: $codeBackground;
                padding: 2px 4px;
                border-radius: 3px;
            }
            pre {
                background-color: $codeBackground;
                border: 1px solid $codeBorder;
                border-radius: 4px;
                padding: 12px;
                overflow-x: auto;
                margin: 8px 0;
            }
            pre code {
                background-color: transparent;
                padding: 0;
            }
            ul, ol {
                margin: 8px 0;
                padding-left: 24px;
            }
            li {
                margin: 4px 0;
            }
            blockquote {
                margin: 8px 0;
                padding: 8px 16px;
                border-left: 4px solid $codeBorder;
                background-color: $codeBackground;
            }
            table {
                border-collapse: collapse;
                margin: 8px 0;
                width: 100%;
            }
            th, td {
                border: 1px solid $codeBorder;
                padding: 8px;
                text-align: left;
            }
            th {
                background-color: $codeBackground;
                font-weight: 600;
            }
            hr {
                border: none;
                border-top: 1px solid $codeBorder;
                margin: 16px 0;
            }
            strong {
                font-weight: 600;
            }
            em {
                font-style: italic;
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
