package com.achaclaude.ui.components

import com.intellij.openapi.project.Project
import com.intellij.ui.JBColor
import org.commonmark.node.*
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer
import org.commonmark.ext.gfm.tables.TablesExtension
import java.awt.Color

class MarkdownRenderer(private val project: Project) {

    private val extensions = listOf(TablesExtension.create())
    private val parser: Parser = Parser.builder().extensions(extensions).build()
    private val htmlRenderer: HtmlRenderer = HtmlRenderer.builder().extensions(extensions).build()

    // Syntax highlighting color schemes
    private val syntaxColors = SyntaxColors()

    fun renderToHtml(markdown: String): String {
        // Pre-process markdown for special features
        val processedMarkdown = preProcessMarkdown(markdown)

        val document = parser.parse(processedMarkdown)
        var htmlContent = htmlRenderer.render(document)

        // Post-process HTML for enhanced features
        htmlContent = postProcessHtml(htmlContent)

        // Wrap in styled HTML
        return buildString {
            append("<html><head><style>")
            append(getStyles())
            append("</style></head><body>")
            append(htmlContent)
            append("</body></html>")
        }
    }

    /**
     * Pre-process markdown to handle special syntax before CommonMark parsing
     */
    private fun preProcessMarkdown(markdown: String): String {
        var result = markdown

        // Convert GitHub-style task lists to HTML checkboxes
        result = processTaskLists(result)

        return result
    }

    /**
     * Process task list items: - [ ] and - [x]
     */
    private fun processTaskLists(markdown: String): String {
        return markdown.lines().joinToString("\n") { line ->
            when {
                line.trimStart().startsWith("- [ ] ") -> {
                    val indent = line.takeWhile { it == ' ' || it == '\t' }
                    val content = line.trimStart().removePrefix("- [ ] ")
                    "$indent<div class=\"task-item\"><span class=\"checkbox unchecked\">☐</span> $content</div>"
                }
                line.trimStart().startsWith("- [x] ") || line.trimStart().startsWith("- [X] ") -> {
                    val indent = line.takeWhile { it == ' ' || it == '\t' }
                    val content = line.trimStart().removePrefix("- [x] ").removePrefix("- [X] ")
                    "$indent<div class=\"task-item\"><span class=\"checkbox checked\">☑</span> <span class=\"completed\">$content</span></div>"
                }
                else -> line
            }
        }
    }

    /**
     * Post-process HTML for syntax highlighting, diffs, and terminal output
     */
    private fun postProcessHtml(html: String): String {
        var result = html

        // Process code blocks for syntax highlighting
        result = processCodeBlocks(result)

        // Process diff blocks
        result = processDiffBlocks(result)

        // Process terminal/console output
        result = processTerminalBlocks(result)

        return result
    }

    // Counter for unique code block IDs
    private var codeBlockCounter = 0

    /**
     * Apply syntax highlighting to code blocks with copy button
     */
    private fun processCodeBlocks(html: String): String {
        // Match <pre><code class="language-xxx"> blocks
        val codeBlockPattern = Regex("""<pre><code(?:\s+class="language-(\w+)")?>([^<]*)</code></pre>""", RegexOption.DOT_MATCHES_ALL)

        return codeBlockPattern.replace(html) { match ->
            val language = match.groupValues[1].lowercase().ifEmpty { "text" }
            val code = match.groupValues[2]
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")

            val highlightedCode = highlightCode(code, language)
            val blockId = "code-block-${codeBlockCounter++}"

            // Encode the code for the data attribute (escape quotes and special chars)
            val encodedCode = code.trim()
                .replace("\\", "\\\\")
                .replace("\"", "&quot;")
                .replace("\n", "&#10;")
                .replace("\r", "&#13;")

            """<div class="code-block" id="$blockId">
                <div class="code-header">
                    <span class="code-language">$language</span>
                    <span class="code-copy-btn" data-code="$encodedCode" title="Copy code">Copy</span>
                </div>
                <pre class="code-content"><code>$highlightedCode</code></pre>
            </div>"""
        }
    }

    // Counter for unique diff block IDs
    private var diffBlockCounter = 0

    // Store diff data for click handling
    private val diffDataStore = mutableMapOf<String, DiffData>()

    data class DiffData(
        val beforeContent: String,
        val afterContent: String,
        val fileName: String,
        val language: String
    )

    fun getDiffData(id: String): DiffData? = diffDataStore[id]

    /**
     * Process diff code blocks - Two-column side-by-side compact preview
     * Clicking opens a full dialog with line-by-line alignment
     */
    private fun processDiffBlocks(html: String): String {
        // Match diff code blocks
        val diffPattern = Regex("""<pre><code(?:\s+class="language-diff")?>([^<]*)</code></pre>""", RegexOption.DOT_MATCHES_ALL)

        return diffPattern.replace(html) { match ->
            val diffContent = match.groupValues[1]
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")

            // Parse diff into before/after code blocks
            val (beforeCode, afterCode, fileName) = parseDiffToBeforeAfter(diffContent)

            // Detect language from file extension for syntax highlighting
            val language = detectLanguageFromFileName(fileName)
            val highlightedBefore = if (language != "text") highlightCode(beforeCode, language) else escapeHtml(beforeCode)
            val highlightedAfter = if (language != "text") highlightCode(afterCode, language) else escapeHtml(afterCode)

            // Store diff data for click handling
            val diffId = "diff-${diffBlockCounter++}"
            diffDataStore[diffId] = DiffData(beforeCode, afterCode, fileName, language)

            """<div class="diff-side-by-side" id="$diffId" data-diff-id="$diffId" data-filename="$fileName" data-language="$language">
                <div class="diff-sbs-header">
                    <span class="diff-sbs-icon">⇄</span>
                    <span class="diff-sbs-title">$fileName</span>
                    <span class="diff-sbs-hint">Click to expand</span>
                </div>
                <table class="diff-sbs-table">
                    <tr>
                        <th class="diff-sbs-th-removed">Removed (−)</th>
                        <th class="diff-sbs-th-added">Added (+)</th>
                    </tr>
                    <tr>
                        <td class="diff-sbs-col-removed">
                            <pre class="diff-sbs-code">$highlightedBefore</pre>
                        </td>
                        <td class="diff-sbs-col-added">
                            <pre class="diff-sbs-code">$highlightedAfter</pre>
                        </td>
                    </tr>
                </table>
            </div>"""
        }
    }

