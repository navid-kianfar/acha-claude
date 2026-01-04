package com.achaclaude.util

import com.achaclaude.models.DiffHunk

object DiffParser {

    private val HUNK_HEADER_REGEX = Regex("""^@@\s*-(\d+)(?:,(\d+))?\s*\+(\d+)(?:,(\d+))?\s*@@""")

    fun parse(diff: String): List<DiffHunk> {
        val lines = diff.lines()
        val hunks = mutableListOf<DiffHunk>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i]

            // Skip file headers
            if (line.startsWith("---") || line.startsWith("+++") || line.startsWith("diff")) {
                i++
                continue
            }

            // Parse hunk header
            val match = HUNK_HEADER_REGEX.find(line)
            if (match != null) {
                val oldStart = match.groupValues[1].toInt()
                val oldCount = match.groupValues[2].toIntOrNull() ?: 1
                val newStart = match.groupValues[3].toInt()
                val newCount = match.groupValues[4].toIntOrNull() ?: 1

                i++

                val originalLines = mutableListOf<String>()
                val newLines = mutableListOf<String>()

                // Parse hunk content
                while (i < lines.size) {
                    val contentLine = lines[i]
                    when {
                        contentLine.startsWith(" ") -> {
                            originalLines.add(contentLine.substring(1))
                            newLines.add(contentLine.substring(1))
                        }
                        contentLine.startsWith("-") -> {
                            originalLines.add(contentLine.substring(1))
                        }
                        contentLine.startsWith("+") -> {
                            newLines.add(contentLine.substring(1))
                        }
                        contentLine.startsWith("@@") || contentLine.isEmpty() -> {
                            break
                        }
                        else -> {
                            // Context line without prefix
                            originalLines.add(contentLine)
                            newLines.add(contentLine)
                        }
                    }
                    i++
                }

                hunks.add(DiffHunk(
                    startLine = oldStart,
                    endLine = oldStart + oldCount - 1,
                    originalLines = originalLines,
                    newLines = newLines,
                    newContent = newLines.joinToString("\n")
                ))
            } else {
                i++
            }
        }

        return hunks
    }

    fun createUnifiedDiff(
        originalContent: String,
        newContent: String,
        fileName: String = "file"
    ): String {
        val originalLines = originalContent.lines()
        val newLines = newContent.lines()

        val builder = StringBuilder()
        builder.appendLine("--- a/$fileName")
        builder.appendLine("+++ b/$fileName")

        // Simple diff algorithm - find changes
        val hunks = computeHunks(originalLines, newLines)

        for (hunk in hunks) {
            builder.appendLine("@@ -${hunk.first.first + 1},${hunk.first.second} +${hunk.second.first + 1},${hunk.second.second} @@")

            for (line in hunk.third) {
                builder.appendLine(line)
            }
        }

        return builder.toString()
    }

    private fun computeHunks(
        original: List<String>,
        new: List<String>
    ): List<Triple<Pair<Int, Int>, Pair<Int, Int>, List<String>>> {
        // Simplified - returns a single hunk for the whole file
        val diffLines = mutableListOf<String>()

        var i = 0
        var j = 0

        while (i < original.size || j < new.size) {
            when {
                i >= original.size -> {
                    diffLines.add("+${new[j]}")
                    j++
                }
                j >= new.size -> {
                    diffLines.add("-${original[i]}")
                    i++
                }
                original[i] == new[j] -> {
                    diffLines.add(" ${original[i]}")
                    i++
                    j++
                }
                else -> {
                    diffLines.add("-${original[i]}")
                    diffLines.add("+${new[j]}")
                    i++
                    j++
                }
            }
        }

        return listOf(Triple(
            Pair(0, original.size),
            Pair(0, new.size),
            diffLines
        ))
    }
}
