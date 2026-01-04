package com.achaclaude.models

import kotlinx.serialization.Serializable

@Serializable
data class FileReference(
    val path: String,
    val name: String,
    val startLine: Int? = null,
    val endLine: Int? = null,
    val symbolName: String? = null
) {
    fun toMentionString(): String {
        return when {
            startLine != null && endLine != null -> "@$name#L$startLine-$endLine"
            startLine != null -> "@$name#L$startLine"
            symbolName != null -> "@$name#$symbolName"
            else -> "@$name"
        }
    }

    companion object {
        private val FILE_MENTION_REGEX = Regex("""@([^\s#]+)(?:#L(\d+)(?:-(\d+))?|#(\w+))?""")

        fun parse(mention: String): FileReference? {
            val match = FILE_MENTION_REGEX.matchEntire(mention) ?: return null
            val (name, startLine, endLine, symbol) = match.destructured

            return FileReference(
                path = name,
                name = name.substringAfterLast('/'),
                startLine = startLine.toIntOrNull(),
                endLine = endLine.toIntOrNull(),
                symbolName = symbol.takeIf { it.isNotEmpty() }
            )
        }
    }
}

@Serializable
data class SelectionContext(
    val text: String,
    val startLine: Int,
    val endLine: Int,
    val filePath: String? = null
)

@Serializable
data class EditorContext(
    val currentFile: FileReference?,
    val selection: SelectionContext?,
    val openFiles: List<FileReference>,
    val diagnostics: List<Diagnostic>
)

@Serializable
data class Diagnostic(
    val message: String,
    val severity: String,
    val startOffset: Int,
    val endOffset: Int,
    val filePath: String? = null
)