    /**
     * Parse unified diff format into before and after code
     */
    private fun parseDiffToBeforeAfter(diff: String): Triple<String, String, String> {
        val lines = diff.lines()
        val beforeLines = mutableListOf<String>()
        val afterLines = mutableListOf<String>()
        var fileName = "file"

        for (line in lines) {
            when {
                line.startsWith("---") -> {
                    // Extract filename from --- a/filename
                    fileName = line.removePrefix("--- ").removePrefix("a/").trim()
                }
                line.startsWith("+++") -> {
                    // Could also extract from +++ b/filename
                    if (fileName == "file") {
                        fileName = line.removePrefix("+++ ").removePrefix("b/").trim()
                    }
                }
                line.startsWith("@@") -> {
                    // Hunk header - skip
                }
                line.startsWith("-") && !line.startsWith("---") -> {
                    // Removed line - add to before only
                    beforeLines.add(line.substring(1))
                }
                line.startsWith("+") && !line.startsWith("+++") -> {
                    // Added line - add to after only
                    afterLines.add(line.substring(1))
                }
                line.startsWith(" ") -> {
                    // Context line - add to both
                    beforeLines.add(line.substring(1))
                    afterLines.add(line.substring(1))
                }
                line.isEmpty() -> {
                    // Empty line in context
                    beforeLines.add("")
                    afterLines.add("")
                }
                else -> {
                    // Unrecognized - might be raw content without diff markers
                    beforeLines.add(line)
                    afterLines.add(line)
                }
            }
        }

        return Triple(
            beforeLines.joinToString("\n"),
            afterLines.joinToString("\n"),
            fileName
        )
    }

    /**
     * Detect programming language from file name/extension
     */
    private fun detectLanguageFromFileName(fileName: String): String {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "kt", "kts" -> "kotlin"
            "java" -> "java"
            "js", "jsx", "mjs" -> "javascript"
            "ts", "tsx" -> "typescript"
            "py" -> "python"
            "rs" -> "rust"
            "go" -> "go"
            "swift" -> "swift"
            "c", "h" -> "c"
            "cpp", "cc", "cxx", "hpp" -> "cpp"
            "html", "htm" -> "html"
            "xml", "svg" -> "xml"
            "css", "scss", "sass", "less" -> "css"
            "json" -> "json"
            "yaml", "yml" -> "yaml"
            "sql" -> "sql"
            "sh", "bash", "zsh" -> "bash"
            "md", "markdown" -> "markdown"
            else -> "text"
        }
    }

    /**
     * Process terminal/bash/shell code blocks with ANSI color support
     */
    private fun processTerminalBlocks(html: String): String {
        // Match bash/shell/terminal code blocks
        val terminalPattern = Regex("""<pre><code(?:\s+class="language-(bash|shell|sh|zsh|terminal|console)")?>([^<]*)</code></pre>""", RegexOption.DOT_MATCHES_ALL)

        return terminalPattern.replace(html) { match ->
            val language = match.groupValues[1]
            val content = match.groupValues[2]
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")

            val processedContent = processTerminalOutput(content)

            """<div class="terminal-block">
                <div class="terminal-header">
                    <span class="terminal-buttons">
                        <span class="terminal-btn red">●</span>
                        <span class="terminal-btn yellow">●</span>
                        <span class="terminal-btn green">●</span>
                    </span>
                    <span class="terminal-title">Terminal</span>
                </div>
                <pre class="terminal-content">$processedContent</pre>
            </div>"""
        }
    }

    /**
     * Highlight code based on language
     */
    private fun highlightCode(code: String, language: String): String {
        return when (language) {
            "kotlin", "kt" -> highlightKotlin(code)
            "java" -> highlightJava(code)
            "javascript", "js", "jsx" -> highlightJavaScript(code)
            "typescript", "ts", "tsx" -> highlightTypeScript(code)
            "python", "py" -> highlightPython(code)
            "rust", "rs" -> highlightRust(code)
            "go", "golang" -> highlightGo(code)
            "swift" -> highlightSwift(code)
            "c", "cpp", "c++", "h", "hpp" -> highlightCpp(code)
            "html", "xml", "svg" -> highlightHtml(code)
            "css", "scss", "sass", "less" -> highlightCss(code)
            "json" -> highlightJson(code)
            "yaml", "yml" -> highlightYaml(code)
            "sql" -> highlightSql(code)
            "bash", "sh", "shell", "zsh" -> highlightBash(code)
            "markdown", "md" -> highlightMarkdown(code)
            else -> escapeHtml(code)
        }
    }

    /**
     * Process terminal output with ANSI escape code support
     */
    private fun processTerminalOutput(content: String): String {
        var result = escapeHtml(content)

        // Process common ANSI escape codes
        // Bold
        result = result.replace(Regex("""\x1B\[1m([^\x1B]*)\x1B\[0m""")) {
            """<span class="ansi-bold">${it.groupValues[1]}</span>"""
        }

        // Colors (simplified - handles basic cases)
        val ansiColorMap = mapOf(
            "30" to "ansi-black",
            "31" to "ansi-red",
            "32" to "ansi-green",
            "33" to "ansi-yellow",
            "34" to "ansi-blue",
            "35" to "ansi-magenta",
            "36" to "ansi-cyan",
            "37" to "ansi-white",
            "90" to "ansi-bright-black",
            "91" to "ansi-bright-red",
            "92" to "ansi-bright-green",
            "93" to "ansi-bright-yellow",
            "94" to "ansi-bright-blue",
            "95" to "ansi-bright-magenta",
            "96" to "ansi-bright-cyan",
            "97" to "ansi-bright-white"
        )

        for ((code, className) in ansiColorMap) {
            result = result.replace(Regex("""\x1B\[${code}m([^\x1B]*)\x1B\[0m""")) {
                """<span class="$className">${it.groupValues[1]}</span>"""
            }
        }

        // Remove any remaining escape sequences
        result = result.replace(Regex("""\x1B\[[0-9;]*m"""), "")

        // Highlight common terminal patterns
        result = highlightTerminalPatterns(result)

        return result
    }

    /**
     * Highlight common terminal output patterns with full-line coloring
     */
    private fun highlightTerminalPatterns(content: String): String {
        // Process line by line for full-line coloring
        return content.lines().joinToString("\n") { line ->
            highlightTerminalLine(line)
        }
    }

    /**
     * Highlight a single terminal line - applies full-line styling for errors/success/warnings
     */
    private fun highlightTerminalLine(line: String): String {
        val lowerLine = line.lowercase()

        // Check for full-line patterns first (errors, success, warnings)
        return when {
            // Error patterns - full line red background
            lowerLine.contains("error") || lowerLine.contains("failed") ||
            lowerLine.contains("failure") || lowerLine.contains("exception") ||
            lowerLine.contains("fatal") || lowerLine.contains("cannot") ||
            lowerLine.contains("not found") || lowerLine.contains("denied") ||
            lowerLine.startsWith("e ") || lowerLine.startsWith("err:") ||
            lowerLine.startsWith("error:") -> {
                """<span class="terminal-line-error">${escapeHtml(line)}</span>"""
            }

            // Success patterns - full line green background
            lowerLine.contains("success") || lowerLine.contains("passed") ||
            lowerLine.contains("completed") || lowerLine.contains("done") ||
            lowerLine.contains("built") || lowerLine.contains("installed") ||
            lowerLine.contains("✓") || lowerLine.contains("✔") ||
            lowerLine.startsWith("ok") || lowerLine.startsWith("pass") -> {
                """<span class="terminal-line-success">${escapeHtml(line)}</span>"""
            }

            // Warning patterns - full line yellow background
            lowerLine.contains("warning") || lowerLine.contains("warn") ||
            lowerLine.contains("deprecated") || lowerLine.contains("caution") ||
            lowerLine.startsWith("w ") || lowerLine.startsWith("warn:") ||
            lowerLine.startsWith("warning:") -> {
                """<span class="terminal-line-warning">${escapeHtml(line)}</span>"""
            }

            // Info/debug patterns - subtle styling
            lowerLine.startsWith("info:") || lowerLine.startsWith("debug:") ||
            lowerLine.startsWith("i ") || lowerLine.startsWith("d ") -> {
                """<span class="terminal-line-info">${escapeHtml(line)}</span>"""
            }

            // Command prompts
            line.trimStart().startsWith("$") || line.trimStart().startsWith(">") ||
            line.trimStart().startsWith("#") || line.trimStart().startsWith("%") -> {
                highlightCommandLine(line)
            }

            // Default - apply inline highlighting
            else -> highlightTerminalInline(escapeHtml(line))
        }
    }

    /**
     * Highlight a command line (starts with prompt)
     */
    private fun highlightCommandLine(line: String): String {
        val escapedLine = escapeHtml(line)
        // Find the prompt and highlight it
        val promptMatch = Regex("""^(\s*)(\$|&gt;|#|%)\s*(.*)$""").find(escapedLine)
        return if (promptMatch != null) {
            val (indent, prompt, command) = promptMatch.destructured
            """$indent<span class="terminal-prompt">$prompt</span> <span class="terminal-command">$command</span>"""
        } else {
            escapedLine
        }
    }

    /**
     * Apply inline highlighting for file paths, numbers, etc.
     */
    private fun highlightTerminalInline(line: String): String {
        var result = line

        // File paths
        result = result.replace(Regex("""(/[\w\-./]+)""")) {
            """<span class="terminal-path">${it.groupValues[1]}</span>"""
        }

        // URLs
        result = result.replace(Regex("""(https?://[\w\-._~:/?#\[\]@!${'$'}&'()*+,;=%]+)""")) {
            """<span class="terminal-url">${it.groupValues[1]}</span>"""
        }

        // Numbers (but not within paths)
        result = result.replace(Regex("""\b(\d+(?:\.\d+)?)\b""")) {
            """<span class="terminal-number">${it.groupValues[1]}</span>"""
        }

        // Quoted strings
        result = result.replace(Regex(""""([^"]*)"""")) {
            """<span class="terminal-string">"${it.groupValues[1]}"</span>"""
        }
        result = result.replace(Regex("""'([^']*)'""")) {
            """<span class="terminal-string">'${it.groupValues[1]}'</span>"""
        }

        return result
    }

    // Language-specific highlighters
    private fun highlightKotlin(code: String): String = highlightCLikeLanguage(code, kotlinKeywords, kotlinTypes)
    private fun highlightJava(code: String): String = highlightCLikeLanguage(code, javaKeywords, javaTypes)
    private fun highlightJavaScript(code: String): String = highlightCLikeLanguage(code, jsKeywords, jsTypes)
    private fun highlightTypeScript(code: String): String = highlightCLikeLanguage(code, tsKeywords, tsTypes)
    private fun highlightPython(code: String): String = highlightPythonCode(code)
    private fun highlightRust(code: String): String = highlightCLikeLanguage(code, rustKeywords, rustTypes)
    private fun highlightGo(code: String): String = highlightCLikeLanguage(code, goKeywords, goTypes)
    private fun highlightSwift(code: String): String = highlightCLikeLanguage(code, swiftKeywords, swiftTypes)
    private fun highlightCpp(code: String): String = highlightCLikeLanguage(code, cppKeywords, cppTypes)

    private fun highlightCLikeLanguage(code: String, keywords: Set<String>, types: Set<String>): String {
        var result = escapeHtml(code)

        // Comments (single line)
        result = result.replace(Regex("""(//[^\n]*)""")) {
            """<span class="syntax-comment">${it.groupValues[1]}</span>"""
        }

        // Comments (multi-line)
        result = result.replace(Regex("""/\*[\s\S]*?\*/""")) {
            """<span class="syntax-comment">${it.value}</span>"""
        }

        // Strings (double quotes)
        result = result.replace(Regex(""""([^"\\]|\\.)*"""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }

        // Strings (single quotes)
        result = result.replace(Regex("""'([^'\\]|\\.)*'""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }

        // Template strings (backticks)
        result = result.replace(Regex("""`([^`\\]|\\.)*`""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }

        // Numbers
        result = result.replace(Regex("""\b(0x[0-9a-fA-F]+|\d+\.?\d*[fFdDlL]?)\b""")) {
            """<span class="syntax-number">${it.groupValues[1]}</span>"""
        }

        // Keywords
        for (keyword in keywords) {
            result = result.replace(Regex("""\b($keyword)\b""")) {
                """<span class="syntax-keyword">${it.groupValues[1]}</span>"""
            }
        }

        // Types
        for (type in types) {
            result = result.replace(Regex("""\b($type)\b""")) {
                """<span class="syntax-type">${it.groupValues[1]}</span>"""
            }
        }

        // Function calls
        result = result.replace(Regex("""(\w+)\s*\(""")) {
            """<span class="syntax-function">${it.groupValues[1]}</span>("""
        }

        // Annotations
        result = result.replace(Regex("""@(\w+)""")) {
            """<span class="syntax-annotation">@${it.groupValues[1]}</span>"""
        }

        return result
    }

    private fun highlightPythonCode(code: String): String {
        var result = escapeHtml(code)

        // Comments
        result = result.replace(Regex("""(#[^\n]*)""")) {
            """<span class="syntax-comment">${it.groupValues[1]}</span>"""
        }

        // Docstrings
        result = result.replace(Regex("""\"\"\"[\s\S]*?\"\"\"""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }
        result = result.replace(Regex("""'''[\s\S]*?'''""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }

        // Strings
        result = result.replace(Regex(""""([^"\\]|\\.)*"""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }
        result = result.replace(Regex("""'([^'\\]|\\.)*'""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }

        // f-strings
        result = result.replace(Regex("""f"[^"]*"""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }

        // Numbers
        result = result.replace(Regex("""\b(\d+\.?\d*)\b""")) {
            """<span class="syntax-number">${it.groupValues[1]}</span>"""
        }

        // Keywords
        for (keyword in pythonKeywords) {
            result = result.replace(Regex("""\b($keyword)\b""")) {
                """<span class="syntax-keyword">${it.groupValues[1]}</span>"""
            }
        }

        // Built-in functions
        for (builtin in pythonBuiltins) {
            result = result.replace(Regex("""\b($builtin)\s*\(""")) {
                """<span class="syntax-builtin">${it.groupValues[1]}</span>("""
            }
        }

        // Decorators
        result = result.replace(Regex("""@(\w+)""")) {
            """<span class="syntax-annotation">@${it.groupValues[1]}</span>"""
        }

        // Function/class definitions
        result = result.replace(Regex("""\b(def|class)\s+(\w+)""")) {
            """<span class="syntax-keyword">${it.groupValues[1]}</span> <span class="syntax-function">${it.groupValues[2]}</span>"""
        }

        return result
    }

    private fun highlightHtml(code: String): String {
        var result = escapeHtml(code)

        // Comments
        result = result.replace(Regex("""&lt;!--[\s\S]*?--&gt;""")) {
            """<span class="syntax-comment">${it.value}</span>"""
        }

        // Tags
        result = result.replace(Regex("""&lt;(/?)(\w+)""")) {
            """&lt;${it.groupValues[1]}<span class="syntax-tag">${it.groupValues[2]}</span>"""
        }

        // Attributes
        result = result.replace(Regex("""(\w+)=(&quot;|")([^"]*?)(&quot;|")""")) {
            """<span class="syntax-attr">${it.groupValues[1]}</span>=<span class="syntax-string">"${it.groupValues[3]}"</span>"""
        }

        return result
    }

    private fun highlightCss(code: String): String {
        var result = escapeHtml(code)

        // Comments
        result = result.replace(Regex("""/\*[\s\S]*?\*/""")) {
            """<span class="syntax-comment">${it.value}</span>"""
        }

        // Selectors
        result = result.replace(Regex("""([.#]?[\w\-]+)\s*\{""")) {
            """<span class="syntax-selector">${it.groupValues[1]}</span> {"""
        }

        // Properties
        result = result.replace(Regex("""([\w\-]+)\s*:""")) {
            """<span class="syntax-property">${it.groupValues[1]}</span>:"""
        }

        // Values (colors)
        result = result.replace(Regex("""(#[0-9a-fA-F]{3,8})""")) {
            """<span class="syntax-color">${it.groupValues[1]}</span>"""
        }

        // Numbers with units
        result = result.replace(Regex("""(\d+)(px|em|rem|%|vh|vw|pt)""")) {
            """<span class="syntax-number">${it.groupValues[1]}</span><span class="syntax-unit">${it.groupValues[2]}</span>"""
        }

        return result
    }

    private fun highlightJson(code: String): String {
        var result = escapeHtml(code)

        // Keys
        result = result.replace(Regex(""""([^"]+)"(\s*:)""")) {
            """<span class="syntax-property">"${it.groupValues[1]}"</span>${it.groupValues[2]}"""
        }

        // String values
        result = result.replace(Regex(""":\s*"([^"]*)"""")) {
            """: <span class="syntax-string">"${it.groupValues[1]}"</span>"""
        }

        // Numbers
        result = result.replace(Regex(""":\s*(\d+\.?\d*)""")) {
            """: <span class="syntax-number">${it.groupValues[1]}</span>"""
        }

        // Booleans and null
        result = result.replace(Regex(""":\s*(true|false|null)""")) {
            """: <span class="syntax-keyword">${it.groupValues[1]}</span>"""
        }

        return result
    }

    private fun highlightYaml(code: String): String {
        var result = escapeHtml(code)

        // Comments
        result = result.replace(Regex("""(#[^\n]*)""")) {
            """<span class="syntax-comment">${it.groupValues[1]}</span>"""
        }

        // Keys
        result = result.replace(Regex("""^(\s*)([\w\-]+)(\s*:)""", RegexOption.MULTILINE)) {
            """${it.groupValues[1]}<span class="syntax-property">${it.groupValues[2]}</span>${it.groupValues[3]}"""
        }

        // Strings
        result = result.replace(Regex(""""([^"]*)"""")) {
            """<span class="syntax-string">"${it.groupValues[1]}"</span>"""
        }
        result = result.replace(Regex("""'([^']*)'""")) {
            """<span class="syntax-string">'${it.groupValues[1]}'</span>"""
        }

        // Numbers
        result = result.replace(Regex(""":\s*(\d+\.?\d*)""")) {
            """: <span class="syntax-number">${it.groupValues[1]}</span>"""
        }

        // Booleans
        result = result.replace(Regex(""":\s*(true|false|yes|no|null)""", RegexOption.IGNORE_CASE)) {
            """: <span class="syntax-keyword">${it.groupValues[1]}</span>"""
        }

        return result
    }

    private fun highlightSql(code: String): String {
        var result = escapeHtml(code)

        // Comments
        result = result.replace(Regex("""(--[^\n]*)""")) {
            """<span class="syntax-comment">${it.groupValues[1]}</span>"""
        }
        result = result.replace(Regex("""/\*[\s\S]*?\*/""")) {
            """<span class="syntax-comment">${it.value}</span>"""
        }

        // Strings
        result = result.replace(Regex("""'([^']*)'""")) {
            """<span class="syntax-string">'${it.groupValues[1]}'</span>"""
        }

        // Keywords
        for (keyword in sqlKeywords) {
            result = result.replace(Regex("""\b($keyword)\b""", RegexOption.IGNORE_CASE)) {
                """<span class="syntax-keyword">${it.groupValues[1]}</span>"""
            }
        }

        // Numbers
        result = result.replace(Regex("""\b(\d+)\b""")) {
            """<span class="syntax-number">${it.groupValues[1]}</span>"""
        }

        return result
    }

    private fun highlightBash(code: String): String {
        var result = escapeHtml(code)

        // Comments
        result = result.replace(Regex("""(#[^\n]*)""")) {
            """<span class="syntax-comment">${it.groupValues[1]}</span>"""
        }

        // Strings
        result = result.replace(Regex(""""([^"\\]|\\.)*"""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }
        result = result.replace(Regex("""'[^']*'""")) {
            """<span class="syntax-string">${it.value}</span>"""
        }

        // Variables
        result = result.replace(Regex("""\$\{?(\w+)\}?""")) {
            """<span class="syntax-variable">$${it.groupValues[1]}</span>"""
        }

        // Keywords
        for (keyword in bashKeywords) {
            result = result.replace(Regex("""\b($keyword)\b""")) {
                """<span class="syntax-keyword">${it.groupValues[1]}</span>"""
            }
        }

        // Commands (first word of line or after pipe/semicolon)
        result = result.replace(Regex("""^(\s*)(\w+)""", RegexOption.MULTILINE)) {
            """${it.groupValues[1]}<span class="syntax-command">${it.groupValues[2]}</span>"""
        }

        return result
    }

    private fun highlightMarkdown(code: String): String {
        var result = escapeHtml(code)

        // Headers
        result = result.replace(Regex("""^(#{1,6})\s+(.*)$""", RegexOption.MULTILINE)) {
            """<span class="syntax-keyword">${it.groupValues[1]}</span> <span class="syntax-header">${it.groupValues[2]}</span>"""
        }

        // Bold
        result = result.replace(Regex("""\*\*([^*]+)\*\*""")) {
            """<span class="syntax-bold">**${it.groupValues[1]}**</span>"""
        }

        // Italic
        result = result.replace(Regex("""\*([^*]+)\*""")) {
            """<span class="syntax-italic">*${it.groupValues[1]}*</span>"""
        }

        // Links
        result = result.replace(Regex("""\[([^\]]+)\]\(([^)]+)\)""")) {
            """[<span class="syntax-string">${it.groupValues[1]}</span>](<span class="syntax-link">${it.groupValues[2]}</span>)"""
        }

        // Code
        result = result.replace(Regex("""`([^`]+)`""")) {
            """<span class="syntax-code">`${it.groupValues[1]}`</span>"""
        }

        return result
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    private fun getStyles(): String {
        val textColor = colorToHex(JBColor.foreground())
        val linkColor = colorToHex(JBColor.namedColor("Link.activeForeground", JBColor.BLUE))
        val codeBackground = colorToHex(JBColor.namedColor("EditorPane.background", JBColor(0xF5F5F5, 0x2B2B2B)))
        val codeBorder = colorToHex(JBColor.border())

        // Theme-aware syntax colors
        val isDark = JBColor.isBright().not()
        val keywordColor = if (isDark) "#CC7832" else "#0033B3"
        val stringColor = if (isDark) "#6A8759" else "#067D17"
        val commentColor = if (isDark) "#808080" else "#8C8C8C"
        val numberColor = if (isDark) "#6897BB" else "#1750EB"
        val typeColor = if (isDark) "#B5B6E3" else "#000080"
        val functionColor = if (isDark) "#FFC66D" else "#00627A"
        val annotationColor = if (isDark) "#BBB529" else "#808000"
        val variableColor = if (isDark) "#9876AA" else "#660E7A"

        // Diff colors
        val addedBg = colorToHex(JBColor(Color(0xE6FFEC), Color(0x1D3B27)))
        val removedBg = colorToHex(JBColor(Color(0xFFEBE9), Color(0x3D2323)))
        val addedColor = colorToHex(JBColor(Color(0x22863A), Color(0x7EE787)))
        val removedColor = colorToHex(JBColor(Color(0xCB2431), Color(0xF85149)))

        // Terminal colors
        val terminalBg = colorToHex(JBColor(Color(0x1E1E1E), Color(0x1E1E1E)))
        val terminalText = colorToHex(JBColor(Color(0xD4D4D4), Color(0xD4D4D4)))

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
            h1 { font-size: 18pt; font-weight: bold; margin-top: 16px; margin-bottom: 8px; }
            h2 { font-size: 16pt; font-weight: bold; margin-top: 16px; margin-bottom: 8px; }
            h3 { font-size: 14pt; font-weight: bold; margin-top: 16px; margin-bottom: 8px; }
            a { color: $linkColor; }

            /* Inline code */
            code {
                font-family: monospace;
                font-size: 12pt;
                background-color: $codeBackground;
                padding: 2px 4px;
            }

            /* Code blocks */
            pre {
                font-family: monospace;
                font-size: 11pt;
                background-color: $codeBackground;
                border-width: 1px;
                border-style: solid;
                border-color: $codeBorder;
                padding: 12px;
                margin-top: 8px;
                margin-bottom: 8px;
                white-space: pre-wrap;
                word-wrap: break-word;
            }

            .code-block {
                margin-top: 8px;
                margin-bottom: 8px;
                position: relative;
            }
            .code-header {
                background-color: $codeBorder;
                padding: 4px 12px;
                font-family: sans-serif;
                font-size: 10pt;
                display: flex;
                justify-content: space-between;
                align-items: center;
            }
            .code-language {
                color: $textColor;
                font-weight: bold;
            }
            .code-copy-btn {
                color: $linkColor;
                cursor: pointer;
                font-size: 9pt;
                padding: 2px 8px;
                border-radius: 4px;
                background-color: rgba(155, 109, 255, 0.1);
            }
            .code-copy-btn:hover {
                background-color: rgba(155, 109, 255, 0.2);
            }
            .code-content {
                margin-top: 0;
                border-top: none;
            }

            /* Syntax highlighting */
            .syntax-keyword { color: $keywordColor; font-weight: bold; }
            .syntax-string { color: $stringColor; }
            .syntax-comment { color: $commentColor; font-style: italic; }
            .syntax-number { color: $numberColor; }
            .syntax-type { color: $typeColor; }
            .syntax-function { color: $functionColor; }
            .syntax-annotation { color: $annotationColor; }
            .syntax-variable { color: $variableColor; }
            .syntax-tag { color: $keywordColor; }
            .syntax-attr { color: $functionColor; }
            .syntax-selector { color: $functionColor; }
            .syntax-property { color: $variableColor; }
            .syntax-color { color: $numberColor; }
            .syntax-unit { color: $keywordColor; }
            .syntax-builtin { color: $functionColor; }
            .syntax-command { color: $functionColor; }
            .syntax-header { font-weight: bold; }
            .syntax-bold { font-weight: bold; }
            .syntax-italic { font-style: italic; }
            .syntax-link { color: $linkColor; }
            .syntax-code { background-color: $codeBackground; }

            /* Diff styles - VS Code style before/after panels */
            .diff-container {
                margin-top: 8px;
                margin-bottom: 8px;
            }
            .diff-panel {
                margin-bottom: 8px;
                border-width: 1px;
                border-style: solid;
                border-color: $codeBorder;
            }
            .diff-panel-header {
                padding: 6px 12px;
                font-family: sans-serif;
                font-size: 10pt;
            }
            .diff-before .diff-panel-header {
                background-color: $removedBg;
                border-bottom-width: 1px;
                border-bottom-style: solid;
                border-bottom-color: $codeBorder;
            }
            .diff-after .diff-panel-header {
                background-color: $addedBg;
                border-bottom-width: 1px;
                border-bottom-style: solid;
                border-bottom-color: $codeBorder;
            }
            .diff-panel-icon {
                font-weight: bold;
                margin-right: 8px;
            }
            .diff-before .diff-panel-icon { color: $removedColor; }
            .diff-after .diff-panel-icon { color: $addedColor; }
            .diff-panel-title {
                font-weight: bold;
                margin-right: 12px;
            }
            .diff-before .diff-panel-title { color: $removedColor; }
            .diff-after .diff-panel-title { color: $addedColor; }
            .diff-panel-file {
                color: $commentColor;
                font-style: italic;
            }
            .diff-panel-content {
                margin: 0;
                padding: 12px;
                background-color: $codeBackground;
                border: none;
            }
            .diff-before-content {
                border-left-width: 3px;
                border-left-style: solid;
                border-left-color: $removedColor;
            }
            .diff-after-content {
                border-left-width: 3px;
                border-left-style: solid;
                border-left-color: $addedColor;
            }

            /* Side-by-side diff compact preview */
            .diff-side-by-side {
                margin-top: 8px;
                margin-bottom: 8px;
                border-width: 1px;
                border-style: solid;
                border-color: $codeBorder;
                border-radius: 6px;
                cursor: pointer;
                overflow: hidden;
            }
            .diff-side-by-side:hover {
                border-color: $linkColor;
            }
            .diff-sbs-header {
                padding: 6px 12px;
                background-color: $codeBorder;
                border-bottom-width: 1px;
                border-bottom-style: solid;
                border-bottom-color: $codeBorder;
            }
            .diff-sbs-icon {
                font-weight: bold;
                margin-right: 8px;
                color: $linkColor;
            }
            .diff-sbs-title {
                font-weight: bold;
                font-size: 11pt;
            }
            .diff-sbs-hint {
                float: right;
                font-size: 9pt;
                color: $commentColor;
                font-style: italic;
            }
            .diff-sbs-table {
                width: 100%;
                border-collapse: collapse;
                table-layout: fixed;
            }
            .diff-sbs-th-removed, .diff-sbs-th-added {
                width: 50%;
                padding: 4px 8px;
                font-size: 9pt;
                font-weight: bold;
                text-align: left;
            }
            .diff-sbs-th-removed {
                background-color: $removedBg;
                color: $removedColor;
                border-right-width: 1px;
                border-right-style: solid;
                border-right-color: $codeBorder;
            }
            .diff-sbs-th-added {
                background-color: $addedBg;
                color: $addedColor;
            }
            .diff-sbs-col-removed, .diff-sbs-col-added {
                width: 50%;
                vertical-align: top;
                padding: 0;
            }
            .diff-sbs-col-removed {
                background-color: rgba(255, 0, 0, 0.03);
                border-right-width: 1px;
                border-right-style: solid;
                border-right-color: $codeBorder;
            }
            .diff-sbs-col-added {
                background-color: rgba(0, 255, 0, 0.03);
            }
            .diff-sbs-code {
                margin: 0;
                padding: 8px;
                font-size: 10pt;
                max-height: 200px;
                overflow: hidden;
                white-space: pre-wrap;
                word-wrap: break-word;
            }

            /* Terminal styles */
            .terminal-block {
                margin-top: 8px;
                margin-bottom: 8px;
                background-color: $terminalBg;
                border-width: 1px;
                border-style: solid;
                border-color: $codeBorder;
            }
            .terminal-header {
                background-color: #323232;
                padding: 6px 12px;
                font-family: sans-serif;
                font-size: 10pt;
            }
            .terminal-buttons {
                margin-right: 12px;
            }
            .terminal-btn {
                display: inline;
                margin-right: 4px;
            }
            .terminal-btn.red { color: #FF5F56; }
            .terminal-btn.yellow { color: #FFBD2E; }
            .terminal-btn.green { color: #27C93F; }
            .terminal-title {
                color: #808080;
            }
            .terminal-content {
                margin: 0;
                padding: 12px;
                background-color: $terminalBg;
                color: $terminalText;
                border: none;
            }
            .terminal-prompt { color: #27C93F; }
            .terminal-command { color: #61AFEF; }
            .terminal-path { color: #61AFEF; }
            .terminal-url { color: #61AFEF; text-decoration: underline; }
            .terminal-string { color: #98C379; }
            .terminal-number { color: #D19A66; }

            /* Full-line terminal coloring for status messages */
            .terminal-line-error {
                display: block;
                background-color: rgba(224, 108, 117, 0.25);
                color: #F14C4C;
                padding: 2px 6px;
                margin: 1px -6px;
                border-left-width: 3px;
                border-left-style: solid;
                border-left-color: #F14C4C;
            }
            .terminal-line-success {
                display: block;
                background-color: rgba(152, 195, 121, 0.2);
                color: #98C379;
                padding: 2px 6px;
                margin: 1px -6px;
                border-left-width: 3px;
                border-left-style: solid;
                border-left-color: #98C379;
            }
            .terminal-line-warning {
                display: block;
                background-color: rgba(229, 192, 123, 0.2);
                color: #E5C07B;
                padding: 2px 6px;
                margin: 1px -6px;
                border-left-width: 3px;
                border-left-style: solid;
                border-left-color: #E5C07B;
            }
            .terminal-line-info {
                display: block;
                background-color: rgba(97, 175, 239, 0.15);
                color: #61AFEF;
                padding: 2px 6px;
                margin: 1px -6px;
                border-left-width: 3px;
                border-left-style: solid;
                border-left-color: #61AFEF;
            }

            /* ANSI colors */
            .ansi-bold { font-weight: bold; }
            .ansi-black { color: #000000; }
            .ansi-red { color: #CD3131; }
            .ansi-green { color: #0DBC79; }
            .ansi-yellow { color: #E5E510; }
            .ansi-blue { color: #2472C8; }
            .ansi-magenta { color: #BC3FBC; }
            .ansi-cyan { color: #11A8CD; }
            .ansi-white { color: #E5E5E5; }
            .ansi-bright-black { color: #666666; }
            .ansi-bright-red { color: #F14C4C; }
            .ansi-bright-green { color: #23D18B; }
            .ansi-bright-yellow { color: #F5F543; }
            .ansi-bright-blue { color: #3B8EEA; }
            .ansi-bright-magenta { color: #D670D6; }
            .ansi-bright-cyan { color: #29B8DB; }
            .ansi-bright-white { color: #FFFFFF; }

            /* Task list / Checkboxes */
            .task-item {
                margin-top: 4px;
                margin-bottom: 4px;
                padding: 2px 0;
            }
            .checkbox {
                font-size: 14pt;
                margin-right: 8px;
            }
            .checkbox.unchecked { color: $commentColor; }
            .checkbox.checked { color: $addedColor; }
            .completed {
                color: $commentColor;
                text-decoration: line-through;
            }

            /* Lists */
            ul, ol {
                margin-top: 8px;
                margin-bottom: 8px;
                margin-left: 24px;
            }
            li {
                margin-top: 4px;
                margin-bottom: 4px;
            }

            /* Blockquotes */
            blockquote {
                margin-top: 8px;
                margin-bottom: 8px;
                padding: 8px;
                border-left-width: 4px;
                border-left-style: solid;
                border-left-color: $codeBorder;
                background-color: $codeBackground;
            }

            /* Tables */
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

            strong { font-weight: bold; }
            em { font-style: italic; }
        """.trimIndent()
    }

    private fun colorToHex(color: Color): String {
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

    // Keyword sets for different languages
    companion object {
        private val kotlinKeywords = setOf(
            "abstract", "actual", "annotation", "as", "break", "by", "catch", "class", "companion",
            "const", "constructor", "continue", "crossinline", "data", "delegate", "do", "dynamic",
            "else", "enum", "expect", "external", "false", "field", "file", "final", "finally",
            "for", "fun", "get", "if", "import", "in", "infix", "init", "inline", "inner",
            "interface", "internal", "is", "it", "lateinit", "noinline", "null", "object", "open",
            "operator", "out", "override", "package", "param", "private", "property", "protected",
            "public", "receiver", "reified", "return", "sealed", "set", "setparam", "super",
            "suspend", "tailrec", "this", "throw", "true", "try", "typealias", "typeof", "val",
            "var", "vararg", "when", "where", "while"
        )
        private val kotlinTypes = setOf(
            "Any", "Boolean", "Byte", "Char", "Double", "Float", "Int", "Long", "Nothing",
            "Short", "String", "Unit", "Array", "List", "Map", "Set", "Pair", "Triple"
        )

        private val javaKeywords = setOf(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
            "const", "continue", "default", "do", "double", "else", "enum", "extends", "false",
            "final", "finally", "float", "for", "goto", "if", "implements", "import", "instanceof",
            "int", "interface", "long", "native", "new", "null", "package", "private", "protected",
            "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized",
            "this", "throw", "throws", "transient", "true", "try", "var", "void", "volatile", "while"
        )
        private val javaTypes = setOf(
            "Boolean", "Byte", "Character", "Class", "Double", "Float", "Integer", "Long",
            "Object", "Short", "String", "Void", "List", "Map", "Set", "Optional", "Stream"
        )

        private val jsKeywords = setOf(
            "async", "await", "break", "case", "catch", "class", "const", "continue", "debugger",
            "default", "delete", "do", "else", "export", "extends", "false", "finally", "for",
            "function", "if", "import", "in", "instanceof", "let", "new", "null", "return",
            "static", "super", "switch", "this", "throw", "true", "try", "typeof", "undefined",
            "var", "void", "while", "with", "yield"
        )
        private val jsTypes = setOf(
            "Array", "Boolean", "Date", "Error", "Function", "Map", "Number", "Object",
            "Promise", "RegExp", "Set", "String", "Symbol", "WeakMap", "WeakSet"
        )

        private val tsKeywords = jsKeywords + setOf(
            "abstract", "as", "declare", "enum", "implements", "interface", "module",
            "namespace", "never", "private", "protected", "public", "readonly", "type"
        )
        private val tsTypes = jsTypes + setOf(
            "any", "bigint", "boolean", "never", "number", "object", "string",
            "symbol", "undefined", "unknown", "void"
        )

        private val pythonKeywords = setOf(
            "False", "None", "True", "and", "as", "assert", "async", "await", "break",
            "class", "continue", "def", "del", "elif", "else", "except", "finally",
            "for", "from", "global", "if", "import", "in", "is", "lambda", "nonlocal",
            "not", "or", "pass", "raise", "return", "try", "while", "with", "yield"
        )
        private val pythonBuiltins = setOf(
            "abs", "all", "any", "bin", "bool", "bytes", "callable", "chr", "dict",
            "dir", "divmod", "enumerate", "eval", "exec", "filter", "float", "format",
            "frozenset", "getattr", "globals", "hasattr", "hash", "help", "hex", "id",
            "input", "int", "isinstance", "issubclass", "iter", "len", "list", "locals",
            "map", "max", "min", "next", "object", "oct", "open", "ord", "pow", "print",
            "property", "range", "repr", "reversed", "round", "set", "setattr", "slice",
            "sorted", "staticmethod", "str", "sum", "super", "tuple", "type", "vars", "zip"
        )

        private val rustKeywords = setOf(
            "as", "async", "await", "break", "const", "continue", "crate", "dyn", "else",
            "enum", "extern", "false", "fn", "for", "if", "impl", "in", "let", "loop",
            "match", "mod", "move", "mut", "pub", "ref", "return", "self", "Self", "static",
            "struct", "super", "trait", "true", "type", "unsafe", "use", "where", "while"
        )
        private val rustTypes = setOf(
            "bool", "char", "f32", "f64", "i8", "i16", "i32", "i64", "i128", "isize",
            "str", "u8", "u16", "u32", "u64", "u128", "usize", "Box", "Option", "Result",
            "String", "Vec", "HashMap", "HashSet"
        )

        private val goKeywords = setOf(
            "break", "case", "chan", "const", "continue", "default", "defer", "else",
            "fallthrough", "for", "func", "go", "goto", "if", "import", "interface",
            "map", "package", "range", "return", "select", "struct", "switch", "type", "var"
        )
        private val goTypes = setOf(
            "bool", "byte", "complex64", "complex128", "error", "float32", "float64",
            "int", "int8", "int16", "int32", "int64", "rune", "string",
            "uint", "uint8", "uint16", "uint32", "uint64", "uintptr"
        )

        private val swiftKeywords = setOf(
            "as", "associatedtype", "break", "case", "catch", "class", "continue", "default",
            "defer", "deinit", "do", "else", "enum", "extension", "fallthrough", "false",
            "fileprivate", "for", "func", "guard", "if", "import", "in", "init", "inout",
            "internal", "is", "let", "nil", "open", "operator", "private", "protocol",
            "public", "repeat", "rethrows", "return", "self", "Self", "static", "struct",
            "subscript", "super", "switch", "throw", "throws", "true", "try", "typealias",
            "var", "where", "while"
        )
        private val swiftTypes = setOf(
            "Any", "AnyObject", "Array", "Bool", "Character", "Dictionary", "Double",
            "Float", "Int", "Optional", "Set", "String", "Void"
        )

        private val cppKeywords = setOf(
            "alignas", "alignof", "and", "and_eq", "asm", "auto", "bitand", "bitor",
            "bool", "break", "case", "catch", "char", "char16_t", "char32_t", "class",
            "compl", "const", "constexpr", "const_cast", "continue", "decltype", "default",
            "delete", "do", "double", "dynamic_cast", "else", "enum", "explicit", "export",
            "extern", "false", "float", "for", "friend", "goto", "if", "inline", "int",
            "long", "mutable", "namespace", "new", "noexcept", "not", "not_eq", "nullptr",
            "operator", "or", "or_eq", "private", "protected", "public", "register",
            "reinterpret_cast", "return", "short", "signed", "sizeof", "static",
            "static_assert", "static_cast", "struct", "switch", "template", "this",
            "thread_local", "throw", "true", "try", "typedef", "typeid", "typename",
            "union", "unsigned", "using", "virtual", "void", "volatile", "wchar_t",
            "while", "xor", "xor_eq"
        )
        private val cppTypes = setOf(
            "size_t", "ptrdiff_t", "nullptr_t", "int8_t", "int16_t", "int32_t", "int64_t",
            "uint8_t", "uint16_t", "uint32_t", "uint64_t", "string", "vector", "map",
            "set", "list", "deque", "array", "unique_ptr", "shared_ptr", "weak_ptr"
        )

        private val sqlKeywords = setOf(
            "ADD", "ALL", "ALTER", "AND", "AS", "ASC", "BETWEEN", "BY", "CASE", "CHECK",
            "COLUMN", "CONSTRAINT", "CREATE", "DATABASE", "DEFAULT", "DELETE", "DESC",
            "DISTINCT", "DROP", "ELSE", "END", "EXISTS", "FOREIGN", "FROM", "FULL", "GROUP",
            "HAVING", "IN", "INDEX", "INNER", "INSERT", "INTO", "IS", "JOIN", "KEY", "LEFT",
            "LIKE", "LIMIT", "NOT", "NULL", "ON", "OR", "ORDER", "OUTER", "PRIMARY",
            "REFERENCES", "RIGHT", "SELECT", "SET", "TABLE", "THEN", "TOP", "TRUNCATE",
            "UNION", "UNIQUE", "UPDATE", "VALUES", "VIEW", "WHEN", "WHERE", "WITH"
        )

        private val bashKeywords = setOf(
            "if", "then", "else", "elif", "fi", "case", "esac", "for", "while", "until",
            "do", "done", "in", "function", "select", "time", "coproc", "return", "exit",
            "break", "continue", "declare", "typeset", "local", "export", "readonly",
            "unset", "shift", "source", "alias", "unalias", "trap", "eval", "exec", "set"
        )
    }

    private class SyntaxColors {
        // Colors can be customized per theme
    }
}
